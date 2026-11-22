package com.collabboard.service;

import com.collabboard.websocket.TaskEvents;
import static com.collabboard.websocket.TaskEvents.Type.*;
import com.collabboard.dto.request.PageOptions;
import com.collabboard.dto.response.*;
import com.collabboard.entity.*;
import com.collabboard.repository.*;
import com.collabboard.security.Permissions.Action;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@Transactional(readOnly=true)
public class CollaborationService {
    private final OrgAccessService access;
    private final TaskRepository tasks;
    private final CommentRepository comments;
    private final TaskHistoryRepository history;
    private final AuditService audit;

    private final TaskEvents events;

    public CollaborationService(TaskEvents events, OrgAccessService access, TaskRepository tasks, CommentRepository comments,
                                TaskHistoryRepository history, AuditService audit) {
        this.events = events;
        this.access = access;
        this.tasks = tasks;
        this.comments = comments;
        this.history = history;
        this.audit = audit;
    }

    public List<CommentView> comments(UUID actor, UUID task) {
        var org = access.resourceContext("tasks", task, actor).organizationId();
        return comments.findByTask_Organization_IdAndTask_IdOrderByCreatedAtAscIdAsc(org, task)
                .stream().map(CommentView::from).toList();
    }

    @Transactional
    public CommentView add(UUID actor, UUID taskId, String content) {
        var org = access.resourceContext("tasks", taskId, actor).organizationId();
        var member = access.lockMember(org, actor);
        access.requireRole(member, Action.COMMENT, null, false);
        var task = tasks.findByIdAndOrganization_Id(taskId, org).orElseThrow(OrgAccessService::missing);
        var comment = new Comment();
        comment.setAuthor(member.getUser());
        comment.setTask(task);
        comment.setContent(content);
        comments.saveAndFlush(comment);
        audit.record(actor, task, HistoryAction.COMMENT_ADDED, null, comment.getId().toString());
        events.record(actor, COMMENT_ADDED, TaskView.from(task));
        return CommentView.from(comment);
    }

    @Transactional
    public void delete(UUID actor, UUID id) {
        var org = access.resourceContext("comments", id, actor).organizationId();
        var member = access.lockMember(org, actor);
        var comment = comments.findByIdAndTask_Organization_Id(id, org).orElseThrow(OrgAccessService::missing);
        access.requireRole(member, Action.DELETE_COMMENT, null, actor.equals(comment.getAuthor().getId()));
        comments.delete(comment);
    }

    public List<ActivityView> history(UUID actor, UUID task) {
        var org = access.resourceContext("tasks", task, actor).organizationId();
        return history.findByOrganization_IdAndTaskIdOrderByCreatedAtDescIdAsc(org, task).stream().map(ActivityView::from).toList();
    }

    public PageView<ActivityView> activity(UUID actor, UUID project, PageOptions options) {
        var org = access.resourceContext("projects", project, actor).organizationId();
        return PageView.from(history.findByOrganization_IdAndProject_Id(org, project, options.validated(Set.of("createdAt")))
                .map(ActivityView::from));
    }
}
