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

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.id.DeviceId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.id.UserId;
import org.thingsboard.server.common.data.membership.CustomerMembership;
import org.thingsboard.server.common.data.membership.DeviceScope;
import org.thingsboard.server.common.data.membership.MembershipStatus;
import org.thingsboard.server.dao.model.ToData;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Data
@NoArgsConstructor
@Entity
@Table(name = "customer_membership")
public class CustomerMembershipEntity implements ToData<CustomerMembership> {

    @Id
    @Column(name = "id", columnDefinition = "uuid")
    private UUID id;

    @Column(name = "created_time", updatable = false)
    private long createdTime;

    @Column(name = "tenant_id", columnDefinition = "uuid")
    private UUID tenantId;

    @Column(name = "customer_id", columnDefinition = "uuid")
    private UUID customerId;

    @Column(name = "user_id", columnDefinition = "uuid")
    private UUID userId;

    @Column(name = "role_id", columnDefinition = "uuid")
    private UUID roleId;

    @Column(name = "device_scope")
    private String deviceScope;

    @Column(name = "status")
    private String status;

    @Column(name = "invited_by", columnDefinition = "uuid")
    private UUID invitedBy;

    @Column(name = "last_active_time")
    private long lastActiveTime;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "customer_membership_device", joinColumns = @JoinColumn(name = "membership_id"))
    @Column(name = "device_id", columnDefinition = "uuid")
    private Set<UUID> deviceIds = new LinkedHashSet<>();

    public CustomerMembershipEntity(CustomerMembership m) {
        this.id = m.getId();
        this.createdTime = m.getCreatedTime();
        this.tenantId = m.getTenantId().getId();
        this.customerId = m.getCustomerId().getId();
        this.userId = m.getUserId().getId();
        this.roleId = m.getRoleId();
        this.deviceScope = (m.getDeviceScope() != null ? m.getDeviceScope() : DeviceScope.ALL).name();
        this.status = (m.getStatus() != null ? m.getStatus() : MembershipStatus.ACTIVE).name();
        this.invitedBy = m.getInvitedBy() != null ? m.getInvitedBy().getId() : null;
        this.lastActiveTime = m.getLastActiveTime();
        if (m.getDeviceIds() != null) {
            this.deviceIds = m.getDeviceIds().stream().map(DeviceId::getId).collect(Collectors.toCollection(LinkedHashSet::new));
        }
    }

    @Override
    public CustomerMembership toData() {
        CustomerMembership m = new CustomerMembership();
        m.setId(id);
        m.setCreatedTime(createdTime);
        m.setTenantId(TenantId.fromUUID(tenantId));
        m.setCustomerId(new CustomerId(customerId));
        m.setUserId(new UserId(userId));
        m.setRoleId(roleId);
        m.setDeviceScope(DeviceScope.valueOf(deviceScope));
        m.setStatus(MembershipStatus.valueOf(status));
        m.setInvitedBy(invitedBy != null ? new UserId(invitedBy) : null);
        m.setLastActiveTime(lastActiveTime);
        if (deviceIds != null) {
            m.setDeviceIds(deviceIds.stream().map(DeviceId::new).collect(Collectors.toCollection(LinkedHashSet::new)));
        }
        return m;
    }
}
