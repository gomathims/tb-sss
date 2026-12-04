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

import { Component, OnInit } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { MatDialog } from '@angular/material/dialog';
import { Store } from '@ngrx/store';
import { TranslateService } from '@ngx-translate/core';
import { filter, switchMap } from 'rxjs/operators';
import { AppState } from '@core/core.state';
import { getCurrentAuthUser } from '@core/auth/auth.selectors';
import { MembershipService } from '@core/http/membership.service';
import { DialogService } from '@core/services/dialog.service';
import { Authority } from '@shared/models/authority.enum';
import { CustomerMembershipInfo, DeviceScope, MembershipStatus } from '@shared/models/membership.models';
import { MemberDialogComponent, MemberDialogData } from '@home/pages/membership/member-dialog.component';

@Component({
  selector: 'tb-members-page',
  templateUrl: './members-page.component.html'
})
export class MembersPageComponent implements OnInit {

  displayedColumns = ['email', 'name', 'role', 'devices', 'status', 'actions'];
  members: CustomerMembershipInfo[] = [];

  deviceScopes = DeviceScope;
  statuses = MembershipStatus;

  private authUser = getCurrentAuthUser(this.store);
  // Tenant admins open the page for a customer; customer users manage their active customer.
  private customerId = this.route.snapshot.paramMap.get('customerId') ?? this.authUser.customerId;

  constructor(private store: Store<AppState>,
              private route: ActivatedRoute,
              private membershipService: MembershipService,
              private dialogService: DialogService,
              private translate: TranslateService,
              private dialog: MatDialog) {}

  ngOnInit(): void {
    this.reload();
    if (this.route.snapshot.queryParamMap.has('invite')) {
      this.editMember();
    }
  }

  reload(): void {
    this.membershipService.getMemberships(this.customerId).subscribe(members => this.members = members);
  }

  get tenantAdmin(): boolean {
    return this.authUser.authority === Authority.TENANT_ADMIN;
  }

  makeOwner(member: CustomerMembershipInfo): void {
    this.dialogService.confirm(
      this.translate.instant('membership.make-owner-title', {email: member.userEmail}),
      this.translate.instant('membership.make-owner-text')
    ).pipe(
      filter(res => !!res),
      switchMap(() => this.membershipService.makeOwner(this.customerId, member.userId.id))
    ).subscribe(() => this.reload());
  }

  makeInvited(owner: CustomerMembershipInfo): void {
    this.openMemberDialog({customerId: this.customerId, owner});
  }

  editMember(member?: CustomerMembershipInfo): void {
    this.openMemberDialog({customerId: this.customerId, member});
  }

  private openMemberDialog(data: MemberDialogData): void {
    this.dialog.open<MemberDialogComponent, MemberDialogData, CustomerMembershipInfo>(MemberDialogComponent, {
      disableClose: true,
      panelClass: ['tb-dialog', 'tb-fullscreen-dialog'],
      data
    }).afterClosed().pipe(filter(saved => !!saved)).subscribe(() => this.reload());
  }

  toggleStatus(member: CustomerMembershipInfo): void {
    const status = member.status === MembershipStatus.ACTIVE ? MembershipStatus.SUSPENDED : MembershipStatus.ACTIVE;
    this.membershipService.updateMembership({
      id: member.id,
      customerId: member.customerId,
      userId: member.userId,
      roleId: member.roleId,
      deviceScope: member.deviceScope,
      deviceIds: member.deviceIds,
      status
    }).subscribe(() => this.reload());
  }

  removeMember(member: CustomerMembershipInfo): void {
    this.dialogService.confirm(
      this.translate.instant('membership.remove-member-title', {email: member.userEmail}),
      this.translate.instant('membership.remove-member-text')
    ).pipe(
      filter(res => !!res),
      switchMap(() => this.membershipService.deleteMembership(member.id))
    ).subscribe(() => this.reload());
  }
}
