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
package org.thingsboard.server.controller.custom;

import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.common.data.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.thingsboard.server.common.data.Customer;
import org.thingsboard.server.common.data.Device;
import org.thingsboard.server.controller.BaseController;
import org.thingsboard.server.queue.util.TbCoreComponent;
import org.thingsboard.server.service.custom.DeviceRegistrationService;
import org.thingsboard.server.service.custom.DeviceRequest;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestController
@TbCoreComponent
@RequestMapping("/api")
@Slf4j
public class DeviceRegistrationController extends BaseController {

    private static final UUID NULL_UUID = UUID.fromString("13814000-1dd2-11b2-8080-808080808080");

    @Autowired
    private DeviceRegistrationService deviceRegistrationService;

    @PostMapping("/device/registerDevice")
    public ResponseEntity<Map<String, Object>> registerDevice(
            @RequestHeader("Mac_id") String macId,
            @RequestBody DeviceRequest request) {

        Map<String, Object> response = new LinkedHashMap<>();
        String deviceId = null;

        try {
            UUID deviceUUID = deviceRegistrationService.findDeviceByMacAndType(macId, request.getDeviceType());
            Device device = (deviceUUID != null) ? deviceRegistrationService.findDeviceById(deviceUUID.toString()) : null;

            if (device == null || !request.getDeviceType().equals(device.getType())) {
                return buildResponse(400, "No matching device found for the given MAC ID and device type.");
            }

            String email = request.getEmail() != null ? request.getEmail().trim() : "";
            if (email.isEmpty()) {
                return buildResponse(400, "Email should be specified.");
            }
            String token = deviceRegistrationService.getDeviceAccessToken(deviceUUID.toString());
            User user = deviceRegistrationService.findUserByEmail(email);
            if (user != null && (user.getAuthority() != Authority.CUSTOMER_USER || !device.getTenantId().equals(user.getTenantId()))) {
                return buildResponse(409, "This email can't be used to register a device.");
            }
            boolean owner = user != null && user.getCustomerId() != null && !user.getCustomerId().isNullUid();

            boolean assigned = device.getCustomerId() != null && !device.getCustomerId().getId().equals(NULL_UUID);
            if (assigned) {
                Customer currentCustomer = deviceRegistrationService.findCustomerById(device.getCustomerId().getId().toString());
                boolean sameCustomer = (owner && user.getCustomerId().equals(device.getCustomerId()))
                        || (currentCustomer != null && currentCustomer.getEmail() != null && currentCustomer.getEmail().equalsIgnoreCase(email));
                return sameCustomer ? buildResponse(202, "Device is already assigned to this customer.", token)
                        : buildResponse(420, "Device is already assigned to another customer.");
            }

            if (owner) {
                deviceId = deviceUUID.toString();
                deviceRegistrationService.assignDeviceToCustomer(deviceId, user.getCustomerId().toString(), request.getDeviceName(), email, false);
                return buildResponse(201, "Device assigned to existing customer.", token);
            }

            Customer customer = deviceRegistrationService.findCustomerByEmail(email);
            if (customer != null && !device.getTenantId().equals(customer.getTenantId())) {
                return buildResponse(409, "This email can't be used to register a device.");
            }
            boolean newCustomer = customer == null;
            boolean customerHasOwner = !newCustomer && deviceRegistrationService.hasOwner(device.getTenantId(), customer.getId());
            if (user != null && customerHasOwner) {
                // only the tenant administrator can make a user an owner of a customer that others own
                return buildResponse(409, "This email can't be used to register a device. Please contact the administrator.");
            }
            if (newCustomer) {
                customer = deviceRegistrationService.createCustomer(email);
            }
            deviceId = deviceUUID.toString();
            if (user != null) {
                // invited user buying a device: becomes an owner of the customer, memberships elsewhere stay
                deviceRegistrationService.assignDeviceToCustomer(deviceId, customer.getId().toString(), request.getDeviceName(), email, false);
                deviceRegistrationService.makeOwner(device.getTenantId(), customer.getId(), user);
            } else {
                // also completes an earlier registration that failed before the user was created
                deviceRegistrationService.assignDeviceToCustomer(deviceId, customer.getId().toString(), request.getDeviceName(), email, !customerHasOwner);
            }
            return newCustomer ? buildResponse(200, "New customer created and device assigned.", token)
                    : buildResponse(201, "Device assigned to existing customer.", token);

        } catch (Exception e) {
            log.error("Error during device registration: {}", e.getMessage(), e);
            if (deviceId != null) {
                deviceRegistrationService.unassignCustomerFromDevice(deviceId);
            }
            return buildResponse(500, "Internal error: " + e.getMessage());
        }
    }

    private ResponseEntity<Map<String, Object>> buildResponse(int statusCode, String message) {
        return buildResponse(statusCode, message, null);
    }

    private ResponseEntity<Map<String, Object>> buildResponse(int statusCode, String message, String token) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", statusCode);
        body.put("message", message);
        if (token != null) {
            body.put("accessToken", token);
        }
        return ResponseEntity.status(statusCode).body(body);
    }

}
