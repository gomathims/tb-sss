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

import { Injectable } from '@angular/core';
import { Store } from '@ngrx/store';
import { AppState } from '@core/core.state';
import { getCurrentAuthState } from '@core/auth/auth.selectors';
import { Authority } from '@shared/models/authority.enum';
import { EffectivePermissions, isValueAllowed } from '@shared/models/membership.models';

/**
 * Permissions of the current user in the active customer. They only drive the UI: the server enforces the same rules.
 * Widgets can use it as ctx.permissions.
 */
@Injectable({
  providedIn: 'root'
})
export class PermissionService {

  constructor(private store: Store<AppState>) {}

  get effectivePermissions(): EffectivePermissions | null {
    return getCurrentAuthState(this.store)?.effectivePermissions ?? null;
  }

  get restricted(): boolean {
    const authState = getCurrentAuthState(this.store);
    return authState?.authUser?.authority === Authority.CUSTOMER_USER && !!authState.effectivePermissions?.restricted;
  }

  get roleName(): string | null {
    return this.effectivePermissions?.roleName ?? null;
  }

  canRpc(method: string): boolean {
    return !this.restricted || isValueAllowed(this.effectivePermissions?.permissions?.rpcMethods, method);
  }

  canWriteAttribute(scope: string, key: string): boolean {
    return !this.restricted || isValueAllowed(this.effectivePermissions?.permissions?.writableAttributes?.[scope], key);
  }

  canWriteTelemetry(): boolean {
    return !this.restricted || !!this.effectivePermissions?.permissions?.writeTelemetry;
  }

  canEditDevice(): boolean {
    return !this.restricted || !!this.effectivePermissions?.permissions?.editDevice;
  }

  /** Only tenant admins and owners of the customer manage its members. */
  canManageUsers(): boolean {
    const authState = getCurrentAuthState(this.store);
    return authState?.authUser?.authority === Authority.TENANT_ADMIN ||
      !!authState?.effectivePermissions?.owner;
  }
}
