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

import { Component, Inject } from '@angular/core';
import { FormBuilder, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { Router } from '@angular/router';
import { Store } from '@ngrx/store';
import { AppState } from '@core/core.state';
import { MembershipService } from '@core/http/membership.service';
import { DialogComponent } from '@shared/components/dialog.component';
import { CustomRole } from '@shared/models/membership.models';

@Component({
  selector: 'tb-role-dialog',
  templateUrl: './role-dialog.component.html'
})
export class RoleDialogComponent extends DialogComponent<RoleDialogComponent, CustomRole> {

  roleForm = this.fb.group({
    name: [this.role?.name ?? '', [Validators.required, Validators.maxLength(255)]],
    description: [this.role?.description ?? '', [Validators.maxLength(1024)]],
    editDevice: [!!this.role?.permissions?.editDevice],
    writeTelemetry: [!!this.role?.permissions?.writeTelemetry],
    rpcMethods: [this.role?.permissions?.rpcMethods ?? []],
    sharedKeys: [this.role?.permissions?.writableAttributes?.SHARED_SCOPE ?? []],
    serverKeys: [this.role?.permissions?.writableAttributes?.SERVER_SCOPE ?? []]
  });

  constructor(protected store: Store<AppState>,
              protected router: Router,
              @Inject(MAT_DIALOG_DATA) public role: CustomRole | null,
              public dialogRef: MatDialogRef<RoleDialogComponent, CustomRole>,
              private membershipService: MembershipService,
              private fb: FormBuilder) {
    super(store, router, dialogRef);
  }

  save(): void {
    if (this.roleForm.invalid) {
      return;
    }
    const value = this.roleForm.value;
    const role: CustomRole = {
      ...(this.role ?? {}),
      name: value.name.trim(),
      description: value.description,
      permissions: {
        editDevice: value.editDevice,
        writeTelemetry: value.writeTelemetry,
        rpcMethods: value.rpcMethods ?? [],
        writableAttributes: {
          ...(this.role?.permissions?.writableAttributes ?? {}),
          SHARED_SCOPE: value.sharedKeys ?? [],
          SERVER_SCOPE: value.serverKeys ?? []
        }
      }
    };
    this.membershipService.saveRole(role).subscribe(saved => this.dialogRef.close(saved));
  }
}
