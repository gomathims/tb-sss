--
-- Copyright © 2016-2025 The Thingsboard Authors
--
-- Licensed under the Apache License, Version 2.0 (the "License");
-- you may not use this file except in compliance with the License.
-- You may obtain a copy of the License at
--
--     http://www.apache.org/licenses/LICENSE-2.0
--
-- Unless required by applicable law or agreed to in writing, software
-- distributed under the License is distributed on an "AS IS" BASIS,
-- WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
-- See the License for the specific language governing permissions and
-- limitations under the License.
--


-- EVIQ: custom roles and multi-customer memberships
CREATE TABLE IF NOT EXISTS custom_role (
    id uuid NOT NULL CONSTRAINT custom_role_pkey PRIMARY KEY,
    created_time bigint NOT NULL,
    tenant_id uuid NOT NULL,
    name varchar(255) NOT NULL,
    description varchar(1024),
    permissions jsonb,
    CONSTRAINT custom_role_name_unq UNIQUE (tenant_id, name),
    CONSTRAINT fk_custom_role_tenant FOREIGN KEY (tenant_id) REFERENCES tenant(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS customer_membership (
    id uuid NOT NULL CONSTRAINT customer_membership_pkey PRIMARY KEY,
    created_time bigint NOT NULL,
    tenant_id uuid NOT NULL,
    customer_id uuid NOT NULL,
    user_id uuid NOT NULL,
    role_id uuid NOT NULL,
    device_scope varchar(16) NOT NULL DEFAULT 'ALL',
    status varchar(16) NOT NULL DEFAULT 'ACTIVE',
    invited_by uuid,
    last_active_time bigint NOT NULL DEFAULT 0,
    CONSTRAINT customer_membership_unq UNIQUE (customer_id, user_id),
    CONSTRAINT fk_customer_membership_customer FOREIGN KEY (customer_id) REFERENCES customer(id) ON DELETE CASCADE,
    CONSTRAINT fk_customer_membership_user FOREIGN KEY (user_id) REFERENCES tb_user(id) ON DELETE CASCADE,
    CONSTRAINT fk_customer_membership_role FOREIGN KEY (role_id) REFERENCES custom_role(id)
);

CREATE INDEX IF NOT EXISTS idx_customer_membership_user_id ON customer_membership(user_id);

CREATE TABLE IF NOT EXISTS customer_membership_device (
    membership_id uuid NOT NULL,
    device_id uuid NOT NULL,
    CONSTRAINT customer_membership_device_pkey PRIMARY KEY (membership_id, device_id),
    CONSTRAINT fk_cmd_membership FOREIGN KEY (membership_id) REFERENCES customer_membership(id) ON DELETE CASCADE,
    CONSTRAINT fk_cmd_device FOREIGN KEY (device_id) REFERENCES device(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_customer_membership_device_device_id ON customer_membership_device(device_id);
