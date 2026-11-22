-- A committed generation distinguishes current aggregates from late fills or missed Redis evictions.
CREATE TABLE dashboard_revisions (
    organization_id uuid PRIMARY KEY REFERENCES organizations(id) ON DELETE CASCADE,
    revision bigint NOT NULL
);
