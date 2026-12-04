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
import org.thingsboard.server.common.data.User;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.id.EntityId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.id.UserId;
import org.thingsboard.server.common.data.membership.CustomerMembership;
import org.thingsboard.server.common.data.membership.MembershipStatus;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.dao.customer.CustomerService;
import org.thingsboard.server.dao.membership.CustomRoleService;
import org.thingsboard.server.dao.membership.CustomerMembershipService;
import org.thingsboard.server.dao.user.UserService;
import org.thingsboard.server.service.security.exception.NoCustomerAccessException;
import org.thingsboard.server.service.security.model.SecurityUser;
import org.thingsboard.server.service.security.model.UserPrincipal;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DefaultActiveCustomerServiceTest {

    private final TenantId tenantId = TenantId.fromUUID(UUID.randomUUID());
    private final CustomerId none = new CustomerId(EntityId.NULL_UUID);
    private final CustomerId a = new CustomerId(UUID.randomUUID());
    private final CustomerId c = new CustomerId(UUID.randomUUID());
    private final UserId userId = new UserId(UUID.randomUUID());
    private final User dbUser = new User(userId);
    private CustomerMembershipService memberships;
    private DefaultActiveCustomerService service;

    @BeforeEach
    void setUp() {
        memberships = mock(CustomerMembershipService.class);
        UserService userService = mock(UserService.class);
        when(userService.findUserById(any(), any())).thenReturn(dbUser);
        service = new DefaultActiveCustomerService(memberships, mock(CustomRoleService.class), mock(CustomerService.class), userService);
    }

    @Test
    void invitedOnlyUserStartsInTheInvitingCustomer() {
        dbUser.setCustomerId(none);
        when(memberships.findByUserId(userId)).thenReturn(List.of(membership(a, MembershipStatus.ACTIVE)));
        assertThat(activate()).isEqualTo(a);
        assertThat(service.isOwner(su(), a)).isFalse();
        assertThat(service.getAccessibleCustomers(su())).hasSize(1);
        assertThat(service.canAccessCustomer(su(), none)).isFalse();
    }

    @Test
    void invitedUserWhoBoughtADeviceStartsInTheirOwnCustomer() {
        dbUser.setCustomerId(c);
        when(memberships.findByUserId(userId)).thenReturn(List.of(membership(a, MembershipStatus.ACTIVE)));
        assertThat(activate()).isEqualTo(c);
        assertThat(service.isOwner(su(), c)).isTrue();
        assertThat(service.isOwner(su(), a)).isFalse();
        assertThat(service.getAccessibleCustomers(su())).hasSize(2);
    }

    @Test
    void removedOrSuspendedInvitedUserCannotLogIn() {
        dbUser.setCustomerId(none);
        when(memberships.findByUserId(userId)).thenReturn(List.of());
        assertThatThrownBy(this::activate).isInstanceOf(NoCustomerAccessException.class);
        when(memberships.findByUserId(userId)).thenReturn(List.of(membership(a, MembershipStatus.SUSPENDED)));
        assertThatThrownBy(this::activate).isInstanceOf(NoCustomerAccessException.class);
        dbUser.setCustomerId(null);
        assertThatThrownBy(this::activate).isInstanceOf(NoCustomerAccessException.class);
    }

    private CustomerId activate() {
        SecurityUser su = su();
        service.applyActiveCustomer(su);
        return su.getCustomerId();
    }

    private SecurityUser su() {
        SecurityUser su = new SecurityUser(userId);
        su.setTenantId(tenantId);
        su.setAuthority(Authority.CUSTOMER_USER);
        su.setUserPrincipal(new UserPrincipal(UserPrincipal.Type.USER_NAME, "user@example.com"));
        return su;
    }

    private CustomerMembership membership(CustomerId customerId, MembershipStatus status) {
        CustomerMembership m = new CustomerMembership();
        m.setId(UUID.randomUUID());
        m.setTenantId(tenantId);
        m.setCustomerId(customerId);
        m.setUserId(userId);
        m.setStatus(status);
        return m;
    }
}
