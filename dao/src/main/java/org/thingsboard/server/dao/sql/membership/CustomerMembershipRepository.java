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
package org.thingsboard.server.dao.sql.membership;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import org.thingsboard.server.dao.model.sql.CustomerMembershipEntity;

import java.util.List;
import java.util.UUID;

public interface CustomerMembershipRepository extends JpaRepository<CustomerMembershipEntity, UUID> {

    List<CustomerMembershipEntity> findByUserId(UUID userId);

    List<CustomerMembershipEntity> findByCustomerIdOrderByCreatedTimeAsc(UUID customerId);

    CustomerMembershipEntity findByCustomerIdAndUserId(UUID customerId, UUID userId);

    boolean existsByRoleId(UUID roleId);

    @Transactional
    @Modifying
    @Query("UPDATE CustomerMembershipEntity m SET m.lastActiveTime = :ts WHERE m.id = :id")
    void updateLastActiveTime(@Param("id") UUID id, @Param("ts") long ts);

    /** Memberships of other customers that still list the device. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = "SELECT m.* FROM customer_membership m JOIN customer_membership_device d ON d.membership_id = m.id " +
            "WHERE d.device_id = :deviceId AND m.customer_id <> :customerId", nativeQuery = true)
    List<CustomerMembershipEntity> findStaleByDevice(@Param("deviceId") UUID deviceId, @Param("customerId") UUID customerId);

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Modifying
    @Query(value = "DELETE FROM customer_membership_device d USING customer_membership m " +
            "WHERE m.id = d.membership_id AND d.device_id = :deviceId AND m.customer_id <> :customerId", nativeQuery = true)
    void deleteStaleDevice(@Param("deviceId") UUID deviceId, @Param("customerId") UUID customerId);

}
