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

import org.thingsboard.server.common.data.User;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.id.UserId;
import org.thingsboard.server.common.data.membership.CustomerMembership;

import java.util.List;
import java.util.UUID;

public interface CustomerMembershipService {

    CustomerMembership findById(TenantId tenantId, UUID membershipId);

    CustomerMembership findByCustomerIdAndUserId(CustomerId customerId, UserId userId);

    List<CustomerMembership> findByUserId(UserId userId);

    List<CustomerMembership> findByCustomerId(CustomerId customerId);

    /**
     * Validates and saves a membership: role, customer and user must belong to the tenant,
     * the user must be a customer user and every selected device must be owned by the customer.
     */
    CustomerMembership save(TenantId tenantId, CustomerMembership membership);

    void delete(TenantId tenantId, UUID membershipId);

    void evictFromCache(CustomerId customerId, UserId userId);

    void updateLastActiveTime(UUID membershipId, long ts);

    /** Creates a customer user without a home customer together with the membership, in one transaction. */
    CustomerMembership inviteNewUser(TenantId tenantId, User newUser, CustomerMembership membership);

    /** Makes a user without a home customer an owner of the customer; their membership in it, if any, is removed. */
    void makeOwner(TenantId tenantId, CustomerId customerId, UserId userId);

    /** Turns an owner of the customer into an invited user with the given membership. The last owner can't be changed. */
    CustomerMembership makeInvited(TenantId tenantId, CustomerMembership membership);

    /** True if the user is the only owner of their home customer. */
    boolean isLastOwner(TenantId tenantId, User user);

    /**
     * Called before a customer is deleted: owners who are members of other customers lose their home customer
     * but keep the account and those memberships.
     */
    void detachUsersOfCustomer(TenantId tenantId, CustomerId customerId);

}
