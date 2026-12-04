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
package org.thingsboard.server.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.thingsboard.common.util.JacksonUtil;
import org.thingsboard.server.common.data.Customer;
import org.thingsboard.server.common.data.Device;
import org.thingsboard.server.common.data.EntityType;
import org.thingsboard.server.common.data.User;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.id.EntityId;
import org.thingsboard.server.common.data.membership.CustomRole;
import org.thingsboard.server.common.data.membership.CustomerMembership;
import org.thingsboard.server.common.data.membership.CustomerMembershipInfo;
import org.thingsboard.server.common.data.membership.DeviceScope;
import org.thingsboard.server.common.data.membership.MembershipInviteRequest;
import org.thingsboard.server.common.data.membership.MembershipStatus;
import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.common.data.page.PageLink;
import org.thingsboard.server.common.data.query.EntityCountQuery;
import org.thingsboard.server.common.data.query.EntityTypeFilter;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.dao.membership.CustomerMembershipService;
import org.thingsboard.server.dao.service.DaoSqlTest;
import org.thingsboard.server.dao.user.UserService;
import org.thingsboard.server.service.membership.MembershipAccessPolicy;
import org.thingsboard.server.service.security.auth.rest.LoginRequest;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DaoSqlTest
public class CustomerMembershipControllerTest extends AbstractControllerTest {

    private static final String INVITED = "invited@thingsboard.org";
    private static final String PASSWORD = "invitedPass";
    private static final CustomerId NONE = new CustomerId(EntityId.NULL_UUID);

    @Autowired
    private CustomerMembershipService membershipService;
    @Autowired
    private UserService userService;
    @Autowired
    private MembershipAccessPolicy accessPolicy;

    private CustomRole role;
    private Device d1;
    private Device d2;
    private Device foreign;

    @Before
    public void setUp() throws Exception {
        loginTenantAdmin();
        CustomRole r = new CustomRole();
        r.setName("Viewer " + UUID.randomUUID());
        role = doPost("/api/customRole", r, CustomRole.class);
        d1 = device("d1", customerId);
        d2 = device("d2", customerId);
        foreign = createDevice("unassigned", "unassigned");
    }

    @Test
    public void invitedUserHasNoCustomerAndSeesOnlySelectedDevices() throws Exception {
        CustomerMembershipInfo m = inviteAndActivate(DeviceScope.SELECTED, d1);
        assertThat(dbUser().getCustomerId()).isEqualTo(NONE);

        login(INVITED, PASSWORD);
        assertThat(countDevices()).isEqualTo(1);
        doGet("/api/device/" + d1.getId().getId()).andExpect(status().isOk());
        doGet("/api/device/" + d2.getId().getId()).andExpect(status().isForbidden());
        doGet("/api/device/" + foreign.getId().getId()).andExpect(status().isForbidden());
        // no management for invited users
        doGet("/api/customer/" + customerId.getId() + "/memberships").andExpect(status().isForbidden());
        // own profile can be saved without getting a customer
        User profile = doGet("/api/user/" + m.getUserId().getId(), User.class);
        profile.setFirstName("New");
        doPost("/api/user", profile).andExpect(status().isOk());
        assertThat(dbUser().getFirstName()).isEqualTo("New");
        assertThat(dbUser().getCustomerId()).isEqualTo(NONE);
    }

    @Test
    public void suspendedAndRemovedUsersLoseAccessWithAValidToken() throws Exception {
        CustomerMembershipInfo m = inviteAndActivate(DeviceScope.SELECTED, d1);
        login(INVITED, PASSWORD);
        String userToken = token;
        String userRefresh = refreshToken;
        doGet("/api/device/" + d1.getId().getId()).andExpect(status().isOk());

        loginTenantAdmin();
        m.setStatus(MembershipStatus.SUSPENDED);
        doPost("/api/customer/membership", m, CustomerMembershipInfo.class);
        token = userToken;
        doPost("/api/entitiesQuery/count", countQuery()).andExpect(status().isUnauthorized());
        doGet("/api/auth/user").andExpect(status().isUnauthorized());
        token = null;
        doPost("/api/auth/token", JacksonUtil.newObjectNode().put("refreshToken", userRefresh)).andExpect(status().isUnauthorized());

        loginTenantAdmin();
        doDelete("/api/customer/membership/" + m.getId()).andExpect(status().isOk());
        token = userToken;
        doPost("/api/entitiesQuery/count", countQuery()).andExpect(status().isUnauthorized());
        resetTokens();
        doPost("/api/auth/login", new LoginRequest(INVITED, PASSWORD)).andExpect(status().isUnauthorized())
                .andExpect(content().string(containsString("don't have access to any customer")));

        // the account is kept, a new invite restores access with the same password
        loginTenantAdmin();
        assertThat(usersWithoutCustomer()).hasSize(1);
        assertThat(userService.findUsersWithAccess(tenantId, new PageLink(100)).getData()).noneMatch(u -> INVITED.equals(u.getEmail()));
        invite(INVITED.toUpperCase(), DeviceScope.ALL);
        assertThat(userService.findUsersWithAccess(tenantId, new PageLink(100)).getData()).anyMatch(u -> INVITED.equals(u.getEmail()));
        login(INVITED, PASSWORD);
        assertThat(countDevices()).isEqualTo(2);
    }

