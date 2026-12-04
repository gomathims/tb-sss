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
import { MatDialog } from '@angular/material/dialog';
import { TranslateService } from '@ngx-translate/core';
import { filter, switchMap } from 'rxjs/operators';
import { MembershipService } from '@core/http/membership.service';
import { UserService } from '@core/http/user.service';
import { User } from '@shared/models/user.model';
import { PageLink } from '@shared/models/page/page-link';
import { Direction } from '@shared/models/page/sort-order';
import { DialogService } from '@core/services/dialog.service';
import { CustomRole } from '@shared/models/membership.models';
import { RoleDialogComponent } from '@home/pages/membership/role-dialog.component';

@Component({
  selector: 'tb-roles-page',
  templateUrl: './roles-page.component.html'
})
export class RolesPageComponent implements OnInit {

  displayedColumns = ['name', 'description', 'actions'];
  roles: CustomRole[] = [];

  userColumns = ['email', 'userName', 'userActions'];
  users: User[] = [];
  hasMoreUsers = false;

  constructor(private membershipService: MembershipService,
              private userService: UserService,
              private dialogService: DialogService,
              private translate: TranslateService,
              private dialog: MatDialog) {}

  ngOnInit(): void {
    this.reload();
  }

  reload(): void {
    this.membershipService.getRoles().subscribe(roles => this.roles = roles);
    this.membershipService.getUsersWithoutCustomer(new PageLink(100, 0, null, {property: 'email', direction: Direction.ASC}))
      .subscribe(page => {
        this.users = page.data;
        this.hasMoreUsers = page.hasNext;
      });
  }

  editRole(role?: CustomRole): void {
    this.dialog.open<RoleDialogComponent, CustomRole, CustomRole>(RoleDialogComponent, {
      disableClose: true,
      panelClass: ['tb-dialog', 'tb-fullscreen-dialog'],
      data: role
    }).afterClosed().pipe(filter(saved => !!saved)).subscribe(() => this.reload());
  }

  deleteUser(user: User): void {
    this.dialogService.confirm(
      this.translate.instant('user.delete-user-title', {userEmail: user.email}),
      this.translate.instant('user.delete-user-text')
    ).pipe(
      filter(res => !!res),
      switchMap(() => this.userService.deleteUser(user.id.id))
    ).subscribe(() => this.reload());
  }

  deleteRole(role: CustomRole): void {
    this.dialogService.confirm(
      this.translate.instant('membership.delete-role-title', {name: role.name}),
      this.translate.instant('membership.delete-role-text')
    ).pipe(
      filter(res => !!res),
      switchMap(() => this.membershipService.deleteRole(role.id))
    ).subscribe(() => this.reload());
  }
}
