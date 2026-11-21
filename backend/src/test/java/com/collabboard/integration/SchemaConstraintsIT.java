package com.collabboard.integration;

import com.collabboard.entity.Organization;
import com.collabboard.entity.OrganizationMember;
import com.collabboard.entity.Role;
import com.collabboard.entity.TaskStatus;
import com.collabboard.entity.User;
import com.collabboard.repository.OrganizationMemberRepository;
import jakarta.persistence.EntityManager;
import org.springframework.transaction.PlatformTransactionManager;
import com.collabboard.repository.CommentRepository;
import com.collabboard.repository.OrganizationRepository;
import com.collabboard.repository.TaskRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

class SchemaConstraintsIT extends DatabaseIntegrationTest {
    @Autowired JdbcTemplate db;
    @Autowired DataSource dataSource;
    @Autowired Flyway flyway;
    @Autowired EntityManager entityManager;
    @Autowired PlatformTransactionManager jpaTransactions;
    @Autowired OrganizationMemberRepository members;
    @Autowired TaskRepository tasks;
    @Autowired CommentRepository comments;
    @Autowired OrganizationRepository organizations;

    @Test
    void repositoriesPersistAnOrganizationAndItsOwnerAtomically() {
        var jpa = new TransactionTemplate(jpaTransactions);
        UUID userId = user();
        UUID orgId = jpa.execute(status -> {
            var creator = entityManager.getReference(User.class, userId);
            var organization = new Organization();
            organization.setName("New team");
            organization.setCreatedBy(creator);
            organizations.save(organization);
            var membership = new OrganizationMember();
            membership.setOrganization(organization);
            membership.setUser(creator);
            membership.setRole(Role.OWNER);
            members.save(membership);
            return organization.getId();
        });
        assertThat(organizations.findForMember(orgId, userId).orElseThrow().getCreatedAt()).isNotNull();
        assertThat(members.findByOrganization_IdAndUser_Id(orgId, userId).orElseThrow().getRole()).isEqualTo(Role.OWNER);
    }

    private record Tenant(UUID org, UUID owner) {}

    private UUID insert(String sql, Object... args) {
        return db.queryForObject(sql + " returning id", UUID.class, args);
    }

    private UUID user(String email) {
        return insert("insert into users(name, email, password_hash) values ('Tester', ?, 'test-hash')", email);
    }

    private UUID user() {
        return user(UUID.randomUUID() + "@example.test");
    }

    private UUID organization(UUID creator) {
        return insert("insert into organizations(name, created_by) values ('Team', ?)", creator);
    }

    private void member(UUID org, UUID user, String role) {
        db.update("insert into organization_members(organization_id, user_id, role) values (?, ?, ?)", org, user, role);
    }

    // Use real commits. Rollback-only test transactions would hide deferred constraint failures.
    private TransactionTemplate transaction() {
        return new TransactionTemplate(new JdbcTransactionManager(dataSource));
    }

    private Tenant tenant() {
        UUID owner = user();
        return transaction().execute(status -> {
            UUID org = organization(owner);
            member(org, owner, "OWNER");
            return new Tenant(org, owner);
        });
    }

    private UUID project(Tenant tenant) {
        return insert("insert into projects(organization_id, name, created_by) values (?, 'Board', ?)",
                tenant.org(), tenant.owner());
    }

    private UUID task(Tenant tenant, UUID project, UUID assignee) {
        return insert("""
                insert into tasks(organization_id, project_id, title, status, priority, position, created_by, assigned_to)
                values (?, ?, 'Draft', 'TODO', 'LOW', 0, ?, ?)
                """, tenant.org(), project, tenant.owner(), assignee);
    }

    private void rejects(String state, Runnable write) {
        Throwable failure = catchThrowable(write::run);
        assertThat(failure).isNotNull();
        while (failure.getCause() != null) failure = failure.getCause();
        assertThat(failure).isInstanceOfSatisfying(PSQLException.class,
                error -> assertThat(error.getSQLState()).as(error.getMessage()).isEqualTo(state));
    }

    @Test
    void migrationValidatesAndReapplyingDoesNoWork() {
        assertThat(db.queryForObject("show server_version_num", Integer.class)).isBetween(160000, 169999);
        flyway.validate();
        assertThat(flyway.info().applied()).anyMatch(migration -> migration.getVersion().toString().equals("1"));
        assertThat(flyway.info().pending()).isEmpty();
        assertThat(flyway.migrate().migrationsExecuted).isZero();
    }

