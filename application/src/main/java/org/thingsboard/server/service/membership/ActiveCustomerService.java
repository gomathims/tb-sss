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

import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.membership.CustomRole;
import org.thingsboard.server.common.data.membership.CustomerMembership;
import org.thingsboard.server.common.data.membership.CustomerMembershipInfo;
import org.thingsboard.server.service.security.model.SecurityUser;

import java.util.List;

/**
 * Chooses and validates the customer a customer user acts as.
 */
public interface ActiveCustomerService {

    /**
     * Sets {@code securityUser.customerId} to the customer that should be active:
     * <ol>
     *   <li>the requested customer (switch / refresh), if the user may access it;</li>
     *   <li>otherwise the user's own (home) customer;</li>
     *   <li>otherwise the customer the user used last.</li>
     * </ol>
     * Fails with NoCustomerAccessException if there is none. No-op for sys/tenant admins and public users.
     */
    void applyActiveCustomer(SecurityUser securityUser);

    /** True if the user may make the given customer active. */
    boolean canAccessCustomer(SecurityUser securityUser, CustomerId customerId);

    /** True if the customer is the user's home customer. */
    boolean isOwner(SecurityUser securityUser, CustomerId customerId);

    /** All customers the user may switch to, including the home customer. */
    List<CustomerMembershipInfo> getAccessibleCustomers(SecurityUser securityUser);

    /**
     * Membership of the user in the currently active customer, or null if the user has none
     * (a legacy user in their own customer, who keeps the unrestricted default permissions).
     */
    CustomerMembership getActiveMembership(SecurityUser securityUser);

    /** Role of the active membership, or null when there is no membership. */
    CustomRole getActiveRole(SecurityUser securityUser);

}
