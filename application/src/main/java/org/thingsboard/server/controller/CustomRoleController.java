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
package org.thingsboard.server.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.membership.CustomRole;
import org.thingsboard.server.config.annotations.ApiOperation;
import org.thingsboard.server.dao.membership.CustomRoleService;
import org.thingsboard.server.queue.util.TbCoreComponent;

import java.util.List;

@RestController
@TbCoreComponent
@RequiredArgsConstructor
@RequestMapping("/api")
public class CustomRoleController extends BaseController {

    private final CustomRoleService customRoleService;

    @ApiOperation(value = "Get custom roles (getCustomRoles)",
            notes = "Roles defined by the tenant administrator. Customer users can read them to assign roles when inviting users.")
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN', 'CUSTOMER_USER')")
    @GetMapping("/customRoles")
    public List<CustomRole> getCustomRoles() throws ThingsboardException {
        return customRoleService.findByTenantId(getTenantId());
    }

    @ApiOperation(value = "Get custom role (getCustomRoleById)")
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN', 'CUSTOMER_USER')")
    @GetMapping("/customRole/{roleId}")
    public CustomRole getCustomRoleById(@PathVariable("roleId") String strRoleId) throws ThingsboardException {
        checkParameter("roleId", strRoleId);
        return checkNotNull(customRoleService.findById(getTenantId(), toUUID(strRoleId)), "Role not found!");
    }

    @ApiOperation(value = "Create or update custom role (saveCustomRole)",
            notes = "Only tenant administrators define roles. Omit 'id' to create a new role.")
    @PreAuthorize("hasAuthority('TENANT_ADMIN')")
    @PostMapping("/customRole")
    public CustomRole saveCustomRole(@RequestBody CustomRole role) throws ThingsboardException {
        return customRoleService.save(getTenantId(), role);
    }

    @ApiOperation(value = "Delete custom role (deleteCustomRole)",
            notes = "Fails if the role is still assigned to a membership.")
    @PreAuthorize("hasAuthority('TENANT_ADMIN')")
    @DeleteMapping("/customRole/{roleId}")
    public void deleteCustomRole(@PathVariable("roleId") String strRoleId) throws ThingsboardException {
        checkParameter("roleId", strRoleId);
        customRoleService.delete(getTenantId(), toUUID(strRoleId));
    }
}
