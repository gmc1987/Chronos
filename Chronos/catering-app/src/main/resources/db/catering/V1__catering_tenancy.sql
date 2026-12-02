CREATE TABLE catering_tenant (
    id uuid PRIMARY KEY,
    code varchar(48) NOT NULL UNIQUE,
    name varchar(160) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE catering_tenant_member (
    tenant_id uuid NOT NULL REFERENCES catering_tenant(id),
    user_id varchar(255) NOT NULL,
    role varchar(24) NOT NULL CHECK (role IN ('GROUP_ADMIN', 'PROCUREMENT', 'WAREHOUSE', 'STORE', 'VIEWER')),
    enabled boolean NOT NULL DEFAULT true,
    PRIMARY KEY (tenant_id, user_id)
);

CREATE INDEX catering_tenant_member_active_user
    ON catering_tenant_member(user_id, tenant_id) WHERE enabled;

CREATE TABLE catering_operating_unit (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL REFERENCES catering_tenant(id),
    code varchar(48) NOT NULL,
    name varchar(160) NOT NULL,
    type varchar(24) NOT NULL CHECK (type IN ('STORE', 'WAREHOUSE', 'CENTRAL_KITCHEN')),
    UNIQUE (tenant_id, code),
    UNIQUE (tenant_id, id)
);