    @Test
    void onlySpecifiedColumnsAllowNulls() {
        assertThat(db.queryForList("""
                select table_name || '.' || column_name from information_schema.columns
                where table_schema = 'public' and table_name <> 'flyway_schema_history' and is_nullable = 'YES'
                """, String.class)).containsExactlyInAnyOrder(
                "projects.description", "tasks.description", "tasks.assigned_to", "tasks.due_date",
                "invitations.accepted_at", "invitations.revoked_at", "task_history.old_value",
                "task_history.new_value", "refresh_tokens.revoked_at", "refresh_tokens.replaced_by_id",
                "refresh_tokens.user_agent");
    }

    @Test
    void userEmailIgnoresCase() {
        String email = UUID.randomUUID() + "@example.test";
        user(email);
        rejects("23505", () -> user(email.toUpperCase(java.util.Locale.ROOT)));
    }

    @Test
    void projectNamesIgnoreCaseWithinOneOrganization() {
        Tenant first = tenant();
        project(first);
        rejects("23505", () -> db.update("insert into projects(organization_id, name, created_by) values (?, 'BOARD', ?)",
                first.org(), first.owner()));
        project(tenant());
    }

    @Test
    void organizationCreationRequiresAnOwnerAtCommit() {
        UUID creator = user();
        rejects("23514", () -> transaction().executeWithoutResult(status -> organization(creator)));
        rejects("23514", () -> transaction().executeWithoutResult(status -> member(organization(creator), creator, "ADMIN")));
        assertThat(db.queryForObject("select count(*) from organizations where created_by = ?", Long.class, creator)).isZero();
    }

