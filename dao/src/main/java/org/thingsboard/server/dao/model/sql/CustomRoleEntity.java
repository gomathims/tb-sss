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
package org.thingsboard.server.dao.model.sql;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.PostgreSQLJsonPGObjectJsonbType;
import org.thingsboard.common.util.JacksonUtil;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.membership.CustomRole;
import org.thingsboard.server.common.data.membership.RolePermissions;
import org.thingsboard.server.dao.model.ToData;
import org.thingsboard.server.dao.util.mapping.JsonConverter;

import java.util.UUID;

@Data
@NoArgsConstructor
@Entity
@Table(name = "custom_role")
public class CustomRoleEntity implements ToData<CustomRole> {

    @Id
    @Column(name = "id", columnDefinition = "uuid")
    private UUID id;

    @Column(name = "created_time", updatable = false)
    private long createdTime;

    @Column(name = "tenant_id", columnDefinition = "uuid")
    private UUID tenantId;

    @Column(name = "name")
    private String name;

    @Column(name = "description")
    private String description;

    @Convert(converter = JsonConverter.class)
    @JdbcType(PostgreSQLJsonPGObjectJsonbType.class)
    @Column(name = "permissions", columnDefinition = "jsonb")
    private JsonNode permissions;

    public CustomRoleEntity(CustomRole role) {
        this.id = role.getId();
        this.createdTime = role.getCreatedTime();
        this.tenantId = role.getTenantId().getId();
        this.name = role.getName();
        this.description = role.getDescription();
        this.permissions = JacksonUtil.valueToTree(role.getPermissions() != null ? role.getPermissions() : new RolePermissions());
    }

    @Override
    public CustomRole toData() {
        CustomRole role = new CustomRole();
        role.setId(id);
        role.setCreatedTime(createdTime);
        role.setTenantId(TenantId.fromUUID(tenantId));
        role.setName(name);
        role.setDescription(description);
        role.setPermissions(permissions != null ? JacksonUtil.treeToValue(permissions, RolePermissions.class) : new RolePermissions());
        return role;
    }
}
