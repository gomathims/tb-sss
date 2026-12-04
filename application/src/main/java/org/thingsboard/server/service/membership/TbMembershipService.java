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

import org.thingsboard.server.common.data.id.UserId;
import jakarta.servlet.http.HttpServletRequest;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.membership.CustomerMembership;
import org.thingsboard.server.common.data.membership.CustomerMembershipInfo;
import org.thingsboard.server.common.data.membership.MembershipInviteRequest;
import org.thingsboard.server.service.security.model.SecurityUser;

import java.util.List;
import java.util.UUID;

/**
 * Membership management with access control. Allowed callers: tenant administrators
 * (any customer of their tenant) and owners of a customer (only that customer).
 */
public interface TbMembershipService {

    List<CustomerMembershipInfo> getCustomerMemberships(SecurityUser caller, CustomerId customerId) throws ThingsboardException;

    CustomerMembershipInfo invite(SecurityUser caller, CustomerId customerId, MembershipInviteRequest request,
                                  boolean sendActivationMail, HttpServletRequest httpRequest) throws ThingsboardException;

    CustomerMembershipInfo update(SecurityUser caller, CustomerMembership membership) throws ThingsboardException;

    void remove(SecurityUser caller, UUID membershipId) throws ThingsboardException;

    /** Tenant administrators only. */
    void makeOwner(SecurityUser caller, CustomerId customerId, UserId userId) throws ThingsboardException;

    /** Tenant administrators only. */
    CustomerMembershipInfo makeInvited(SecurityUser caller, CustomerId customerId, UserId userId, CustomerMembership request) throws ThingsboardException;

}
