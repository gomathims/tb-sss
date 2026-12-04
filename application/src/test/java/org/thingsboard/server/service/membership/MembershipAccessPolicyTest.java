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
package org.thingsboard.server.service.membership;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.thingsboard.server.common.data.Device;
import org.thingsboard.server.common.data.User;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.id.DeviceId;
import org.thingsboard.server.common.data.id.EntityId;
import org.thingsboard.server.service.security.auth.TokenOutdatingService;
import org.thingsboard.server.service.security.auth.jwt.JwtAuthenticationProvider;
import org.thingsboard.server.service.security.exception.JwtExpiredTokenException;
import org.thingsboard.server.service.security.model.token.JwtTokenFactory;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.id.UserId;
import org.thingsboard.server.common.data.membership.CustomRole;
import org.thingsboard.server.common.data.membership.CustomerMembership;
import org.thingsboard.server.common.data.membership.DeviceScope;
import org.thingsboard.server.common.data.membership.MembershipStatus;
import org.thingsboard.server.common.data.membership.RolePermissions;
import org.thingsboard.server.common.data.permission.MembershipQueryScope;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.dao.membership.CustomRoleService;
import org.thingsboard.server.dao.membership.CustomerMembershipService;
import org.thingsboard.server.dao.user.UserService;
import org.thingsboard.server.service.security.model.SecurityUser;
import org.thingsboard.server.service.security.model.UserPrincipal;
import org.thingsboard.server.service.security.permission.Operation;
import org.thingsboard.server.service.security.permission.Resource;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MembershipAccessPolicyTest {

    private final TenantId tenantId = TenantId.fromUUID(UUID.randomUUID());
    private final CustomerId home = new CustomerId(UUID.randomUUID());
    private final CustomerId other = new CustomerId(UUID.randomUUID());
    private final UserId userId = new UserId(UUID.randomUUID());
    private final DeviceId allowedDevice = new DeviceId(UUID.randomUUID());
    private final DeviceId otherDevice = new DeviceId(UUID.randomUUID());

    private CustomerMembershipService membershipService;
    private CustomRoleService roleService;
    private MembershipAccessPolicy policy;
    private User dbUser;

    @BeforeEach
    void setUp() {
        membershipService = mock(CustomerMembershipService.class);
        roleService = mock(CustomRoleService.class);
        UserService userService = mock(UserService.class);
        dbUser = new User(userId);
        dbUser.setTenantId(tenantId);
        dbUser.setCustomerId(home);
        dbUser.setAuthority(Authority.CUSTOMER_USER);
        when(userService.findUserById(any(), any())).thenReturn(dbUser);

        policy = new MembershipAccessPolicy();
        ReflectionTestUtils.setField(policy, "membershipService", membershipService);
        ReflectionTestUtils.setField(policy, "roleService", roleService);
        ReflectionTestUtils.setField(policy, "userService", userService);
    }

    @Test
    void tenantAdminIsNeverRestricted() {
        SecurityUser admin = user(null);
        admin.setAuthority(Authority.TENANT_ADMIN);
        assertThat(policy.getState(admin).isRestricted()).isFalse();
        assertThat(policy.getState(admin).denied()).isFalse();
    }

    @Test
    void legacyUserInOwnCustomerKeepsFullAccess() {
        SecurityUser su = user(home);
        assertThat(policy.hasPermission(su, Resource.DEVICE, Operation.WRITE, otherDevice, device(otherDevice, home))).isTrue();
        assertThat(policy.getRestrictedMembershipId(su)).isNull();
    }

    @Test
    void tokenForCustomerWithoutMembershipIsDenied() {
        SecurityUser su = user(other);
        assertThat(policy.hasPermission(su, Resource.DEVICE, Operation.READ, otherDevice, device(otherDevice, other))).isFalse();
        assertThat(policy.hasPermission(su, Resource.WIDGETS_BUNDLE, Operation.READ)).isFalse();
    }

    @Test
    void suspendedMembershipIsDenied() {
        membership(other, DeviceScope.ALL, MembershipStatus.SUSPENDED, new RolePermissions());
        assertThat(policy.hasPermission(user(other), Resource.DEVICE, Operation.READ, otherDevice, device(otherDevice, other))).isFalse();
    }

    @Test
    void suspendedMemberSeesNothingInQueries() {
        membership(other, DeviceScope.SELECTED, MembershipStatus.SUSPENDED, new RolePermissions());
        assertQueriesDenied(user(other));
    }

    @Test
    void removedMemberSeesNothingInQueries() {
        assertQueriesDenied(user(other));
    }

    @Test
    void customerUserWithoutCustomerIsDenied() {
        assertQueriesDenied(user(null));
        assertQueriesDenied(user(new CustomerId(EntityId.NULL_UUID)));
    }

    @Test
    void denialIsRecheckedAfterAccessWasGranted() {
        SecurityUser su = user(other);
        assertThat(policy.getState(su).denied()).isTrue();
        dbUser.setCustomerId(other); // e.g. registered a device; nobody evicted the cache of this node
        assertThat(policy.getState(su).denied()).isFalse();
    }

    @Test
    void deniedTokenIsRejectedAtAuthentication() {
        JwtTokenFactory tokenFactory = mock(JwtTokenFactory.class);
        when(tokenFactory.parseAccessJwtToken("token")).thenReturn(user(other));
        JwtAuthenticationProvider provider = new JwtAuthenticationProvider(tokenFactory, mock(TokenOutdatingService.class), policy);
        assertThatThrownBy(() -> provider.authenticate("token")).isInstanceOf(JwtExpiredTokenException.class);
        membership(other, DeviceScope.ALL, MembershipStatus.ACTIVE, new RolePermissions());
        assertThat(provider.authenticate("token").getCustomerId()).isEqualTo(other);
    }

    private void assertQueriesDenied(SecurityUser su) {
        assertThat(policy.getState(su).denied()).isTrue();
        assertThat(policy.getState(su).isDeviceVisible(allowedDevice.getId())).isFalse();
        assertThat(policy.runScoped(su, MembershipQueryScope::isDenied)).isTrue();
        assertThat(MembershipQueryScope.isDenied()).isFalse();
    }

    @Test
    void selectedDeviceScopeLimitsDevices() {
        CustomerMembership m = membership(other, DeviceScope.SELECTED, MembershipStatus.ACTIVE, new RolePermissions());
        SecurityUser su = user(other);
        assertThat(policy.hasPermission(su, Resource.DEVICE, Operation.READ, allowedDevice, device(allowedDevice, other))).isTrue();
        assertThat(policy.hasPermission(su, Resource.DEVICE, Operation.READ_TELEMETRY, otherDevice, device(otherDevice, other))).isFalse();
        assertThat(policy.getRestrictedMembershipId(su)).isEqualTo(m.getId());
        assertThat(policy.runScoped(su, MembershipQueryScope::getRestrictedMembershipId)).isEqualTo(m.getId());
        assertThat(MembershipQueryScope.getRestrictedMembershipId()).isNull();
    }

    @Test
    void allDeviceScopeIsNotQueryRestricted() {
        membership(other, DeviceScope.ALL, MembershipStatus.ACTIVE, new RolePermissions());
        SecurityUser su = user(other);
        assertThat(policy.hasPermission(su, Resource.DEVICE, Operation.READ, otherDevice, device(otherDevice, other))).isTrue();
        assertThat(policy.getRestrictedMembershipId(su)).isNull();
    }

    @Test
    void roleControlsWriteOperations() {
        RolePermissions p = new RolePermissions();
        p.setRpcMethods(Set.of("setMode"));
        p.setWritableAttributes(Map.of("SHARED_SCOPE", Set.of("setpoint")));
        membership(other, DeviceScope.ALL, MembershipStatus.ACTIVE, p);
        SecurityUser su = user(other);
        Device d = device(allowedDevice, other);

        assertThat(policy.hasPermission(su, Resource.DEVICE, Operation.WRITE, allowedDevice, d)).isFalse();
        assertThat(policy.hasPermission(su, Resource.DEVICE, Operation.READ_CREDENTIALS, allowedDevice, d)).isFalse();
        assertThat(policy.hasPermission(su, Resource.DEVICE, Operation.WRITE_TELEMETRY, allowedDevice, d)).isFalse();
        assertThat(policy.hasPermission(su, Resource.DEVICE, Operation.WRITE_ATTRIBUTES, allowedDevice, d)).isTrue();
        assertThat(policy.hasPermission(su, Resource.DEVICE, Operation.RPC_CALL, allowedDevice, d)).isTrue();
    }

    @Test
    void rpcAllowList() throws ThingsboardException {
        RolePermissions p = new RolePermissions();
        p.setRpcMethods(Set.of("setMode"));
        membership(other, DeviceScope.ALL, MembershipStatus.ACTIVE, p);
        SecurityUser su = user(other);
        policy.checkRpc(su, "setMode");
        assertThatThrownBy(() -> policy.checkRpc(su, "reboot")).isInstanceOf(ThingsboardException.class);
    }

    @Test
    void roleWithoutRpcCannotCallAnything() {
        membership(other, DeviceScope.ALL, MembershipStatus.ACTIVE, new RolePermissions());
        SecurityUser su = user(other);
        assertThat(policy.hasPermission(su, Resource.DEVICE, Operation.RPC_CALL, allowedDevice, device(allowedDevice, other))).isFalse();
        assertThatThrownBy(() -> policy.checkRpc(su, "setMode")).isInstanceOf(ThingsboardException.class);
    }

    @Test
    void attributeAllowListPerScope() throws ThingsboardException {
        RolePermissions p = new RolePermissions();
        p.setWritableAttributes(Map.of("SHARED_SCOPE", Set.of("setpoint"), "SERVER_SCOPE", Set.of(RolePermissions.WILDCARD)));
        membership(other, DeviceScope.ALL, MembershipStatus.ACTIVE, p);
        SecurityUser su = user(other);
        policy.checkAttributeWrite(su, "SHARED_SCOPE", List.of("setpoint"));
        policy.checkAttributeWrite(su, "SERVER_SCOPE", List.of("anything", "else"));
        assertThatThrownBy(() -> policy.checkAttributeWrite(su, "SHARED_SCOPE", List.of("setpoint", "mode")))
                .isInstanceOf(ThingsboardException.class);
    }

    @Test
    void legacyUserIsNotLimitedByAllowLists() throws ThingsboardException {
        SecurityUser su = user(home);
        policy.checkRpc(su, "reboot");
        policy.checkAttributeWrite(su, "SHARED_SCOPE", List.of("anything"));
    }

    private SecurityUser user(CustomerId activeCustomer) {
        SecurityUser su = new SecurityUser(userId);
        su.setTenantId(tenantId);
        su.setCustomerId(activeCustomer);
        su.setAuthority(Authority.CUSTOMER_USER);
        su.setUserPrincipal(new UserPrincipal(UserPrincipal.Type.USER_NAME, "user@example.com"));
        return su;
    }

    private Device device(DeviceId id, CustomerId customerId) {
        Device d = new Device(id);
        d.setTenantId(tenantId);
        d.setCustomerId(customerId);
        return d;
    }

    private CustomerMembership membership(CustomerId customerId, DeviceScope scope, MembershipStatus status, RolePermissions permissions) {
        CustomRole role = new CustomRole();
        role.setId(UUID.randomUUID());
        role.setTenantId(tenantId);
        role.setName("role");
        role.setPermissions(permissions);
        CustomerMembership m = new CustomerMembership();
        m.setId(UUID.randomUUID());
        m.setTenantId(tenantId);
        m.setCustomerId(customerId);
        m.setUserId(userId);
        m.setRoleId(role.getId());
        m.setDeviceScope(scope);
        m.setStatus(status);
        m.setDeviceIds(Set.of(allowedDevice));
        when(membershipService.findByCustomerIdAndUserId(customerId, userId)).thenReturn(m);
        when(roleService.findById(tenantId, role.getId())).thenReturn(role);
        return m;
    }
}
