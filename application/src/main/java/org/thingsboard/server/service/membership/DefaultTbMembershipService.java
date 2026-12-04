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

import org.thingsboard.server.common.data.UserActivationLink;
import org.thingsboard.server.service.entitiy.TbLogEntityActionService;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.JsonNode;
import org.thingsboard.common.util.JacksonUtil;
import org.thingsboard.server.common.data.id.UserId;
import org.thingsboard.server.common.data.DashboardInfo;
import org.thingsboard.server.common.data.security.UserCredentials;
import org.thingsboard.server.common.data.page.PageDataIterable;
import org.thingsboard.server.common.data.audit.ActionType;
import org.thingsboard.rule.engine.api.MailService;
import org.thingsboard.server.dao.dashboard.DashboardService;
import org.springframework.beans.factory.annotation.Value;
import java.util.ArrayList;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.thingsboard.server.common.data.Customer;
import org.thingsboard.server.common.data.StringUtils;
import org.thingsboard.server.common.data.User;
import org.thingsboard.server.common.data.exception.ThingsboardErrorCode;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.membership.CustomRole;
import org.thingsboard.server.common.data.membership.CustomerMembership;
import org.thingsboard.server.common.data.membership.CustomerMembershipInfo;
import org.thingsboard.server.common.data.membership.MembershipInviteRequest;
import org.thingsboard.server.common.data.membership.MembershipStatus;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.dao.customer.CustomerService;
import org.thingsboard.server.dao.membership.CustomRoleService;
import org.thingsboard.server.dao.membership.CustomerMembershipService;
import org.thingsboard.server.dao.user.UserService;
import org.thingsboard.server.queue.util.TbCoreComponent;
import org.thingsboard.server.service.entitiy.user.TbUserService;
import org.thingsboard.server.service.security.model.SecurityUser;

import java.util.List;
import java.util.UUID;

@Service
@TbCoreComponent
@Slf4j
@RequiredArgsConstructor
public class DefaultTbMembershipService implements TbMembershipService {

    private static final String NO_PERMISSION = "You don't have permission to manage users of this customer!";

    private final CustomerMembershipService membershipService;
    private final CustomRoleService roleService;
    private final CustomerService customerService;
    private final UserService userService;
    private final TbUserService tbUserService;
    private final ActiveCustomerService activeCustomerService;
    private final MembershipAccessPolicy accessPolicy;
    private final DashboardService dashboardService;
    private final MailService mailService;
    private final TbLogEntityActionService logEntityActionService;

    @Value("${HOME_DASHBOARD_NAME:}")
    private String homeDashboardName;

    @Override
    public List<CustomerMembershipInfo> getCustomerMemberships(SecurityUser caller, CustomerId customerId) throws ThingsboardException {
        checkCanManage(caller, customerId);
        List<CustomerMembershipInfo> result = new ArrayList<>();
        for (User owner : new PageDataIterable<>(link -> userService.findCustomerUsers(caller.getTenantId(), customerId, link), 1000)) {
            CustomerMembership m = new CustomerMembership();
            m.setTenantId(caller.getTenantId());
            m.setCustomerId(customerId);
            m.setUserId(owner.getId());
            CustomerMembershipInfo info = toInfo(caller, m);
            info.setOwner(true);
            result.add(info);
        }
        membershipService.findByCustomerId(customerId).stream().map(m -> toInfo(caller, m)).forEach(result::add);
        return result;
    }