    @Test
    public void invitedUserBecomesOwnerAndKeepsTheMembership() throws Exception {
        CustomerMembershipInfo m = inviteAndActivate(DeviceScope.SELECTED, d1);
        Customer c = new Customer();
        c.setTitle("Customer C");
        c = doPost("/api/customer", c, Customer.class);
        device("c1", c.getId());
        membershipService.makeOwner(tenantId, c.getId(), m.getUserId()); // as the device registration does

        login(INVITED, PASSWORD);
        assertThat(doGet("/api/auth/user", User.class).getCustomerId()).isEqualTo(c.getId());
        assertThat(countDevices()).isEqualTo(1);
        CustomerMembershipInfo[] customers = doGet("/api/user/accessibleCustomers", CustomerMembershipInfo[].class);
        assertThat(customers).hasSize(2);
        assertThat(customers[0].isOwner()).isTrue();
        // an owner manages their own customer only
        doGet("/api/customer/" + c.getId().getId() + "/memberships").andExpect(status().isOk());
        doGet("/api/customer/" + customerId.getId() + "/memberships").andExpect(status().isForbidden());

        JsonNode pair = readResponse(doPost("/api/user/activeCustomer/" + customerId.getId()).andExpect(status().isOk()), JsonNode.class);
        validateAndSetJwtToken(pair, INVITED);
        assertThat(countDevices()).isEqualTo(1);
        doGet("/api/device/" + d2.getId().getId()).andExpect(status().isForbidden());
        doGet("/api/customer/" + customerId.getId() + "/memberships").andExpect(status().isForbidden());

        // deleting the own customer keeps the account and the other membership
        loginTenantAdmin();
        doDelete("/api/customer/" + c.getId().getId()).andExpect(status().isOk());
        assertThat(dbUser().getCustomerId()).isEqualTo(NONE);
        login(INVITED, PASSWORD);
        assertThat(countDevices()).isEqualTo(1);
    }

    @Test
    public void ownerCannotBeInvitedAndLastOwnerIsProtected() throws Exception {
        inviteRequest(CUSTOMER_USER_EMAIL, DeviceScope.ALL).andExpect(status().isBadRequest());
        User owner = userService.findUserByEmail(tenantId, CUSTOMER_USER_EMAIL);
        doDelete("/api/user/" + owner.getId().getId()).andExpect(status().isBadRequest());
        String toMember = "/api/customer/" + customerId.getId() + "/user/" + owner.getId().getId() + "/membership";
        CustomerMembership m = new CustomerMembership();
        m.setRoleId(role.getId());
        doPost(toMember, m).andExpect(status().isBadRequest());

        // an invited user is not "another one"
        CustomerMembershipInfo invited = inviteAndActivate(DeviceScope.ALL);
        loginTenantAdmin();
        doDelete("/api/user/" + owner.getId().getId()).andExpect(status().isBadRequest());

        doPost("/api/customer/" + customerId.getId() + "/user/" + invited.getUserId().getId() + "/owner").andExpect(status().isOk());
        assertThat(membershipService.findByUserId(invited.getUserId())).isEmpty();
        doPost(toMember, m).andExpect(status().isOk());
        assertThat(userService.findUserById(tenantId, owner.getId()).getCustomerId()).isEqualTo(NONE);
        loginCustomerUser();
        doGet("/api/customer/" + customerId.getId() + "/memberships").andExpect(status().isForbidden());
        doPost(toMember, m).andExpect(status().isForbidden());

        loginTenantAdmin();
        doPost("/api/customer/" + customerId.getId() + "/user/" + owner.getId().getId() + "/owner").andExpect(status().isOk());
        doDelete("/api/user/" + owner.getId().getId()).andExpect(status().isOk());
    }

    @Test
    public void ownerManagesMembersOfOwnCustomer() throws Exception {
        loginCustomerUser();
        CustomerMembershipInfo m = invite(INVITED, DeviceScope.SELECTED, d1);
        CustomerMembershipInfo[] list = doGet("/api/customer/" + customerId.getId() + "/memberships", CustomerMembershipInfo[].class);
        assertThat(list).hasSize(2);
        assertThat(list[0].isOwner()).isTrue();
        m.setDeviceScope(DeviceScope.ALL);
        doPost("/api/customer/membership", m).andExpect(status().isOk());
        doDelete("/api/customer/membership/" + m.getId()).andExpect(status().isOk());
        doPost("/api/customer/" + customerId.getId() + "/user/" + m.getUserId().getId() + "/owner").andExpect(status().isForbidden());
    }

