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

import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.common.data.id.EntityId;
import org.thingsboard.server.common.data.id.UserId;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.thingsboard.server.common.data.User;
import org.thingsboard.server.common.data.exception.ThingsboardErrorCode;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.membership.CustomRole;
import org.thingsboard.server.common.data.membership.CustomerMembership;
import org.thingsboard.server.common.data.membership.CustomerMembershipInfo;
import org.thingsboard.server.common.data.membership.MembershipInviteRequest;
import org.thingsboard.server.common.data.security.UserCredentials;
import org.thingsboard.server.common.data.security.model.JwtPair;
import org.thingsboard.server.config.annotations.ApiOperation;
import org.thingsboard.server.queue.util.TbCoreComponent;
import org.thingsboard.server.service.membership.ActiveCustomerService;
import org.thingsboard.server.service.membership.TbMembershipService;
import org.thingsboard.server.service.security.model.SecurityUser;
import org.thingsboard.server.service.security.model.UserPrincipal;
import org.thingsboard.server.service.security.model.token.JwtTokenFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.thingsboard.server.controller.ControllerConstants.CUSTOMER_ID_PARAM_DESCRIPTION;
import static org.thingsboard.server.controller.UserController.YOU_DON_T_HAVE_PERMISSION_TO_PERFORM_THIS_OPERATION;

@RestController
@TbCoreComponent
@RequiredArgsConstructor
@RequestMapping("/api")
public class CustomerMembershipController extends BaseController {

    private final TbMembershipService tbMembershipService;
    private final ActiveCustomerService activeCustomerService;
    private final JwtTokenFactory tokenFactory;

    // ---------- current user ----------

    @ApiOperation(value = "Get customers accessible by the current user (getAccessibleCustomers)",
            notes = "Customers the current customer user can switch to: the user's own customer plus every customer that invited them.")
    @PreAuthorize("hasAuthority('CUSTOMER_USER')")
    @GetMapping("/user/accessibleCustomers")
    public List<CustomerMembershipInfo> getAccessibleCustomers() throws ThingsboardException {
        return activeCustomerService.getAccessibleCustomers(getCurrentUser());
    }

    @ApiOperation(value = "Switch active customer (switchActiveCustomer)",
            notes = "Issues a new token pair in which the given customer is active. The user must be an active member of that customer.")
    @PreAuthorize("hasAuthority('CUSTOMER_USER')")
    @PostMapping("/user/activeCustomer/{customerId}")
    public JwtPair switchActiveCustomer(@Parameter(description = CUSTOMER_ID_PARAM_DESCRIPTION)
                                        @PathVariable("customerId") String strCustomerId) throws ThingsboardException {
        checkParameter("customerId", strCustomerId);
        CustomerId customerId = new CustomerId(toUUID(strCustomerId));
        SecurityUser current = getCurrentUser();
        if (current.getUserPrincipal() == null || current.getUserPrincipal().getType() != UserPrincipal.Type.USER_NAME
                || !activeCustomerService.canAccessCustomer(current, customerId)) {
            throw new ThingsboardException(YOU_DON_T_HAVE_PERMISSION_TO_PERFORM_THIS_OPERATION, ThingsboardErrorCode.PERMISSION_DENIED);
        }
        User user = checkNotNull(userService.findUserById(current.getTenantId(), current.getId()));
        UserCredentials credentials = checkNotNull(userService.findUserCredentialsByUserId(current.getTenantId(), current.getId()));
        SecurityUser securityUser = new SecurityUser(user, credentials.isEnabled(), current.getUserPrincipal());
        securityUser.setRequestedCustomerId(customerId);
        return tokenFactory.createTokenPair(securityUser);
    }

    @ApiOperation(value = "Get effective permissions of the current user (getEffectivePermissions)",
            notes = "Role and device scope of the current user in the active customer. 'restricted' is false for users without a membership " +
                    "in their own customer, who keep the default customer user permissions.")
    @PreAuthorize("hasAuthority('CUSTOMER_USER')")
    @GetMapping("/user/effectivePermissions")
    public Map<String, Object> getEffectivePermissions() throws ThingsboardException {
        SecurityUser current = getCurrentUser();
        CustomerMembership m = activeCustomerService.getActiveMembership(current);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("customerId", current.getCustomerId());
        result.put("restricted", m != null);
        result.put("owner", activeCustomerService.isOwner(current, current.getCustomerId()));
        if (m != null) {
            CustomRole role = activeCustomerService.getActiveRole(current);
            result.put("roleId", m.getRoleId());
            result.put("roleName", role != null ? role.getName() : null);
            result.put("deviceScope", m.getDeviceScope());
            result.put("deviceIds", m.getDeviceIds());
            result.put("permissions", role != null ? role.getPermissions() : null);
        }
        return result;
    }

    // ---------- membership management ----------

