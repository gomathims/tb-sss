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
package org.thingsboard.server.common.data.membership;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.id.DeviceId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.id.UserId;

import java.io.Serializable;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Grants a customer user access to a customer that isn't the user's home customer,
 * with a {@link CustomRole} and an optional per-device restriction.
 */
@Schema
@Data
public class CustomerMembership implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(accessMode = Schema.AccessMode.READ_ONLY)
    private UUID id;
    @Schema(accessMode = Schema.AccessMode.READ_ONLY)
    private long createdTime;
    @Schema(accessMode = Schema.AccessMode.READ_ONLY)
    private TenantId tenantId;
    private CustomerId customerId;
    private UserId userId;
    private UUID roleId;
    private DeviceScope deviceScope = DeviceScope.ALL;
    private Set<DeviceId> deviceIds = new LinkedHashSet<>();
    private MembershipStatus status = MembershipStatus.ACTIVE;
    @Schema(accessMode = Schema.AccessMode.READ_ONLY)
    private UserId invitedBy;
    @Schema(accessMode = Schema.AccessMode.READ_ONLY)
    private long lastActiveTime;

}