    @Test
    public void failedInviteLeavesNoUserBehind() throws Exception {
        CustomRole valid = role;
        role = new CustomRole();
        role.setId(UUID.randomUUID());
        inviteRequest(INVITED, DeviceScope.ALL).andExpect(status().isBadRequest());
        role = valid;
        assertThat(userService.findUserByEmail(tenantId, INVITED)).isNull();
        // and a device of nobody can't be granted
        inviteRequest(INVITED, DeviceScope.SELECTED, foreign).andExpect(status().isBadRequest());
        assertThat(userService.findUserByEmail(tenantId, INVITED)).isNull();
    }

    @Test
    public void customerUserWithoutCustomerCannotBeCreatedByApi() throws Exception {
        User u = new User();
        u.setTenantId(tenantId);
        u.setAuthority(Authority.CUSTOMER_USER);
        u.setEmail("nobody@thingsboard.org");
        doPost("/api/user", u).andExpect(status().isBadRequest());
        User owner = userService.findUserByEmail(tenantId, CUSTOMER_USER_EMAIL);
        owner.setCustomerId(NONE);
        doPost("/api/user", owner).andExpect(status().isBadRequest());
    }

    @Test
    public void deviceLeavingTheCustomerIsRemovedFromMemberships() throws Exception {
        CustomerMembershipInfo m = invite(INVITED, DeviceScope.SELECTED, d1, d2);
        doDelete("/api/customer/device/" + d1.getId().getId()).andExpect(status().isOk());
        CustomerMembership after = membershipService.findById(tenantId, m.getId());
        assertThat(after.getDeviceIds()).containsExactly(d2.getId());
        assignDeviceToCustomer(d1.getId(), customerId);
        assertThat(membershipService.findById(tenantId, m.getId()).getDeviceIds()).containsExactly(d2.getId());
        // an ordinary save keeps the grant
        doPost("/api/device", doGet("/api/device/" + d2.getId().getId(), Device.class)).andExpect(status().isOk());
        assertThat(membershipService.findById(tenantId, m.getId()).getDeviceIds()).containsExactly(d2.getId());
    }

    // ---------- helpers ----------

    private Device device(String name, CustomerId owner) throws Exception {
        Device d = createDevice(name, name + "-token");
        return assignDeviceToCustomer(d.getId(), owner);
    }

    private org.springframework.test.web.servlet.ResultActions inviteRequest(String email, DeviceScope scope, Device... devices) throws Exception {
        MembershipInviteRequest r = new MembershipInviteRequest();
        r.setEmail(email);
        r.setRoleId(role.getId());
        r.setDeviceScope(scope);
        Set<org.thingsboard.server.common.data.id.DeviceId> ids = new LinkedHashSet<>();
        for (Device d : devices) {
            ids.add(d.getId());
        }
        r.setDeviceIds(ids);
        return doPost("/api/customer/" + customerId.getId() + "/membership/invite", r);
    }

    private CustomerMembershipInfo invite(String email, DeviceScope scope, Device... devices) throws Exception {
        return readResponse(inviteRequest(email, scope, devices).andExpect(status().isOk()), CustomerMembershipInfo.class);
    }

    private CustomerMembershipInfo inviteAndActivate(DeviceScope scope, Device... devices) throws Exception {
        CustomerMembershipInfo m = invite(INVITED, scope, devices);
        ObjectNode activate = JacksonUtil.newObjectNode().put("activateToken", currentActivateToken).put("password", PASSWORD);
        resetTokens();
        doPost("/api/noauth/activate", activate).andExpect(status().isOk());
        loginTenantAdmin();
        return m;
    }

    private User dbUser() {
        return userService.findUserByEmail(tenantId, INVITED);
    }

    private List<User> usersWithoutCustomer() throws Exception {
        return doGetTyped("/api/users/withoutCustomer?pageSize=10&page=0",
                new com.fasterxml.jackson.core.type.TypeReference<PageData<User>>() {}).getData();
    }

    private EntityCountQuery countQuery() {
        EntityTypeFilter filter = new EntityTypeFilter();
        filter.setEntityType(EntityType.DEVICE);
        return new EntityCountQuery(filter);
    }

    private long countDevices() throws Exception {
        return readResponse(doPost("/api/entitiesQuery/count", countQuery()).andExpect(status().isOk()), Long.class);
    }
}
