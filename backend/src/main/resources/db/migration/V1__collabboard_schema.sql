CREATE TABLE users (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name varchar(100) NOT NULL CHECK (length(name) >= 1),
    email varchar(255) NOT NULL CHECK (length(email) >= 1),
    password_hash text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_users_email_lower ON users (lower(email));

CREATE TABLE organizations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name varchar(100) NOT NULL CHECK (length(name) >= 1),
    created_by uuid NOT NULL REFERENCES users,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE organization_members (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid NOT NULL REFERENCES organizations ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    role varchar(10) NOT NULL CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER')),
    joined_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (organization_id, user_id)
);
CREATE UNIQUE INDEX uq_one_owner_per_org ON organization_members (organization_id) WHERE role = 'OWNER';

-- The unique index supplies the upper bound. Check the lower bound against
-- the final transaction state, including a parent inserted without any members.
CREATE FUNCTION check_owner(org_id uuid) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT FROM organizations WHERE id = org_id)
       AND NOT EXISTS (SELECT FROM organization_members WHERE organization_id = org_id AND role = 'OWNER') THEN
        RAISE EXCEPTION 'Organization requires an owner'
            USING ERRCODE = '23514', CONSTRAINT = 'organization_requires_owner';
    END IF;
END
$$;

CREATE FUNCTION check_organization_owner() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM check_owner(NEW.id);
    RETURN NULL;
END
$$;
CREATE CONSTRAINT TRIGGER organization_owner_at_commit
    AFTER INSERT OR UPDATE OF id ON organizations DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION check_organization_owner();

CREATE FUNCTION check_membership_owner() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'INSERT' THEN
        PERFORM check_owner(OLD.organization_id);
    END IF;
    IF TG_OP <> 'DELETE' THEN
        PERFORM check_owner(NEW.organization_id);
    END IF;
    RETURN NULL;
END
$$;
CREATE CONSTRAINT TRIGGER membership_owner_at_commit
    AFTER INSERT OR UPDATE OF organization_id, role OR DELETE ON organization_members
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_membership_owner();

-- TRUNCATE bypasses row triggers. PostgreSQL takes exclusive table locks here.
CREATE FUNCTION check_membership_truncate() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT FROM organizations) THEN
        RAISE EXCEPTION 'Cannot truncate memberships while organizations exist'
            USING ERRCODE = '23514', CONSTRAINT = 'organization_requires_owner';
    END IF;
    RETURN NULL;
END
$$;
CREATE TRIGGER membership_truncate AFTER TRUNCATE ON organization_members
    FOR EACH STATEMENT EXECUTE FUNCTION check_membership_truncate();

CREATE TABLE invitations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid NOT NULL REFERENCES organizations ON DELETE CASCADE,
    email varchar(255) NOT NULL CHECK (length(email) >= 1),
    role varchar(10) NOT NULL CHECK (role IN ('ADMIN','MEMBER')),
    token_hash char(64) NOT NULL UNIQUE CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    invited_by uuid NOT NULL REFERENCES users,
    expires_at timestamptz NOT NULL,
    accepted_at timestamptz,
    revoked_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_invitations_pending ON invitations (organization_id, lower(email))
    WHERE accepted_at IS NULL AND revoked_at IS NULL;

CREATE TABLE projects (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid NOT NULL REFERENCES organizations ON DELETE CASCADE,
    name varchar(100) NOT NULL CHECK (length(name) >= 1),
    description text,
    created_by uuid NOT NULL REFERENCES users,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (id, organization_id)
);
CREATE UNIQUE INDEX uq_projects_org_name ON projects (organization_id, lower(name));

CREATE TABLE tasks (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid NOT NULL,
    project_id uuid NOT NULL,
    title varchar(200) NOT NULL CHECK (length(title) >= 1),
    description varchar(10000),
    status varchar(16) NOT NULL CHECK (status IN ('TODO','IN_PROGRESS','IN_REVIEW','DONE')),
    priority varchar(10) NOT NULL CHECK (priority IN ('LOW','MEDIUM','HIGH','URGENT')),
    assigned_to uuid,
    created_by uuid NOT NULL REFERENCES users,
    due_date date,
    position double precision NOT NULL,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_tasks_project FOREIGN KEY (project_id, organization_id)
        REFERENCES projects (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT fk_tasks_assignee FOREIGN KEY (organization_id, assigned_to)
        REFERENCES organization_members (organization_id, user_id) ON DELETE SET NULL (assigned_to)
);

CREATE TABLE comments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id uuid NOT NULL REFERENCES tasks ON DELETE CASCADE,
    author_id uuid NOT NULL REFERENCES users,
    content varchar(5000) NOT NULL CHECK (length(content) >= 1),
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE task_history (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid NOT NULL,
    project_id uuid NOT NULL,
    task_id uuid NOT NULL, -- Snapshot survives task deletion.
    task_title varchar(200) NOT NULL,
    actor_id uuid NOT NULL REFERENCES users,
    action varchar(24) NOT NULL CHECK (action IN ('TASK_CREATED','TASK_UPDATED','STATUS_CHANGED',
        'PRIORITY_CHANGED','ASSIGNEE_CHANGED','DUE_DATE_CHANGED','TASK_MOVED','TASK_DELETED','COMMENT_ADDED')),
    old_value text,
    new_value text,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_history_project FOREIGN KEY (project_id, organization_id)
        REFERENCES projects (id, organization_id) ON DELETE CASCADE
);

CREATE TABLE refresh_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    family_id uuid NOT NULL,
    token_hash char(64) NOT NULL UNIQUE CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    issued_at timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz,
    replaced_by_id uuid REFERENCES refresh_tokens ON DELETE SET NULL,
    user_agent text
);

CREATE INDEX ix_members_user ON organization_members (user_id); -- Organization switcher
CREATE INDEX ix_projects_org ON projects (organization_id); -- Project list
CREATE INDEX ix_tasks_board ON tasks (project_id, status, position); -- Board column order
CREATE INDEX ix_tasks_project_assignee ON tasks (project_id, assigned_to); -- Assignee filter
CREATE INDEX ix_tasks_org_assignee ON tasks (organization_id, assigned_to); -- My tasks
CREATE INDEX ix_tasks_due ON tasks (project_id, due_date); -- Due date sort
CREATE INDEX ix_comments_thread ON comments (task_id, created_at); -- Task discussion
CREATE INDEX ix_history_activity ON task_history (project_id, created_at DESC); -- Project activity
CREATE INDEX ix_history_task ON task_history (task_id, created_at DESC); -- Task timeline
CREATE INDEX ix_refresh_user ON refresh_tokens (user_id); -- User sessions
CREATE INDEX ix_refresh_family ON refresh_tokens (family_id); -- Family revocation
CREATE INDEX ix_invites_org ON invitations (organization_id); -- Organization invitations
