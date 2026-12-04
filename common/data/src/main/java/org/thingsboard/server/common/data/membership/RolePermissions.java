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

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Permissions granted by a {@link CustomRole}. Everything is deny-by-default:
 * only the listed RPC methods and attribute keys are allowed.
 */
@Schema
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class RolePermissions implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final String WILDCARD = "*";

    @Schema(description = "Members with this role can edit device properties (name, label, etc).")
    private boolean editDevice;

    @Schema(description = "Members with this role can push telemetry to devices from the UI/REST.")
    private boolean writeTelemetry;

    @Schema(description = "RPC methods the member may call. Use \"*\" to allow all methods.")
    private Set<String> rpcMethods = new LinkedHashSet<>();

    @Schema(description = "Attribute keys the member may write, per scope (SERVER_SCOPE, SHARED_SCOPE). Use \"*\" to allow all keys of a scope.")
    private Map<String, Set<String>> writableAttributes = new HashMap<>();

    @JsonIgnore
    public boolean isRpcAllowed(String method) {
        return rpcMethods != null && method != null && (rpcMethods.contains(WILDCARD) || rpcMethods.contains(method));
    }

    @JsonIgnore
    public boolean isAttributeWriteAllowed(String scope, String key) {
        if (writableAttributes == null || scope == null || key == null) {
            return false;
        }
        Set<String> keys = writableAttributes.get(scope);
        return keys != null && (keys.contains(WILDCARD) || keys.contains(key));
    }

}
