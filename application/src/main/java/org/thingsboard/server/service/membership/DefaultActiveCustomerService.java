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

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.thingsboard.server.service.security.exception.NoCustomerAccessException;
import org.springframework.stereotype.Service;
import org.thingsboard.server.common.data.Customer;
import org.thingsboard.server.common.data.User;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.membership.CustomRole;
import org.thingsboard.server.common.data.membership.CustomerMembership;
import org.thingsboard.server.common.data.membership.CustomerMembershipInfo;
import org.thingsboard.server.common.data.membership.MembershipStatus;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.dao.customer.CustomerService;
import org.thingsboard.server.dao.membership.CustomRoleService;
import org.thingsboard.server.dao.membership.CustomerMembershipService;
import org.thingsboard.server.dao.user.UserService;
import org.thingsboard.server.service.security.model.SecurityUser;
import org.thingsboard.server.service.security.model.UserPrincipal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
@Slf4j
@RequiredArgsConstructor
public class DefaultActiveCustomerService implements ActiveCustomerService {

    private final CustomerMembershipService membershipService;
    private final CustomRoleService roleService;
    private final CustomerService customerService;
    private final UserService userService;

    @Override
    public void applyActiveCustomer(SecurityUser su) {
        if (!isMembershipCapable(su)) {
            return;
        }
        // The SecurityUser may come from a token; the home customer is always read from the database.
        User dbUser = userService.findUserById(su.getTenantId(), su.getId());
        if (dbUser == null) {
            return;
        }
        CustomerId home = dbUser.getCustomerId();
        List<CustomerMembership> memberships = membershipService.findByUserId(su.getId());

        CustomerId active = null;
        CustomerId requested = su.getRequestedCustomerId();
        if (requested != null && isAccessible(home, memberships, requested)) {
            active = requested;
        }
        if (active == null) {
            if (isAccessible(home, memberships, home)) {
                active = home;
            }
        }
        if (active == null) {
            active = memberships.stream()
                    .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                    .max(Comparator.comparingLong(CustomerMembership::getLastActiveTime))
                    .map(CustomerMembership::getCustomerId)
                    .orElse(null);
        }
        if (active == null) {
            throw new NoCustomerAccessException();
        }
        su.setCustomerId(active);
        su.setRequestedCustomerId(null);

        CustomerMembership activeMembership = find(memberships, active);
        if (activeMembership != null) {
            membershipService.updateLastActiveTime(activeMembership.getId(), System.currentTimeMillis());
        }
    }

    @Override
    public boolean canAccessCustomer(SecurityUser su, CustomerId customerId) {
        if (!isMembershipCapable(su) || customerId == null) {
            return false;
        }
        User dbUser = userService.findUserById(su.getTenantId(), su.getId());
        return dbUser != null && isAccessible(dbUser.getCustomerId(), membershipService.findByUserId(su.getId()), customerId);
    }

    @Override
    public List<CustomerMembershipInfo> getAccessibleCustomers(SecurityUser su) {
        List<CustomerMembershipInfo> result = new ArrayList<>();
        if (!isMembershipCapable(su)) {
            return result;
        }
        User dbUser = userService.findUserById(su.getTenantId(), su.getId());
        if (dbUser == null) {
            return result;
        }
        CustomerId home = dbUser.getCustomerId();
        List<CustomerMembership> memberships = membershipService.findByUserId(su.getId());
        if (isAccessible(home, memberships, home) && find(memberships, home) == null) {
            // the user's own customer: no membership row
            CustomerMembership pseudo = new CustomerMembership();
            pseudo.setTenantId(su.getTenantId());
            pseudo.setCustomerId(home);
            pseudo.setUserId(su.getId());
            CustomerMembershipInfo info = toInfo(su, pseudo);
            info.setOwner(true);
            result.add(info);
        }
        memberships.stream()
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                .filter(m -> m.getTenantId().equals(su.getTenantId()))
                .map(m -> toInfo(su, m))
                .forEach(result::add);
        result.sort(Comparator.comparing((CustomerMembershipInfo i) -> !i.isOwner())
                .thenComparing(i -> i.getCustomerTitle() != null ? i.getCustomerTitle() : ""));
        return result;
    }

    @Override
    public boolean isOwner(SecurityUser su, CustomerId customerId) {
        if (!isMembershipCapable(su) || customerId == null || customerId.isNullUid()) {
            return false;
        }
        User dbUser = userService.findUserById(su.getTenantId(), su.getId());
        return dbUser != null && customerId.equals(dbUser.getCustomerId())
                && find(membershipService.findByUserId(su.getId()), customerId) == null;
    }

    @Override
    public CustomerMembership getActiveMembership(SecurityUser su) {
        if (!isMembershipCapable(su) || su.getCustomerId() == null) {
            return null;
        }
        return membershipService.findByCustomerIdAndUserId(su.getCustomerId(), su.getId());
    }

    @Override
    public CustomRole getActiveRole(SecurityUser su) {
        CustomerMembership m = getActiveMembership(su);
        return m != null ? roleService.findById(su.getTenantId(), m.getRoleId()) : null;
    }

    private CustomerMembershipInfo toInfo(SecurityUser su, CustomerMembership m) {
        CustomerMembershipInfo info = new CustomerMembershipInfo(m);
        Customer customer = customerService.findCustomerById(su.getTenantId(), m.getCustomerId());
        info.setCustomerTitle(customer != null ? customer.getTitle() : null);
        if (m.getRoleId() != null) {
            CustomRole role = roleService.findById(su.getTenantId(), m.getRoleId());
            info.setRoleName(role != null ? role.getName() : null);
        }
        info.setActiveInSession(m.getCustomerId().equals(su.getCustomerId()));
        return info;
    }

    private static boolean isMembershipCapable(SecurityUser su) {
        return su != null && su.getAuthority() == Authority.CUSTOMER_USER
                && su.getId() != null && !su.getId().isNullUid()
                && (su.getUserPrincipal() == null || su.getUserPrincipal().getType() == UserPrincipal.Type.USER_NAME);
    }

    private static boolean isAccessible(CustomerId home, List<CustomerMembership> memberships, CustomerId target) {
        if (target == null || target.isNullUid()) {
            return false;
        }
        CustomerMembership m = find(memberships, target);
        if (m != null) {
            return m.getStatus() == MembershipStatus.ACTIVE;
        }
        // no membership row: only the home customer is accessible
        return target.equals(home);
    }

    private static CustomerMembership find(List<CustomerMembership> memberships, CustomerId customerId) {
        if (customerId == null) {
            return null;
        }
        return memberships.stream().filter(m -> Objects.equals(m.getCustomerId(), customerId)).findFirst().orElse(null);
    }
}
