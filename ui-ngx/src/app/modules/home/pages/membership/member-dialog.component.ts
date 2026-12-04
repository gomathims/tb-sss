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

import { Component, Inject, OnDestroy, OnInit } from '@angular/core';
import { FormBuilder, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { Router } from '@angular/router';
import { Store } from '@ngrx/store';
import { Observable, Subject } from 'rxjs';
import { debounceTime, startWith, switchMap, takeUntil } from 'rxjs/operators';
import { AppState } from '@core/core.state';
import { DeviceService } from '@core/http/device.service';
import { MembershipService } from '@core/http/membership.service';
import { DialogComponent } from '@shared/components/dialog.component';
import { DeviceId } from '@shared/models/id/device-id';
import { PageLink } from '@shared/models/page/page-link';
import { Direction } from '@shared/models/page/sort-order';
import { CustomerMembershipInfo, CustomRole, DeviceScope } from '@shared/models/membership.models';

export interface MemberDialogData {
  customerId: string;
  member?: CustomerMembershipInfo;
  // an owner of the customer, to be changed to an invited user
  owner?: CustomerMembershipInfo;
}

interface DeviceOption {
  id: string;
  name: string;
}

@Component({
  selector: 'tb-member-dialog',
  templateUrl: './member-dialog.component.html'
})
export class MemberDialogComponent extends DialogComponent<MemberDialogComponent, CustomerMembershipInfo> implements OnInit, OnDestroy {

  deviceScopes = DeviceScope;
  roles: CustomRole[] = [];
  devices: DeviceOption[] = [];
  hasMoreDevices = false;
  selected = new Map<string, string>();

  memberForm = this.fb.group({
    email: [{value: (this.data.member ?? this.data.owner)?.userEmail ?? '', disabled: !!this.data.member || !!this.data.owner}, [Validators.required, Validators.email]],
    firstName: [''],
    lastName: [''],
    roleId: [this.data.member?.roleId ?? null as string, [Validators.required]],
    deviceScope: [this.data.member?.deviceScope ?? DeviceScope.SELECTED],
    sendActivationMail: [true]
  });
  deviceSearch = this.fb.control('');

  private dialogDestroy$ = new Subject<void>();

  constructor(protected store: Store<AppState>,
              protected router: Router,
              @Inject(MAT_DIALOG_DATA) public data: MemberDialogData,
              public dialogRef: MatDialogRef<MemberDialogComponent, CustomerMembershipInfo>,
              private membershipService: MembershipService,
              private deviceService: DeviceService,
              private fb: FormBuilder) {
    super(store, router, dialogRef);
  }

  ngOnInit(): void {
    this.membershipService.getRoles().subscribe(roles => this.roles = roles);
    const deviceIds = (this.data.member?.deviceIds ?? []).map(d => d.id);
    deviceIds.forEach(id => this.selected.set(id, id));
    if (deviceIds.length) {
      this.deviceService.getDevices(deviceIds, {ignoreErrors: true}).subscribe({
        next: devices => devices.filter(d => this.selected.has(d.id.id)).forEach(d => this.selected.set(d.id.id, d.name)),
        error: () => {}
      });
    }
    this.deviceSearch.valueChanges.pipe(
      debounceTime(250),
      startWith(''),
      switchMap(text => this.deviceService.getCustomerDeviceInfos(this.data.customerId,
        new PageLink(50, 0, text, {property: 'name', direction: Direction.ASC}))),
      takeUntil(this.dialogDestroy$)
    ).subscribe(page => {
      this.devices = page.data.map(d => ({id: d.id.id, name: d.name}));
      this.hasMoreDevices = page.hasNext;
    });
  }

  ngOnDestroy(): void {
    super.ngOnDestroy();
    this.dialogDestroy$.next();
    this.dialogDestroy$.complete();
  }

  toggleDevice(device: DeviceOption, checked: boolean): void {
    if (checked) {
      this.selected.set(device.id, device.name);
    } else {
      this.selected.delete(device.id);
    }
  }

  get invalid(): boolean {
    return this.memberForm.invalid ||
      (this.memberForm.value.deviceScope === DeviceScope.SELECTED && !this.selected.size);
  }

  save(): void {
    if (this.invalid) {
      return;
    }
    const value = this.memberForm.getRawValue();
    const deviceIds = value.deviceScope === DeviceScope.SELECTED ?
      Array.from(this.selected.keys()).map(id => new DeviceId(id)) : [];
    const member = this.data.member;
    let result: Observable<CustomerMembershipInfo>;
    if (member) {
      result = this.membershipService.updateMembership({
        id: member.id,
        customerId: member.customerId,
        userId: member.userId,
        status: member.status,
        roleId: value.roleId,
        deviceScope: value.deviceScope,
        deviceIds
      });
    } else if (this.data.owner) {
      result = this.membershipService.makeInvited(this.data.customerId, this.data.owner.userId.id,
        {roleId: value.roleId, deviceScope: value.deviceScope, deviceIds});
    } else {
      result = this.membershipService.invite(this.data.customerId, {
        email: value.email.trim(),
        firstName: value.firstName,
        lastName: value.lastName,
        roleId: value.roleId,
        deviceScope: value.deviceScope,
        deviceIds
      }, value.sendActivationMail);
    }
    result.subscribe(saved => this.dialogRef.close(saved));
  }
}
