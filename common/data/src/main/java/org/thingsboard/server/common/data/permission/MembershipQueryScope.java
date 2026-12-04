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
package org.thingsboard.server.common.data.permission;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Carries the id of a device-restricted customer membership (device scope SELECTED) to the SQL entity query layer
 * for the duration of one call on the current thread. When set, customer-scoped entity queries only return the
 * devices listed on that membership.
 */
public final class MembershipQueryScope {

    /** Scope of a user without access to the active customer: queries return nothing. */
    public static final UUID DENIED = new UUID(0L, 0L);

    private static final ThreadLocal<UUID> RESTRICTED_MEMBERSHIP = new ThreadLocal<>();

    private MembershipQueryScope() {
    }

    public static UUID getRestrictedMembershipId() {
        return RESTRICTED_MEMBERSHIP.get();
    }

    public static boolean isDenied() {
        return DENIED.equals(RESTRICTED_MEMBERSHIP.get());
    }

    public static <T> T call(UUID restrictedMembershipId, Supplier<T> action) {
        if (restrictedMembershipId == null) {
            return action.get();
        }
        UUID previous = RESTRICTED_MEMBERSHIP.get();
        RESTRICTED_MEMBERSHIP.set(restrictedMembershipId);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                RESTRICTED_MEMBERSHIP.remove();
            } else {
                RESTRICTED_MEMBERSHIP.set(previous);
            }
        }
    }
}
