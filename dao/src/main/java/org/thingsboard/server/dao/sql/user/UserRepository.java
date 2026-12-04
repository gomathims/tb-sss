/**
 * Copyright © 2016-2025 The Thingsboard Authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.thingsboard.server.dao.sql.user;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.thingsboard.server.common.data.edqs.fields.UserFields;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.dao.model.sql.CustomerEntity;
import org.thingsboard.server.dao.model.sql.UserEntity;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * @author Valerii Sosliuk
 */
public interface UserRepository extends JpaRepository<UserEntity, UUID> {

    /** Users of a customer including invited members (EVIQ memberships); suspended memberships are excluded. */
    @Query(value = "SELECT u.* " +
            "FROM tb_user u LEFT JOIN customer_membership m ON m.user_id = u.id AND m.customer_id = :customerId " +
            "WHERE u.tenant_id = :tenantId AND u.authority = 'CUSTOMER_USER' AND (" +
            "(m.id IS NULL AND u.customer_id = :customerId) OR (m.status = 'ACTIVE')) ORDER BY u.id",
            countQuery = "SELECT count(u.id) " +
            "FROM tb_user u LEFT JOIN customer_membership m ON m.user_id = u.id AND m.customer_id = :customerId " +
            "WHERE u.tenant_id = :tenantId AND u.authority = 'CUSTOMER_USER' AND (" +
            "(m.id IS NULL AND u.customer_id = :customerId) OR (m.status = 'ACTIVE'))",
            nativeQuery = true)
    Page<UserEntity> findCustomerUsersAndMembers(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId, Pageable pageable);

    /** Same as {@link #findCustomerUsersAndMembers}, excluding members whose device scope doesn't include the device. */
    @Query(value = "SELECT u.* " +
            "FROM tb_user u LEFT JOIN customer_membership m ON m.user_id = u.id AND m.customer_id = :customerId " +
            "WHERE u.tenant_id = :tenantId AND u.authority = 'CUSTOMER_USER' AND (" +
            "(m.id IS NULL AND u.customer_id = :customerId) OR (m.status = 'ACTIVE' AND (m.device_scope = 'ALL' OR EXISTS (" +
            "SELECT 1 FROM customer_membership_device d WHERE d.membership_id = m.id AND d.device_id = :deviceId)))) ORDER BY u.id",
            countQuery = "SELECT count(u.id) " +
            "FROM tb_user u LEFT JOIN customer_membership m ON m.user_id = u.id AND m.customer_id = :customerId " +
            "WHERE u.tenant_id = :tenantId AND u.authority = 'CUSTOMER_USER' AND (" +
            "(m.id IS NULL AND u.customer_id = :customerId) OR (m.status = 'ACTIVE' AND (m.device_scope = 'ALL' OR EXISTS (" +
            "SELECT 1 FROM customer_membership_device d WHERE d.membership_id = m.id AND d.device_id = :deviceId))))",
            nativeQuery = true)
    Page<UserEntity> findCustomerUsersAndMembersForDevice(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId,
                                                          @Param("deviceId") UUID deviceId, Pageable pageable);

    /** Users who can log in: everyone except customer users without a home customer and without an active membership. */
    @Query("SELECT u FROM UserEntity u WHERE u.tenantId = :tenantId " +
            "AND (u.authority <> org.thingsboard.server.common.data.security.Authority.CUSTOMER_USER OR u.customerId <> :noCustomerId " +
            "OR EXISTS (SELECT 1 FROM CustomerMembershipEntity m WHERE m.userId = u.id AND m.status = 'ACTIVE'))")
    Page<UserEntity> findUsersWithAccess(@Param("tenantId") UUID tenantId, @Param("noCustomerId") UUID noCustomerId, Pageable pageable);

    @Query("SELECT u FROM UserEntity u WHERE lower(u.email) = lower(:email)")
    List<UserEntity> findAllByEmailIgnoreCase(@Param("email") String email);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE UserEntity u SET u.customerId = :customerId WHERE u.id = :userId")
    int updateCustomerId(@Param("userId") UUID userId, @Param("customerId") UUID customerId);

    UserEntity findByEmail(String email);

    UserEntity findByTenantIdAndEmail(UUID tenantId, String email);

    @Query("SELECT u FROM UserEntity u WHERE u.tenantId = :tenantId " +
            "AND u.customerId = :customerId AND u.authority = :authority " +
            "AND (:searchText IS NULL OR ilike(u.email, CONCAT('%', :searchText, '%')) = true)")
    Page<UserEntity> findUsersByAuthority(@Param("tenantId") UUID tenantId,
                                          @Param("customerId") UUID customerId,
                                          @Param("searchText") String searchText,
                                          @Param("authority") Authority authority,
                                          Pageable pageable);

    @Query("SELECT u FROM UserEntity u WHERE u.tenantId = :tenantId " +
            "AND u.customerId IN (:customerIds) " +
            "AND (:searchText IS NULL OR ilike(u.email, CONCAT('%', :searchText, '%')) = true)")
    Page<UserEntity> findTenantAndCustomerUsers(@Param("tenantId") UUID tenantId,
                                                @Param("customerIds") Collection<UUID> customerIds,
                                                @Param("searchText") String searchText,
                                                Pageable pageable);

    @Query("SELECT u FROM UserEntity u WHERE u.tenantId = :tenantId " +
            "AND (:searchText IS NULL OR ilike(u.email, CONCAT('%', :searchText, '%')) = true)")
    Page<UserEntity> findByTenantId(@Param("tenantId") UUID tenantId,
                                    @Param("searchText") String searchText,
                                    Pageable pageable);

    Page<UserEntity> findAllByAuthority(Authority authority, Pageable pageable);

    Page<UserEntity> findByAuthorityAndTenantIdIn(Authority authority, Collection<UUID> tenantsIds, Pageable pageable);

    @Query("SELECT u FROM UserEntity u INNER JOIN TenantEntity t ON u.tenantId = t.id AND u.authority = :authority " +
            "INNER JOIN TenantProfileEntity p ON t.tenantProfileId = p.id " +
            "WHERE p.id IN :profiles")
    Page<UserEntity> findByAuthorityAndTenantProfilesIds(@Param("authority") Authority authority,
                                                         @Param("profiles") Collection<UUID> tenantProfilesIds,
                                                         Pageable pageable);

    Long countByTenantId(UUID tenantId);

    @Query("SELECT new org.thingsboard.server.common.data.edqs.fields.UserFields(u.id, u.createdTime, u.tenantId," +
            "u.customerId, u.version, u.firstName, u.lastName, u.email, u.phone, u.additionalInfo) " +
            "FROM UserEntity u WHERE u.id > :id ORDER BY u.id")
    List<UserFields> findNextBatch(@Param("id") UUID id, Limit limit);

    @Query("SELECT u FROM UserEntity u WHERE u.id = :userId")
    UserEntity findByUserIdValue(@Param("userId") UUID userId);

}
