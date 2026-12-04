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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.thingsboard.server.common.data.Customer;
import org.thingsboard.server.common.data.Device;
import org.thingsboard.server.common.data.User;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.id.DeviceId;
import org.thingsboard.server.common.data.id.EntityId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.id.UserId;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.service.custom.DeviceRegistrationService;
import org.thingsboard.server.service.custom.DeviceRequest;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeviceRegistrationControllerTest {

    private static final String EMAIL = "user@example.com";
    private static final CustomerId NONE = new CustomerId(EntityId.NULL_UUID);

    private final TenantId tenantId = TenantId.fromUUID(UUID.randomUUID());
    private final CustomerId home = new CustomerId(UUID.randomUUID());
    private final Device device = new Device(new DeviceId(UUID.randomUUID()));
    private final DeviceRegistrationService service = mock(DeviceRegistrationService.class);
    private final DeviceRegistrationController controller = new DeviceRegistrationController();

    @BeforeEach
    void setUp() {
        device.setTenantId(tenantId);
        device.setType("t");
        device.setCustomerId(NONE);
        ReflectionTestUtils.setField(controller, "deviceRegistrationService", service);
        when(service.findDeviceByMacAndType("mac", "t")).thenReturn(device.getUuidId());
        when(service.findDeviceById(anyString())).thenReturn(device);
        when(service.getDeviceAccessToken(anyString())).thenReturn("token");
    }

    @Test
    void newEmailCreatesCustomerAndUser() {
        Customer c = customer(home, EMAIL);
        when(service.createCustomer(EMAIL)).thenReturn(c);
        assertThat(register()).isEqualTo(200);
        verifyAssigned(home, true);
    }

    @Test
    void ownerGetsTheDeviceInTheHomeCustomerWhateverItsEmail() {
        user(home, Authority.CUSTOMER_USER);
        assertThat(register()).isEqualTo(201);
        verifyAssigned(home, false);
        verify(service, never()).createCustomer(any());
    }

    @Test
    void invitedUserBecomesOwnerOfANewCustomer() {
        User u = user(NONE, Authority.CUSTOMER_USER);
        Customer c = customer(home, EMAIL);
        when(service.createCustomer(EMAIL)).thenReturn(c);
        assertThat(register()).isEqualTo(200);
        verifyAssigned(home, false);
        verify(service).makeOwner(tenantId, home, u);
    }

    @Test
    void invitedUserCannotTakeOverACustomerThatHasAnOwner() {
        user(NONE, Authority.CUSTOMER_USER);
        Customer c = customer(home, EMAIL);
        when(service.findCustomerByEmail(EMAIL)).thenReturn(c);
        when(service.hasOwner(tenantId, home)).thenReturn(true);
        assertThat(register()).isEqualTo(409);
        verifyNothingChanged();
    }

    @Test
    void leftoverCustomerOfAFailedRegistrationGetsItsUser() {
        Customer c = customer(home, EMAIL);
        when(service.findCustomerByEmail(EMAIL)).thenReturn(c);
        assertThat(register()).isEqualTo(201);
        verifyAssigned(home, true);
    }

    @Test
    void adminEmailIsRejected() {
        user(NONE, Authority.TENANT_ADMIN);
        assertThat(register()).isEqualTo(409);
        verifyNothingChanged();
    }

    @Test
    void assignedDeviceIsOnlyReturnedToItsOwnCustomer() {
        device.setCustomerId(home);
        user(home, Authority.CUSTOMER_USER);
        assertThat(register()).isEqualTo(202);
        user(new CustomerId(UUID.randomUUID()), Authority.CUSTOMER_USER);
        Customer c = customer(home, "other@example.com");
        when(service.findCustomerById(anyString())).thenReturn(c);
        assertThat(register()).isEqualTo(420);
        verifyNothingChanged();
    }

    @Test
    void failureOnAnAssignedDeviceDoesNotUnassignIt() {
        device.setCustomerId(home);
        when(service.findUserByEmail(EMAIL)).thenThrow(new RuntimeException("db"));
        assertThat(register()).isEqualTo(500);
        verify(service, never()).unassignCustomerFromDevice(any());
    }

    private int register() {
        DeviceRequest request = new DeviceRequest();
        ReflectionTestUtils.setField(request, "email", EMAIL);
        ReflectionTestUtils.setField(request, "deviceType", "t");
        ReflectionTestUtils.setField(request, "deviceName", "n");
        ResponseEntity<Map<String, Object>> response = controller.registerDevice("mac", request);
        Object token = response.getBody().get("accessToken");
        assertThat(token != null).isEqualTo(response.getStatusCode().value() < 300);
        return response.getStatusCode().value();
    }

    private User user(CustomerId customerId, Authority authority) {
        User u = new User(new UserId(UUID.randomUUID()));
        u.setTenantId(tenantId);
        u.setCustomerId(customerId);
        u.setAuthority(authority);
        when(service.findUserByEmail(EMAIL)).thenReturn(u);
        return u;
    }

    private Customer customer(CustomerId id, String email) {
        Customer c = new Customer(id);
        c.setTenantId(tenantId);
        c.setEmail(email);
        return c;
    }

    private void verifyAssigned(CustomerId customerId, boolean createUser) {
        verify(service).assignDeviceToCustomer(eq(device.getId().toString()), eq(customerId.toString()), eq("n"), eq(EMAIL), eq(createUser));
    }

    private void verifyNothingChanged() {
        verify(service, never()).createCustomer(any());
        verify(service, never()).assignDeviceToCustomer(any(), any(), any(), any(), anyBoolean());
        verify(service, never()).makeOwner(any(), any(), any());
    }
}
