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

import org.springframework.transaction.event.TransactionalEventListener;
import org.thingsboard.server.dao.eventsourcing.SaveEntityEvent;
import org.thingsboard.server.common.data.id.EntityId;
import java.util.Set;
import java.util.ArrayList;
import com.datastax.oss.driver.api.core.uuid.Uuids;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.thingsboard.server.common.data.Customer;
import org.thingsboard.server.common.data.Device;
import org.thingsboard.server.common.data.User;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.id.DeviceId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.id.UserId;
import org.thingsboard.server.common.data.membership.CustomerMembership;
import org.thingsboard.server.common.data.membership.DeviceScope;
import org.thingsboard.server.common.data.membership.MembershipStatus;
import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.common.data.page.PageLink;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.dao.customer.CustomerDao;
import org.thingsboard.server.dao.device.DeviceDao;
import org.thingsboard.server.dao.exception.DataValidationException;
import org.thingsboard.server.dao.model.sql.CustomerMembershipEntity;
import org.thingsboard.server.dao.sql.membership.CustomerMembershipRepository;
import org.thingsboard.server.dao.user.UserService;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@Slf4j
public class CustomerMembershipServiceImpl implements CustomerMembershipService {

    private static final CustomerId NO_CUSTOMER = new CustomerId(EntityId.NULL_UUID);

    @Autowired
    private CustomerMembershipRepository membershipRepository;
    @Autowired
    private CustomRoleService roleService;
    @Autowired
    private CustomerDao customerDao;
    @Autowired
    private DeviceDao deviceDao;
    @Autowired
    @Lazy
    private UserService userService;
    @Autowired
    private MembershipCache membershipCache;

    @Override
    public CustomerMembership findById(TenantId tenantId, UUID membershipId) {
        if (membershipId == null) {
            return null;
        }
        return membershipRepository.findById(membershipId)
                .filter(e -> e.getTenantId().equals(tenantId.getId()))
                .map(CustomerMembershipEntity::toData)
                .orElse(null);
    }

    @Override
    public CustomerMembership findByCustomerIdAndUserId(CustomerId customerId, UserId userId) {
        if (customerId == null || userId == null) {
            return null;
        }
        return membershipCache.getMembership(customerId.getId(), userId.getId(), k ->
                Optional.ofNullable(membershipRepository.findByCustomerIdAndUserId(customerId.getId(), userId.getId()))
                        .map(CustomerMembershipEntity::toData)).orElse(null);
    }

    @Override
    public List<CustomerMembership> findByUserId(UserId userId) {
        return membershipRepository.findByUserId(userId.getId()).stream().map(CustomerMembershipEntity::toData).toList();
    }

    @Override
    public List<CustomerMembership> findByCustomerId(CustomerId customerId) {
        return membershipRepository.findByCustomerIdOrderByCreatedTimeAsc(customerId.getId()).stream().map(CustomerMembershipEntity::toData).toList();
    }