    @ApiOperation(value = "Get customer memberships (getCustomerMemberships)",
            notes = "Users with access to the customer. Available to tenant administrators and to owners of the customer.")
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN', 'CUSTOMER_USER')")
    @GetMapping("/customer/{customerId}/memberships")
    public List<CustomerMembershipInfo> getCustomerMemberships(@Parameter(description = CUSTOMER_ID_PARAM_DESCRIPTION)
                                                               @PathVariable("customerId") String strCustomerId) throws ThingsboardException {
        checkParameter("customerId", strCustomerId);
        return tbMembershipService.getCustomerMemberships(getCurrentUser(), new CustomerId(toUUID(strCustomerId)));
    }

    @ApiOperation(value = "Invite a user to a customer (inviteCustomerMember)",
            notes = "Adds an existing user (matched by email) to the customer, or creates a new customer user and sends an activation email.")
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN', 'CUSTOMER_USER')")
    @PostMapping("/customer/{customerId}/membership/invite")
    public CustomerMembershipInfo inviteCustomerMember(@Parameter(description = CUSTOMER_ID_PARAM_DESCRIPTION)
                                                       @PathVariable("customerId") String strCustomerId,
                                                       @RequestBody MembershipInviteRequest inviteRequest,
                                                       @RequestParam(required = false, defaultValue = "true") boolean sendActivationMail,
                                                       HttpServletRequest request) throws ThingsboardException {
        checkParameter("customerId", strCustomerId);
        return tbMembershipService.invite(getCurrentUser(), new CustomerId(toUUID(strCustomerId)), inviteRequest, sendActivationMail, request);
    }

    @ApiOperation(value = "Update a membership (updateCustomerMembership)",
            notes = "Changes the role, device scope, selected devices or status of a membership.")
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN', 'CUSTOMER_USER')")
    @PostMapping("/customer/membership")
    public CustomerMembershipInfo updateCustomerMembership(@RequestBody CustomerMembership membership) throws ThingsboardException {
        if (membership == null || membership.getId() == null) {
            throw new ThingsboardException("Membership id should be specified!", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        return tbMembershipService.update(getCurrentUser(), membership);
    }

    @ApiOperation(value = "Remove a membership (deleteCustomerMembership)",
            notes = "Removes the user's access to the customer. The account is kept; a user without any customer left can't log in until invited again.")
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN', 'CUSTOMER_USER')")
    @DeleteMapping("/customer/membership/{membershipId}")
    public void deleteCustomerMembership(@PathVariable("membershipId") String strMembershipId) throws ThingsboardException {
        checkParameter("membershipId", strMembershipId);
        tbMembershipService.remove(getCurrentUser(), toUUID(strMembershipId));
    }

    @ApiOperation(value = "Make a user an owner (makeCustomerOwner)",
            notes = "Gives a user without an own customer full access to the customer and removes their membership in it.")
    @PreAuthorize("hasAuthority('TENANT_ADMIN')")
    @PostMapping("/customer/{customerId}/user/{userId}/owner")
    public void makeCustomerOwner(@PathVariable("customerId") String strCustomerId, @PathVariable("userId") String strUserId) throws ThingsboardException {
        tbMembershipService.makeOwner(getCurrentUser(), new CustomerId(toUUID(strCustomerId)), new UserId(toUUID(strUserId)));
    }

    @ApiOperation(value = "Change an owner to an invited user (makeCustomerMember)",
            notes = "Role, device scope and devices are taken from the request. The only owner of a customer can't be changed.")
    @PreAuthorize("hasAuthority('TENANT_ADMIN')")
    @PostMapping("/customer/{customerId}/user/{userId}/membership")
    public CustomerMembershipInfo makeCustomerMember(@PathVariable("customerId") String strCustomerId, @PathVariable("userId") String strUserId,
                                                     @RequestBody CustomerMembership membership) throws ThingsboardException {
        return tbMembershipService.makeInvited(getCurrentUser(), new CustomerId(toUUID(strCustomerId)), new UserId(toUUID(strUserId)), membership);
    }

    @ApiOperation(value = "Get users without an own customer (getUsersWithoutCustomer)",
            notes = "Customer users of the tenant who were only invited, including those without any membership left.")
    @PreAuthorize("hasAuthority('TENANT_ADMIN')")
    @GetMapping(value = "/users/withoutCustomer", params = {"pageSize", "page"})
    public PageData<User> getUsersWithoutCustomer(@RequestParam int pageSize, @RequestParam int page,
                                                  @RequestParam(required = false) String textSearch,
                                                  @RequestParam(required = false) String sortProperty,
                                                  @RequestParam(required = false) String sortOrder) throws ThingsboardException {
        return userService.findCustomerUsers(getTenantId(), new CustomerId(EntityId.NULL_UUID),
                createPageLink(pageSize, page, textSearch, sortProperty, sortOrder));
    }
}
