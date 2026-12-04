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
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { defaultHttpOptionsFromConfig, RequestConfig } from '@core/http/http-utils';
import { PageLink } from '@shared/models/page/page-link';
import { PageData } from '@shared/models/page/page-data';
import { User } from '@shared/models/user.model';
import {
  CustomerMembership,
  CustomerMembershipInfo,
  CustomRole,
  EffectivePermissions,
  MembershipInviteRequest
} from '@shared/models/membership.models';

@Injectable({
  providedIn: 'root'
})
export class MembershipService {

  constructor(private http: HttpClient) {}

  public getRoles(config?: RequestConfig): Observable<CustomRole[]> {
    return this.http.get<CustomRole[]>('/api/customRoles', defaultHttpOptionsFromConfig(config));
  }

  public saveRole(role: CustomRole, config?: RequestConfig): Observable<CustomRole> {
    return this.http.post<CustomRole>('/api/customRole', role, defaultHttpOptionsFromConfig(config));
  }

  public deleteRole(roleId: string, config?: RequestConfig): Observable<void> {
    return this.http.delete<void>(`/api/customRole/${roleId}`, defaultHttpOptionsFromConfig(config));
  }

  public getMemberships(customerId: string, config?: RequestConfig): Observable<CustomerMembershipInfo[]> {
    return this.http.get<CustomerMembershipInfo[]>(`/api/customer/${customerId}/memberships`, defaultHttpOptionsFromConfig(config));
  }

  public invite(customerId: string, request: MembershipInviteRequest, sendActivationMail = true,
                config?: RequestConfig): Observable<CustomerMembershipInfo> {
    return this.http.post<CustomerMembershipInfo>(
      `/api/customer/${customerId}/membership/invite?sendActivationMail=${sendActivationMail}`,
      request, defaultHttpOptionsFromConfig(config));
  }

  public updateMembership(membership: CustomerMembership, config?: RequestConfig): Observable<CustomerMembershipInfo> {
    return this.http.post<CustomerMembershipInfo>('/api/customer/membership', membership, defaultHttpOptionsFromConfig(config));
  }

  public deleteMembership(membershipId: string, config?: RequestConfig): Observable<void> {
    return this.http.delete<void>(`/api/customer/membership/${membershipId}`, defaultHttpOptionsFromConfig(config));
  }

  public makeOwner(customerId: string, userId: string, config?: RequestConfig): Observable<void> {
    return this.http.post<void>(`/api/customer/${customerId}/user/${userId}/owner`, null, defaultHttpOptionsFromConfig(config));
  }

  public makeInvited(customerId: string, userId: string, membership: Partial<CustomerMembership>,
                     config?: RequestConfig): Observable<CustomerMembershipInfo> {
    return this.http.post<CustomerMembershipInfo>(`/api/customer/${customerId}/user/${userId}/membership`, membership,
      defaultHttpOptionsFromConfig(config));
  }

  public getUsersWithoutCustomer(pageLink: PageLink, config?: RequestConfig): Observable<PageData<User>> {
    return this.http.get<PageData<User>>(`/api/users/withoutCustomer${pageLink.toQuery()}`, defaultHttpOptionsFromConfig(config));
  }

  public getAccessibleCustomers(config?: RequestConfig): Observable<CustomerMembershipInfo[]> {
    return this.http.get<CustomerMembershipInfo[]>('/api/user/accessibleCustomers', defaultHttpOptionsFromConfig(config));
  }

  public getEffectivePermissions(config?: RequestConfig): Observable<EffectivePermissions> {
    return this.http.get<EffectivePermissions>('/api/user/effectivePermissions', defaultHttpOptionsFromConfig(config));
  }
}
