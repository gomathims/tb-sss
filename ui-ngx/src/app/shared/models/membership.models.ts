///
/// Copyright © 2016-2025 The Thingsboard Authors
///
/// Licensed under the Apache License, Version 2.0 (the "License");
/// you may not use this file except in compliance with the License.
/// You may obtain a copy of the License at
///
///     http://www.apache.org/licenses/LICENSE-2.0
///
/// Unless required by applicable law or agreed to in writing, software
/// distributed under the License is distributed on an "AS IS" BASIS,
/// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
/// See the License for the specific language governing permissions and
/// limitations under the License.
///

import { CustomerId } from '@shared/models/id/customer-id';
import { DeviceId } from '@shared/models/id/device-id';
import { UserId } from '@shared/models/id/user-id';

export const PERMISSION_WILDCARD = '*';

export enum DeviceScope {
  ALL = 'ALL',
  SELECTED = 'SELECTED'
}

export enum MembershipStatus {
  ACTIVE = 'ACTIVE',
  SUSPENDED = 'SUSPENDED'
}

export interface RolePermissions {
  editDevice: boolean;
  writeTelemetry: boolean;
  rpcMethods: string[];
  writableAttributes: {[scope: string]: string[]};
}

export interface CustomRole {
  id?: string;
  createdTime?: number;
  name: string;
  description?: string;
  permissions: RolePermissions;
}

export interface CustomerMembership {
  id?: string;
  createdTime?: number;
  customerId: CustomerId;
  userId: UserId;
  roleId: string;
  deviceScope: DeviceScope;
  deviceIds: DeviceId[];
  status: MembershipStatus;
}

export interface CustomerMembershipInfo extends CustomerMembership {
  customerTitle: string;
  userEmail: string;
  userFirstName: string;
  userLastName: string;
  roleName: string;
  owner: boolean;
  activeInSession: boolean;
}

export interface MembershipInviteRequest {
  email: string;
  firstName?: string;
  lastName?: string;
  roleId: string;
  deviceScope: DeviceScope;
  deviceIds: DeviceId[];
}

export interface EffectivePermissions {
  customerId?: CustomerId;
  restricted: boolean;
  owner?: boolean;
  roleId?: string;
  roleName?: string;
  deviceScope?: DeviceScope;
  deviceIds?: DeviceId[];
  permissions?: RolePermissions;
}

export const isValueAllowed = (allowed: string[] | undefined | null, value: string): boolean =>
  !!value && !!allowed && (allowed.includes(PERMISSION_WILDCARD) || allowed.includes(value));
