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
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.thingsboard.server.common.data.EntityType;
import org.thingsboard.server.common.data.HasTenantId;
import org.thingsboard.server.common.data.User;
import org.thingsboard.server.common.data.alarm.Alarm;
import org.thingsboard.server.common.data.exception.ThingsboardErrorCode;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.id.DeviceId;
import org.thingsboard.server.common.data.id.EntityId;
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

import java.time.Duration;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server-side enforcement of custom roles and per-device access for customer users.
 * Applied on top of the standard customer user permissions: it can only take permissions away.
 */
@Service
@Slf4j
public class MembershipAccessPolicy {

    private static final String RPC_DENIED = "Your role doesn't allow the RPC method '%s'!";
    private static final String ATTRIBUTE_DENIED = "Your role doesn't allow writing the %s attribute '%s'!";

    @Autowired
    @Lazy
    private CustomerMembershipService membershipService;
    @Autowired
    @Lazy
    private CustomRoleService roleService;
    @Autowired
    @Lazy
    private UserService userService;

    private final Cache<UUID, Optional<CustomerId>> homeCustomers = Caffeine.newBuilder()
            .maximumSize(100_000).expireAfterWrite(Duration.ofSeconds(60)).build();

    /** Membership state of a user in the customer active in the session. */
    public record State(boolean denied, CustomerMembership membership, CustomRole role) {

        static final State UNRESTRICTED = new State(false, null, null);
        static final State DENIED = new State(true, null, null);

        public boolean isRestricted() {
            return membership != null;
        }

        public RolePermissions permissions() {
            return role != null && role.getPermissions() != null ? role.getPermissions() : new RolePermissions();
        }

        public boolean isDeviceRestricted() {
            return denied || (membership != null && membership.getDeviceScope() == DeviceScope.SELECTED);
        }

        public boolean isDeviceVisible(UUID deviceId) {
            if (denied) {
                return false;
            }
            return !isDeviceRestricted() || (membership.getDeviceIds() != null && membership.getDeviceIds().contains(new DeviceId(deviceId)));
        }
    }

    public State getState(SecurityUser su) {
        if (!isMembershipCapable(su)) {
            return State.UNRESTRICTED;
        }
        // A customer user must always act for a customer: without one, customer-scoped queries would be tenant-wide.
        if (su.getCustomerId() == null || su.getCustomerId().isNullUid()) {
            return State.DENIED;
        }
        State state = loadState(su);
        if (state.denied()) {
            // the denial may come from a cached value that is out of date (access just granted, possibly on another node)
            evict(su.getCustomerId(), su.getId());
            state = loadState(su);
        }
        return state;
    }

    /** Drops cached access data of a user, to be called after their home customer or membership changed. */
    public void evict(CustomerId customerId, UserId userId) {
        homeCustomers.invalidate(userId.getId());
        membershipService.evictFromCache(customerId, userId);
    }

    private State loadState(SecurityUser su) {
        CustomerMembership m = membershipService.findByCustomerIdAndUserId(su.getCustomerId(), su.getId());
        if (m != null) {
            if (m.getStatus() != MembershipStatus.ACTIVE) {
                return State.DENIED;
            }
            CustomRole role = roleService.findById(su.getTenantId(), m.getRoleId());
            return role != null ? new State(false, m, role) : State.DENIED;
        }
        // No membership row: only the user's own customer is accessible, without restrictions (legacy behaviour).
        // A token for any other customer means the membership was removed after the token was issued.
        CustomerId home = homeCustomers.get(su.getId().getId(), id -> {
            User user = userService.findUserById(su.getTenantId(), su.getId());
            return Optional.ofNullable(user).map(User::getCustomerId);
        }).orElse(null);
        return su.getCustomerId().equals(home) ? State.UNRESTRICTED : State.DENIED;
    }

    /** Generic permission check (no entity). */
    public boolean hasPermission(SecurityUser su, Resource resource, Operation operation) {
        return !getState(su).denied();
    }

    /** Entity permission check, called after the standard customer user permission check succeeded. */
    public boolean hasPermission(SecurityUser su, Resource resource, Operation operation, EntityId entityId, HasTenantId entity) {
        State state = getState(su);
        if (state.denied()) {
            return false;
        }
        if (!state.isRestricted()) {
            return true;
        }
        RolePermissions p = state.permissions();
        switch (resource) {
            case DEVICE:
                if (state.isDeviceRestricted() && (entityId == null || !state.isDeviceVisible(entityId.getId()))) {
                    return false;
                }
                return isOperationAllowed(operation, p);
            case ASSET:
            case ENTITY_VIEW:
            case EDGE:
                return isOperationAllowed(operation, p);
            case ALARM:
                if (state.isDeviceRestricted() && entity instanceof Alarm alarm && alarm.getOriginator() != null
                        && alarm.getOriginator().getEntityType() == EntityType.DEVICE) {
                    return state.isDeviceVisible(alarm.getOriginator().getId());
                }
                return true;
            default:
                return true;
        }
    }

    public void checkRpc(SecurityUser su, String method) throws ThingsboardException {
        State state = getState(su);
        if (state.denied()) {
            throw denied("You don't have permission to perform this operation!");
        }
        if (state.isRestricted() && !state.permissions().isRpcAllowed(method)) {
            throw denied(String.format(RPC_DENIED, method));
        }
    }

    public void checkAttributeWrite(SecurityUser su, String scope, Collection<String> keys) throws ThingsboardException {
        State state = getState(su);
        if (state.denied()) {
            throw denied("You don't have permission to perform this operation!");
        }
        if (!state.isRestricted()) {
            return;
        }
        RolePermissions p = state.permissions();
        for (String key : keys) {
            if (!p.isAttributeWriteAllowed(scope, key)) {
                throw denied(String.format(ATTRIBUTE_DENIED, scope, key));
            }
        }
    }

    /** Runs an entity/alarm query so that device-restricted users only see their selected devices. */
    public <T> T runScoped(SecurityUser su, Supplier<T> query) {
        return MembershipQueryScope.call(getRestrictedMembershipId(su), query);
    }

    public UUID getRestrictedMembershipId(SecurityUser su) {
        State state = getState(su);
        if (state.denied()) {
            return MembershipQueryScope.DENIED;
        }
        return state.isDeviceRestricted() ? state.membership().getId() : null;
    }

    private static boolean isOperationAllowed(Operation operation, RolePermissions p) {
        return switch (operation) {
            case ALL, WRITE, DELETE, READ_CREDENTIALS, WRITE_CREDENTIALS, CLAIM_DEVICES, WRITE_CALCULATED_FIELD,
                 ASSIGN_TO_CUSTOMER, UNASSIGN_FROM_CUSTOMER, ASSIGN_TO_TENANT -> p.isEditDevice();
            case WRITE_TELEMETRY -> p.isWriteTelemetry();
            case WRITE_ATTRIBUTES -> p.getWritableAttributes() != null
                    && p.getWritableAttributes().values().stream().anyMatch(keys -> keys != null && !keys.isEmpty());
            case RPC_CALL -> p.getRpcMethods() != null && !p.getRpcMethods().isEmpty();
            default -> true;
        };
    }

    private static boolean isMembershipCapable(SecurityUser su) {
        return su != null && su.getAuthority() == Authority.CUSTOMER_USER
                && su.getId() != null && !su.getId().isNullUid()
                && (su.getUserPrincipal() == null || su.getUserPrincipal().getType() == UserPrincipal.Type.USER_NAME);
    }

    private static ThingsboardException denied(String message) {
        return new ThingsboardException(message, ThingsboardErrorCode.PERMISSION_DENIED);
    }
}
