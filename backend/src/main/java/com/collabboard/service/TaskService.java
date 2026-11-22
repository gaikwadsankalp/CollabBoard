package com.collabboard.service;

import com.collabboard.websocket.TaskEvents;
import static com.collabboard.websocket.TaskEvents.Type.*;
import com.collabboard.dto.request.*;
import com.collabboard.dto.response.*;
import com.collabboard.entity.*;
import com.collabboard.exception.AuthProblem;
import com.collabboard.repository.*;
import com.collabboard.security.Permissions;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;
import static com.collabboard.dto.request.PageOptions.invalid;

@Service
@Transactional
public class TaskService {
    public static final int BOARD_LIMIT = 50;
    private final TaskRepository tasks;
    private final ProjectRepository projects;
    private final OrganizationMemberRepository members;
    private final OrgAccessService access;

    private final DashboardService dashboard;

    private final AuditService audit;

    private final TaskEvents events;

    public TaskService(TaskEvents events, AuditService audit, DashboardService dashboard, TaskRepository tasks, ProjectRepository projects, OrganizationMemberRepository members, OrgAccessService access) {
        this.events = events;
        this.audit = audit;
        this.dashboard = dashboard;
        this.tasks = tasks;
        this.projects = projects;
        this.members = members;
        this.access = access;
    }

    @Transactional(readOnly=true)
    public PageView<TaskView> list(UUID actor, UUID project, TaskStatus status, Priority priority, UUID assignee, String q, PageOptions options) {
        UUID org = access.resourceContext("projects", project, actor).organizationId();
        if (assignee != null) assignee(org, assignee);
        var page = options.validated(Set.of("title", "status", "priority", "dueDate", "createdAt", "updatedAt", "position"));
        return PageView.from(tasks.search(org, project, status == null, status, priority == null, priority,
                assignee == null, assignee, q, page).map(TaskView::from));
    }