    @Override
    @Transactional
    public CustomerMembership save(TenantId tenantId, CustomerMembership m) {
        if (m.getCustomerId() == null || m.getUserId() == null) {
            throw new DataValidationException("Customer and user should be specified!");
        }
        Customer customer = customerDao.findById(tenantId, m.getCustomerId().getId());
        if (customer == null || !customer.getTenantId().equals(tenantId)) {
            throw new DataValidationException("Customer not found!");
        }
        if (customer.isPublic()) {
            throw new DataValidationException("Memberships can't be created for the public customer!");
        }
        User user = userService.findUserById(tenantId, m.getUserId());
        if (user == null || !tenantId.equals(user.getTenantId())) {
            throw new DataValidationException("User not found!");
        }
        if (user.getAuthority() != Authority.CUSTOMER_USER) {
            throw new DataValidationException("Only customer users can be members of a customer!");
        }
        if (roleService.findById(tenantId, m.getRoleId()) == null) {
            throw new DataValidationException("Role not found!");
        }
        if (m.getDeviceScope() == null) {
            m.setDeviceScope(DeviceScope.ALL);
        }
        if (m.getStatus() == null) {
            m.setStatus(MembershipStatus.ACTIVE);
        }
        if (m.getDeviceScope() == DeviceScope.ALL || m.getDeviceIds() == null) {
            m.setDeviceIds(new LinkedHashSet<>());
        }
        if (m.getCustomerId().equals(user.getCustomerId())) {
            throw new DataValidationException("User '" + user.getEmail() + "' is an owner of customer '" + customer.getTitle() + "' and already has full access!");
        }
        CustomerMembershipEntity existing = m.getId() != null ? membershipRepository.findById(m.getId()).orElse(null) : null;
        Set<DeviceId> deviceIds = new LinkedHashSet<>();
        for (DeviceId deviceId : m.getDeviceIds()) {
            Device device = deviceDao.findById(tenantId, deviceId.getId());
            if (device != null && m.getCustomerId().equals(device.getCustomerId())) {
                deviceIds.add(deviceId);
            } else if (existing == null || !existing.getDeviceIds().contains(deviceId.getId())) {
                throw new DataValidationException("Device " + deviceId + " is not owned by customer '" + customer.getTitle() + "'!");
            }
            // else: the device has left the customer since it was selected, drop it
        }
        m.setDeviceIds(deviceIds);

        if (m.getId() != null && (existing == null || !existing.getTenantId().equals(tenantId.getId()))) {
            throw new DataValidationException("Membership not found!");
        }
        if (existing != null) {
            // identity fields are immutable
            if (!existing.getCustomerId().equals(m.getCustomerId().getId()) || !existing.getUserId().equals(m.getUserId().getId())) {
                throw new DataValidationException("Membership customer and user can't be changed!");
            }
            m.setCreatedTime(existing.getCreatedTime());
            m.setInvitedBy(existing.getInvitedBy() != null ? new UserId(existing.getInvitedBy()) : null);
            m.setLastActiveTime(existing.getLastActiveTime());
        } else {
            CustomerMembershipEntity duplicate = membershipRepository.findByCustomerIdAndUserId(m.getCustomerId().getId(), m.getUserId().getId());
            if (duplicate != null) {
                throw new DataValidationException("User '" + user.getEmail() + "' is already a member of customer '" + customer.getTitle() + "'!");
            }
            UUID id = Uuids.timeBased();
            m.setId(id);
            m.setCreatedTime(Uuids.unixTimestamp(id));
        }
        m.setTenantId(tenantId);
        CustomerMembership saved = membershipRepository.save(new CustomerMembershipEntity(m)).toData();
        membershipCache.evictMembership(saved.getCustomerId().getId(), saved.getUserId().getId());
        return saved;
    }

    @Override
    @Transactional
    public void delete(TenantId tenantId, UUID membershipId) {
        CustomerMembership m = findById(tenantId, membershipId);
        if (m == null) {
            throw new DataValidationException("Membership not found!");
        }
        membershipRepository.deleteById(membershipId);
        membershipCache.evictMembership(m.getCustomerId().getId(), m.getUserId().getId());
    }

    @Override
    public void evictFromCache(CustomerId customerId, UserId userId) {
        membershipCache.evictMembership(customerId.getId(), userId.getId());
    }

    @Override
    public void updateLastActiveTime(UUID membershipId, long ts) {
        membershipRepository.updateLastActiveTime(membershipId, ts);
    }

    @Override
    @Transactional
    public CustomerMembership inviteNewUser(TenantId tenantId, User newUser, CustomerMembership m) {
        // Created with the inviting customer so that all standard checks of a customer user apply, then detached from it.
        User saved = userService.saveUser(tenantId, newUser);
        userService.changeHomeCustomer(tenantId, saved.getId(), NO_CUSTOMER);
        m.setUserId(saved.getId());
        return save(tenantId, m);
    }

