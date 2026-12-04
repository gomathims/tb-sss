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
package org.thingsboard.server.dao.membership;

import com.datastax.oss.driver.api.core.uuid.Uuids;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.thingsboard.server.common.data.StringUtils;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.membership.CustomRole;
import org.thingsboard.server.common.data.membership.RolePermissions;
import org.thingsboard.server.dao.exception.DataValidationException;
import org.thingsboard.server.dao.model.sql.CustomRoleEntity;
import org.thingsboard.server.dao.sql.membership.CustomRoleRepository;
import org.thingsboard.server.dao.sql.membership.CustomerMembershipRepository;

import java.util.List;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class CustomRoleServiceImpl implements CustomRoleService {

    private final CustomRoleRepository roleRepository;
    private final CustomerMembershipRepository membershipRepository;
    private final MembershipCache membershipCache;

    @Override
    public CustomRole findById(TenantId tenantId, UUID roleId) {
        if (roleId == null) {
            return null;
        }
        return membershipCache.getRole(roleId, id -> roleRepository.findById(id).map(CustomRoleEntity::toData))
                .filter(r -> r.getTenantId().equals(tenantId))
                .orElse(null);
    }

    @Override
    public List<CustomRole> findByTenantId(TenantId tenantId) {
        return roleRepository.findByTenantIdOrderByNameAsc(tenantId.getId()).stream().map(CustomRoleEntity::toData).toList();
    }

    @Override
    @Transactional
    public CustomRole save(TenantId tenantId, CustomRole role) {
        if (StringUtils.isBlank(role.getName())) {
            throw new DataValidationException("Role name should be specified!");
        }
        role.setName(role.getName().trim());
        if (role.getPermissions() == null) {
            role.setPermissions(new RolePermissions());
        }
        if (role.getId() == null) {
            UUID id = Uuids.timeBased();
            role.setId(id);
            role.setCreatedTime(Uuids.unixTimestamp(id));
        } else {
            CustomRoleEntity existing = roleRepository.findById(role.getId()).orElse(null);
            if (existing == null || !existing.getTenantId().equals(tenantId.getId())) {
                throw new DataValidationException("Role not found!");
            }
            role.setCreatedTime(existing.getCreatedTime());
        }
        role.setTenantId(tenantId);
        CustomRoleEntity sameName = roleRepository.findByTenantIdAndName(tenantId.getId(), role.getName());
        if (sameName != null && !sameName.getId().equals(role.getId())) {
            throw new DataValidationException("Role with name '" + role.getName() + "' already exists!");
        }
        CustomRole saved = roleRepository.save(new CustomRoleEntity(role)).toData();
        membershipCache.evictRole(saved.getId());
        return saved;
    }

    @Override
    @Transactional
    public void delete(TenantId tenantId, UUID roleId) {
        CustomRole role = findById(tenantId, roleId);
        if (role == null) {
            throw new DataValidationException("Role not found!");
        }
        if (membershipRepository.existsByRoleId(roleId)) {
            throw new DataValidationException("Role '" + role.getName() + "' is assigned to one or more memberships and can't be deleted!");
        }
        roleRepository.deleteById(roleId);
        membershipCache.evictRole(roleId);
    }
}