    @Transactional(readOnly=true, isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<TaskStatus, PageView<TaskView>> board(UUID actor, UUID project) {
        UUID org = access.resourceContext("projects", project, actor).organizationId();
        var columns = new EnumMap<TaskStatus, PageView<TaskView>>(TaskStatus.class);
        var first = PageRequest.of(0, BOARD_LIMIT, Sort.by("position", "id"));
        for (TaskStatus status : TaskStatus.values())
            columns.put(status, PageView.from(tasks.findByOrganization_IdAndProject_IdAndStatus(org, project, status, first).map(TaskView::from)));
        return columns;
    }

    public TaskView create(UUID actor, UUID projectId, TaskCreate input) {
        UUID org = access.resourceContext("projects", projectId, actor).organizationId();
        var caller = access.lockMember(org, actor);
        access.requireRole(caller, Permissions.Action.CREATE_TASK, null, false);
        var project = projects.findByIdAndOrganization_Id(projectId, org).orElseThrow(OrgAccessService::missing);
        var task = new Task();
        task.setProject(project);
        task.setOrganization(caller.getOrganization());
        task.setCreatedBy(caller.getUser());
        task.setTitle(input.title());
        task.setDescription(input.description());
        task.setDueDate(input.dueDate());
        task.setPriority(input.priority() == null ? Priority.MEDIUM : input.priority());
        task.setAssignedTo(assignee(org, input.assigneeId()));
        append(task, input.status() == null ? TaskStatus.TODO : input.status());
        var result = save(task);
        audit.record(actor, task, HistoryAction.TASK_CREATED, null, task.getTitle());
        events.record(actor, TASK_CREATED, result);
        return result;
    }

    private TaskView save(Task task) {
        var result = TaskView.from(tasks.saveAndFlush(task));
        dashboard.changed(result.organizationId());
        return result;
    }

    private User assignee(UUID org, UUID id) {
        if (id == null) return null;
        return members.findByOrganization_IdAndUser_Id(org, id).orElseThrow(() -> invalid("Assignee must belong to the organization.")).getUser();
    }

    private void append(Task task, TaskStatus status) {
        double position = tasks.lastPosition(task.getOrganization().getId(),task.getProject().getId(),status) + 1;
        task.setStatus(status);
        task.setPosition(position);
    }

    @Transactional(readOnly=true)
    public TaskView get(UUID actor, UUID id) {
        UUID org = access.resourceContext("tasks", id, actor).organizationId();
        return TaskView.from(tasks.findByIdAndOrganization_Id(id, org).orElseThrow(OrgAccessService::missing));
    }

    private Task writable(UUID actor, UUID id, Permissions.Action action) {
        UUID org = access.resourceContext("tasks", id, actor).organizationId();
        var caller = action == Permissions.Action.DELETE_TASK ? access.lockMember(org, actor) : access.memberForTaskWrite(org, actor);
        var task = tasks.findByIdAndOrganization_Id(id, org).orElseThrow(OrgAccessService::missing);
        boolean created = actor.equals(task.getCreatedBy().getId());
        boolean assigned = task.getAssignedTo() != null && actor.equals(task.getAssignedTo().getId());
        if (!Permissions.allows(caller.getRole(), action, null, created, assigned)) throw AuthProblem.forbidden();
        return task;
    }

    public TaskView update(UUID actor, UUID id, PatchFields patch) {
        var task = writable(actor, id, Permissions.Action.EDIT_TASK);
        patch.validate(Set.of("title", "description", "status", "priority", "dueDate", "assigneeId", "version"));
        if (patch.body().size() < 2) throw invalid("Supply a task field to update.");
        checkVersion(task, patch);
        var before = TaskView.from(task);
        try {
            if (patch.has("status")) {
                var status = TaskStatus.valueOf(patch.text("status", false));
                if (status != task.getStatus()) append(task, status);
            }
        } catch (IllegalArgumentException ex) { throw invalid("Invalid task status."); }
        if (patch.has("title")) task.setTitle(patch.requiredText("title", 200));
        if (patch.has("description")) {
            String description = patch.text("description", true);
            if (description != null && description.length() > 10000) throw invalid("Description exceeds 10000 characters.");
            task.setDescription(description);
        }
        try {
            if (patch.has("priority")) task.setPriority(Priority.valueOf(patch.text("priority", false)));
            if (patch.has("dueDate")) {
                String date = patch.text("dueDate", true);
                task.setDueDate(date == null ? null : LocalDate.parse(date));
            }
            if (patch.has("assigneeId")) {
                String value = patch.text("assigneeId", true);
                task.setAssignedTo(assignee(task.getOrganization().getId(), value == null ? null : UUID.fromString(value)));
            }
        } catch (IllegalArgumentException | DateTimeParseException ex) {
            throw invalid("Invalid task field value.");
        }
        task.markEdited();
        var result = save(task);
        audit.updated(actor, task, before, result);
        events.record(actor, TASK_UPDATED, result);
        return result;
    }

    private void checkVersion(Task task, PatchFields input) {
        var version = input.body().path("version");
        if (!version.isIntegralNumber() || !version.canConvertToLong() || version.longValue() < 0)
            throw invalid("Supply a nonnegative integer version.");
        if (task.getVersion() != version.longValue())
            throw new org.springframework.orm.ObjectOptimisticLockingFailureException(Task.class, task.getId());
    }

    public TaskView move(UUID actor, UUID id, PatchFields input) {
        var task = writable(actor, id, Permissions.Action.EDIT_TASK);
        input.validate(Set.of("status", "position", "version"));
        var position = input.body().path("position");
        if (!position.isNumber() || !Double.isFinite(position.doubleValue()) || !input.has("status"))
            throw invalid("Supply a status and a finite position.");
        checkVersion(task, input);
        var before = TaskView.from(task);
        try { task.setStatus(TaskStatus.valueOf(input.text("status", false))); }
        catch (IllegalArgumentException ex) { throw invalid("Invalid task status."); }
        task.setPosition(position.doubleValue());
        task.markEdited();
        var result = save(task);
        audit.moved(actor, task, before);
        events.record(actor, TASK_MOVED, result);
        return result;
    }

    public void delete(UUID actor, UUID id) {
        var task = writable(actor, id, Permissions.Action.DELETE_TASK);
        audit.record(actor, task, HistoryAction.TASK_DELETED, task.getTitle(), null);
        events.record(actor, TASK_DELETED, TaskView.from(task));
        tasks.delete(task);
        dashboard.changed(task.getOrganization().getId());
    }
}