    @Override
    @Transactional
    public void makeOwner(TenantId tenantId, CustomerId customerId, UserId userId) {
        User user = getCustomerUser(tenantId, userId);
        Customer customer = customerDao.findById(tenantId, customerId.getId());
        if (customer == null || !tenantId.equals(customer.getTenantId()) || customer.isPublic()) {
            throw new DataValidationException("Customer not found!");
        }
        if (hasHomeCustomer(user)) {
            throw new DataValidationException("User '" + user.getEmail() + "' is already an owner of a customer!");
        }
        CustomerMembershipEntity membership = membershipRepository.findByCustomerIdAndUserId(customerId.getId(), userId.getId());
        if (membership != null) {
            membershipRepository.delete(membership);
        }
        userService.changeHomeCustomer(tenantId, userId, customerId);
        membershipCache.evictMembership(customerId.getId(), userId.getId());
    }

    @Override
    @Transactional
    public CustomerMembership makeInvited(TenantId tenantId, CustomerMembership m) {
        User user = getCustomerUser(tenantId, m.getUserId());
        if (!m.getCustomerId().equals(user.getCustomerId())) {
            throw new DataValidationException("User '" + user.getEmail() + "' is not an owner of this customer!");
        }
        if (isLastOwner(tenantId, user)) {
            throw new DataValidationException("The only owner of a customer can't be changed to an invited user!");
        }
        userService.changeHomeCustomer(tenantId, user.getId(), NO_CUSTOMER);
        return save(tenantId, m);
    }

    @Override
    public boolean isLastOwner(TenantId tenantId, User user) {
        return user.getAuthority() == Authority.CUSTOMER_USER && hasHomeCustomer(user)
                && userService.findCustomerUsers(tenantId, user.getCustomerId(), new PageLink(2)).getTotalElements() <= 1;
    }

    private User getCustomerUser(TenantId tenantId, UserId userId) {
        User user = userService.findUserById(tenantId, userId);
        if (user == null || !tenantId.equals(user.getTenantId()) || user.getAuthority() != Authority.CUSTOMER_USER) {
            throw new DataValidationException("User not found!");
        }
        return user;
    }

    private static boolean hasHomeCustomer(User user) {
        return user.getCustomerId() != null && !user.getCustomerId().isNullUid();
    }

    /** Access to single devices must not outlive the device's assignment to the customer. */
    @TransactionalEventListener(fallbackExecution = true)
    public void onDeviceSaved(SaveEntityEvent<?> event) {
        if (!(event.getEntity() instanceof Device device) || Boolean.TRUE.equals(event.getCreated())) {
            return;
        }
        try {
            UUID customerId = device.getCustomerId() != null ? device.getCustomerId().getId() : EntityId.NULL_UUID;
            List<CustomerMembershipEntity> stale = membershipRepository.findStaleByDevice(device.getUuidId(), customerId);
            if (!stale.isEmpty()) {
                membershipRepository.deleteStaleDevice(device.getUuidId(), customerId);
                stale.forEach(m -> membershipCache.evictMembership(m.getCustomerId(), m.getUserId()));
            }
        } catch (Exception e) {
            log.error("[{}] Failed to remove device [{}] from memberships", event.getTenantId(), device.getId(), e);
        }
    }

    @Override
    @Transactional
    public void detachUsersOfCustomer(TenantId tenantId, CustomerId customerId) {
        PageLink pageLink = new PageLink(1000);
        List<User> users = new ArrayList<>();
        PageData<User> page;
        do {
            page = userService.findCustomerUsers(tenantId, customerId, pageLink);
            users.addAll(page.getData());
            pageLink = pageLink.nextPageLink();
        } while (page.hasNext());
        for (User user : users) {
            if (membershipRepository.findByUserId(user.getUuidId()).stream().anyMatch(m -> !m.getCustomerId().equals(customerId.getId()))) {
                log.info("[{}] User [{}] loses the home customer [{}], which is being deleted", tenantId, user.getId(), customerId);
                userService.changeHomeCustomer(tenantId, user.getId(), NO_CUSTOMER);
            }
        }
    }
}