    @Test
    void secondOwnerAndDuplicateMembershipAreRejected() {
        Tenant tenant = tenant();
        rejects("23505", () -> member(tenant.org(), user(), "OWNER"));
        rejects("23505", () -> member(tenant.org(), tenant.owner(), "ADMIN"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "delete from organization_members where organization_id = ?",
            "update organization_members set role = 'ADMIN' where organization_id = ?"
    })
    void soleOwnerCannotBeRemovedOrDemoted(String change) {
        Tenant tenant = tenant();
        rejects("23514", () -> transaction().executeWithoutResult(status -> db.update(change, tenant.org())));
        assertThat(organizations.findForMember(tenant.org(), tenant.owner())).isPresent();
    }

    @Test
    void movingTheOwnerChecksTheOldOrganization() {
        Tenant source = tenant();
        UUID creator = user();
        rejects("23514", () -> transaction().executeWithoutResult(status -> {
            UUID destination = organization(creator);
            db.update("update organization_members set organization_id = ? where organization_id = ?", destination, source.org());
        }));
    }

    @Test
    void ownershipTransferCanCommitAndOrganizationDeletionCanCascade() {
        Tenant tenant = tenant();
        UUID target = user();
        member(tenant.org(), target, "ADMIN");
        transaction().executeWithoutResult(status -> {
            db.update("update organization_members set role = 'ADMIN' where organization_id = ? and user_id = ?", tenant.org(), tenant.owner());
            db.update("update organization_members set role = 'OWNER' where organization_id = ? and user_id = ?", tenant.org(), target);
        });
        assertThat(db.queryForObject("select user_id from organization_members where organization_id = ? and role = 'OWNER'",
                UUID.class, tenant.org())).isEqualTo(target);
        assertThat(db.update("delete from organizations where id = ?", tenant.org())).isOne();
    }

    @Test
    void truncationCannotLeaveOrganizationsOwnerless() {
        tenant();
        rejects("23514", () -> db.execute("truncate organization_members cascade"));
    }

    @Test
    void taskProjectMustBelongToOrganization() {
        Tenant first = tenant();
        rejects("23503", () -> task(first, project(tenant()), null));
    }

    @Test
    void assigneeMustBeAMemberOfTaskOrganization() {
        Tenant first = tenant();
        UUID project = project(first);
        rejects("23503", () -> task(first, project, tenant().owner()));
    }

    @Test
    void deletingMembershipClearsOnlyAssigneeInThatOrganization() {
        Tenant first = tenant();
        Tenant second = tenant();
        UUID assignee = user();
        member(first.org(), assignee, "MEMBER");
        member(second.org(), assignee, "MEMBER");
        UUID project = project(first);
        UUID task = task(first, project, assignee);
        UUID otherTask = task(second, project(second), assignee);
        db.update("delete from organization_members where organization_id = ? and user_id = ?", first.org(), assignee);
        var stored = tasks.findByIdAndOrganization_Id(task, first.org()).orElseThrow();
        assertThat(stored.getAssignedTo()).isNull();
        assertThat(stored.getProject().getId()).isEqualTo(project);
        assertThat(stored.getOrganization().getId()).isEqualTo(first.org());
        assertThat(stored.getStatus()).isEqualTo(TaskStatus.TODO);
        assertThat(tasks.findByIdAndOrganization_Id(otherTask, second.org()).orElseThrow().getAssignedTo().getId()).isEqualTo(assignee);
    }

    @Test
    void taskDeletionPreservesHistoryAndDeletesComments() {
        Tenant tenant = tenant();
        UUID project = project(tenant);
        UUID task = task(tenant, project, null);
        UUID comment = insert("insert into comments(task_id, author_id, content) values (?, ?, 'Draft comment')", task, tenant.owner());
        assertThat(comments.findByIdAndTask_Organization_Id(comment, tenant.org())).isPresent();
        Tenant other = tenant();
        assertThat(comments.findByIdAndTask_Organization_Id(comment, other.org())).isEmpty();
        assertThat(tasks.findByIdAndOrganization_Id(task, other.org())).isEmpty();
        assertThat(organizations.findForMember(tenant.org(), other.owner())).isEmpty();
        String history = """
                insert into task_history(organization_id, project_id, task_id, task_title, actor_id, action)
                values (?, ?, ?, 'Draft', ?, 'TASK_DELETED')
                """;
        rejects("23503", () -> db.update(history, other.org(), project, task, tenant.owner()));
        db.update(history, tenant.org(), project, task, tenant.owner());
        db.update("delete from tasks where id = ?", task);
        assertThat(comments.findByIdAndTask_Organization_Id(comment, tenant.org())).isEmpty();
        assertThat(db.queryForObject("select task_title from task_history where project_id = ? and task_id = ?",
                String.class, project, task)).isEqualTo("Draft");
    }

    @Test
    void expiredInvitationOccupiesPendingSlotUntilRevoked() {
        Tenant tenant = tenant();
        String invitation = """
                insert into invitations(organization_id, email, role, token_hash, invited_by, expires_at)
                values (?, ?, 'MEMBER', ?, ?, now() + cast(? as interval))
                """;
        UUID expired = insert(invitation, tenant.org(), "invite@example.test", "a".repeat(64), tenant.owner(), "-1 day");
        rejects("23505", () -> db.update(invitation, tenant.org(), "Invite@example.test", "b".repeat(64), tenant.owner(), "1 day"));
        transaction().executeWithoutResult(status -> {
            db.update("update invitations set revoked_at = now() where id = ? and expires_at <= now()", expired);
            db.update(invitation, tenant.org(), "Invite@example.test", "b".repeat(64), tenant.owner(), "1 day");
        });
        assertThat(db.queryForObject("select revoked_at is not null from invitations where id = ?", Boolean.class, expired)).isTrue();
        assertThat(db.queryForObject("select count(*) from invitations where organization_id = ? and revoked_at is null",
                Long.class, tenant.org())).isOne();
    }

    @Test
    void invalidEnumsAndMissingUserReferencesFailAtTheDatabase() {
        Tenant tenant = tenant();
        UUID task = task(tenant, project(tenant), null);
        rejects("23514", () -> member(tenant.org(), user(), "EDITOR"));
        rejects("23514", () -> db.update("update tasks set status = 'OPEN' where id = ?", task));
        rejects("23514", () -> db.update("update tasks set priority = 'ASAP' where id = ?", task));
        rejects("23503", () -> db.update("update tasks set created_by = ? where id = ?", UUID.randomUUID(), task));
        rejects("23502", () -> db.update("update tasks set organization_id = null where id = ?", task));
    }

    @Test
    void refreshTokensRequireUniqueHashesAndValidReplacementReferences() {
        UUID user = user();
        String token = "insert into refresh_tokens(user_id, family_id, token_hash, expires_at) values (?, ?, ?, now() + interval '7 days')";
        UUID family = UUID.randomUUID();
        UUID original = insert(token, user, family, "c".repeat(64));
        rejects("23505", () -> db.update(token, user, family, "c".repeat(64)));
        rejects("23514", () -> db.update(token, user, family, "raw-value"));
        rejects("23503", () -> db.update("update refresh_tokens set replaced_by_id = ? where id = ?", UUID.randomUUID(), original));
    }
}
