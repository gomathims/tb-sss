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
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * Membership with display fields resolved, used by list endpoints and the customer switcher.
 */
@Schema
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class CustomerMembershipInfo extends CustomerMembership {

    private static final long serialVersionUID = 1L;

    private String customerTitle;
    private String userEmail;
    private String userFirstName;
    private String userLastName;
    private String roleName;
    @Schema(description = "True if this is the user's home customer: full access, no membership row (id is null).")
    private boolean owner;
    @Schema(description = "True if this is the customer currently active in the caller's session.")
    private boolean activeInSession;

    public CustomerMembershipInfo(CustomerMembership m) {
        setId(m.getId());
        setCreatedTime(m.getCreatedTime());
        setTenantId(m.getTenantId());
        setCustomerId(m.getCustomerId());
        setUserId(m.getUserId());
        setRoleId(m.getRoleId());
        setDeviceScope(m.getDeviceScope());
        setDeviceIds(m.getDeviceIds());
        setStatus(m.getStatus());
        setInvitedBy(m.getInvitedBy());
        setLastActiveTime(m.getLastActiveTime());
    }

}