    @Override
    public CustomerMembershipInfo invite(SecurityUser caller, CustomerId customerId, MembershipInviteRequest request,
                                         boolean sendActivationMail, HttpServletRequest httpRequest) throws ThingsboardException {
        checkCanManage(caller, customerId);
        if (request == null || StringUtils.isBlank(request.getEmail())) {
            throw new ThingsboardException("Email should be specified!", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        String email = request.getEmail().trim();
        User user = userService.findUserByEmailIgnoreCase(email);
        if (user != null && (!caller.getTenantId().equals(user.getTenantId()) || user.getAuthority() != Authority.CUSTOMER_USER)) {
            throw new ThingsboardException("User with email '" + email + "' can't be added to a customer!", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }

        CustomerMembership m = new CustomerMembership();
        m.setCustomerId(customerId);
        m.setRoleId(request.getRoleId());
        m.setDeviceScope(request.getDeviceScope());
        m.setDeviceIds(request.getDeviceIds());
        m.setStatus(MembershipStatus.ACTIVE);
        m.setInvitedBy(caller.getId());
        CustomerMembership saved;
        boolean newUser = user == null;
        if (newUser) {
            user = new User();
            user.setTenantId(caller.getTenantId());
            user.setCustomerId(customerId);
            user.setAuthority(Authority.CUSTOMER_USER);
            user.setEmail(email);
            user.setFirstName(request.getFirstName());
            user.setLastName(request.getLastName());
            user.setAdditionalInfo(getHomeDashboardInfo(caller));
            saved = membershipService.inviteNewUser(caller.getTenantId(), user, m);
            user = userService.findUserById(caller.getTenantId(), saved.getUserId());
            logEntityActionService.logEntityAction(caller.getTenantId(), user.getId(), user, customerId, ActionType.ADDED, caller);
        } else {
            m.setUserId(user.getId());
            saved = membershipService.save(caller.getTenantId(), m);
        }
        accessPolicy.evict(customerId, user.getId());
        log.info("[{}] User [{}] added [{}] to customer [{}] (new user: {})", caller.getTenantId(), caller.getId(), user.getId(), customerId, newUser);
        if (sendActivationMail) {
            sendActivationMailIfNeeded(caller, customerId, user, httpRequest);
        }
        return toInfo(caller, saved);
    }

    private void sendActivationMailIfNeeded(SecurityUser caller, CustomerId customerId, User user, HttpServletRequest httpRequest) throws ThingsboardException {
        UserCredentials credentials = userService.findUserCredentialsByUserId(caller.getTenantId(), user.getId());
        // A user blocked by an administrator has a password and stays blocked; a new one has an activation token.
        if (credentials == null || credentials.isEnabled() || credentials.getActivateToken() == null) {
            return;
        }
        try {
            UserActivationLink link = tbUserService.getActivationLink(caller.getTenantId(), customerId, user.getId(), httpRequest);
            mailService.sendActivationEmail(link.value(), link.ttlMs(), user.getEmail());
        } catch (Exception e) {
            log.warn("[{}] Failed to send activation email to [{}]", caller.getTenantId(), user.getId(), e);
            throw new ThingsboardException("The user was added, but the activation email couldn't be sent. Ask the tenant administrator to resend it.", ThingsboardErrorCode.GENERAL);
        }
    }

    private JsonNode getHomeDashboardInfo(SecurityUser caller) {
        if (StringUtils.isBlank(homeDashboardName)) {
            return null;
        }
        DashboardInfo dashboard = dashboardService.findFirstDashboardInfoByTenantIdAndName(caller.getTenantId(), homeDashboardName);
        if (dashboard == null) {
            return null;
        }
        ObjectNode info = JacksonUtil.newObjectNode();
        info.put("homeDashboardId", dashboard.getId().getId().toString());
        info.put("homeDashboardHideToolbar", false);
        return info;
    }

    @Override
    public CustomerMembershipInfo update(SecurityUser caller, CustomerMembership request) throws ThingsboardException {
        CustomerMembership existing = membershipService.findById(caller.getTenantId(), request.getId());
        if (existing == null) {
            throw new ThingsboardException("Membership not found!", ThingsboardErrorCode.ITEM_NOT_FOUND);
        }
        checkCanManage(caller, existing.getCustomerId());
        existing.setRoleId(request.getRoleId());
        existing.setDeviceScope(request.getDeviceScope());
        existing.setDeviceIds(request.getDeviceIds());
        if (request.getStatus() != null) {
            existing.setStatus(request.getStatus());
        }
        return toInfo(caller, membershipService.save(caller.getTenantId(), existing));
    }

    @Override
    public void remove(SecurityUser caller, UUID membershipId) throws ThingsboardException {
        CustomerMembership m = membershipService.findById(caller.getTenantId(), membershipId);
        if (m == null) {
            throw new ThingsboardException("Membership not found!", ThingsboardErrorCode.ITEM_NOT_FOUND);
        }
        checkCanManage(caller, m.getCustomerId());
        // The account stays: without any customer the user can't log in until invited again or registering a device.
        membershipService.delete(caller.getTenantId(), membershipId);
        log.info("[{}] User [{}] removed membership [{}] of user [{}] in customer [{}]", caller.getTenantId(), caller.getId(), membershipId, m.getUserId(), m.getCustomerId());
    }

    @Override
    public void makeOwner(SecurityUser caller, CustomerId customerId, UserId userId) throws ThingsboardException {
        checkTenantAdmin(caller);
        checkCanManage(caller, customerId);
        membershipService.makeOwner(caller.getTenantId(), customerId, userId);
        accessPolicy.evict(customerId, userId);
        log.info("[{}] User [{}] made user [{}] an owner of customer [{}]", caller.getTenantId(), caller.getId(), userId, customerId);
    }

    @Override
    public CustomerMembershipInfo makeInvited(SecurityUser caller, CustomerId customerId, UserId userId, CustomerMembership request) throws ThingsboardException {
        checkTenantAdmin(caller);
        checkCanManage(caller, customerId);
        CustomerMembership m = new CustomerMembership();
        m.setCustomerId(customerId);
        m.setUserId(userId);
        m.setRoleId(request.getRoleId());
        m.setDeviceScope(request.getDeviceScope());
        m.setDeviceIds(request.getDeviceIds());
        m.setStatus(MembershipStatus.ACTIVE);
        m.setInvitedBy(caller.getId());
        CustomerMembership saved = membershipService.makeInvited(caller.getTenantId(), m);
        accessPolicy.evict(customerId, userId);
        log.info("[{}] User [{}] changed owner [{}] of customer [{}] to an invited user", caller.getTenantId(), caller.getId(), userId, customerId);
        return toInfo(caller, saved);
    }

    private static void checkTenantAdmin(SecurityUser caller) throws ThingsboardException {
        if (caller.getAuthority() != Authority.TENANT_ADMIN) {
            throw new ThingsboardException(NO_PERMISSION, ThingsboardErrorCode.PERMISSION_DENIED);
        }
    }

    /** Tenant administrators, and owners of the customer while it is their active customer. */
    private void checkCanManage(SecurityUser caller, CustomerId customerId) throws ThingsboardException {
        if (customerId == null) {
            throw new ThingsboardException("Customer should be specified!", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        Customer customer = customerService.findCustomerById(caller.getTenantId(), customerId);
        if (customer == null || !caller.getTenantId().equals(customer.getTenantId())) {
            throw new ThingsboardException("Customer not found!", ThingsboardErrorCode.ITEM_NOT_FOUND);
        }
        if (caller.getAuthority() == Authority.TENANT_ADMIN) {
            return;
        }
        if (!customerId.equals(caller.getCustomerId()) || !activeCustomerService.isOwner(caller, customerId)) {
            throw new ThingsboardException(NO_PERMISSION, ThingsboardErrorCode.PERMISSION_DENIED);
        }
    }

    private CustomerMembershipInfo toInfo(SecurityUser caller, CustomerMembership m) {
        CustomerMembershipInfo info = new CustomerMembershipInfo(m);
        User user = userService.findUserById(caller.getTenantId(), m.getUserId());
        if (user != null) {
            info.setUserEmail(user.getEmail());
            info.setUserFirstName(user.getFirstName());
            info.setUserLastName(user.getLastName());
        }
        Customer customer = customerService.findCustomerById(caller.getTenantId(), m.getCustomerId());
        info.setCustomerTitle(customer != null ? customer.getTitle() : null);
        CustomRole role = m.getRoleId() != null ? roleService.findById(caller.getTenantId(), m.getRoleId()) : null;
        info.setRoleName(role != null ? role.getName() : null);
        info.setActiveInSession(m.getCustomerId().equals(caller.getCustomerId()) && m.getUserId().equals(caller.getId()));
        return info;
    }
}
