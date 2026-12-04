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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;
import org.thingsboard.server.common.data.membership.CustomRole;
import org.thingsboard.server.common.data.membership.CustomerMembership;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Short-lived local cache for membership and role lookups done on every permission check.
 * Entries are evicted locally on change and expire after a minute, which bounds staleness
 * on other cluster nodes.
 */
@Component
public class MembershipCache {

    private final Cache<String, Optional<CustomerMembership>> memberships = Caffeine.newBuilder()
            .maximumSize(100_000).expireAfterWrite(Duration.ofSeconds(60)).build();
    private final Cache<UUID, Optional<CustomRole>> roles = Caffeine.newBuilder()
            .maximumSize(10_000).expireAfterWrite(Duration.ofSeconds(60)).build();

    public Optional<CustomerMembership> getMembership(UUID customerId, UUID userId, Function<String, Optional<CustomerMembership>> loader) {
        return memberships.get(key(customerId, userId), loader);
    }

    public Optional<CustomRole> getRole(UUID roleId, Function<UUID, Optional<CustomRole>> loader) {
        return roles.get(roleId, loader);
    }

    public void evictMembership(UUID customerId, UUID userId) {
        memberships.invalidate(key(customerId, userId));
    }

    public void evictRole(UUID roleId) {
        roles.invalidate(roleId);
    }

    private static String key(UUID customerId, UUID userId) {
        return customerId + "_" + userId;
    }
}
