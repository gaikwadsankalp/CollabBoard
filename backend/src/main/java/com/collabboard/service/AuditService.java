package com.collabboard.service;

import com.collabboard.dto.response.TaskView;
import com.collabboard.entity.*;
import com.collabboard.repository.TaskHistoryRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.util.*;
import static com.collabboard.entity.HistoryAction.*;

@Service
@Transactional(propagation=Propagation.MANDATORY)
public class AuditService {
    private final TaskHistoryRepository history;
    private final EntityManager entities;
    private final ObjectMapper json;
    private final JdbcTemplate db;

    public AuditService(TaskHistoryRepository history, EntityManager entities, ObjectMapper json, JdbcTemplate db) {
        this.history = history;
        this.entities = entities;
        this.json = json;
        this.db = db;
    }

    public void record(UUID actor, Task task, HistoryAction action, String oldValue, String newValue) {
        var h = new TaskHistory();
        h.setOrganization(task.getOrganization());
        h.setProject(task.getProject());
        h.setTaskId(task.getId());
        h.setTaskTitle(task.getTitle());
        h.setActor(entities.getReference(User.class, actor));
        h.setAction(action);
        h.setOldValue(oldValue);
        h.setNewValue(newValue);
        history.save(h);
    }

    public void updated(UUID actor, Task task, TaskView before, TaskView after) {
        boolean fieldsChanged = changed(actor, task, STATUS_CHANGED, before.status(), after.status());
        fieldsChanged |= changed(actor, task, PRIORITY_CHANGED, before.priority(), after.priority());
        fieldsChanged |= changed(actor, task, ASSIGNEE_CHANGED, before.assigneeId(), after.assigneeId());
        fieldsChanged |= changed(actor, task, DUE_DATE_CHANGED, before.dueDate(), after.dueDate());
        if (!fieldsChanged || !before.title().equals(after.title()) || !Objects.equals(before.description(), after.description()))
            record(actor, task, TASK_UPDATED, details(before), details(after));
    }

    private boolean changed(UUID actor, Task task, HistoryAction action, Object oldValue, Object newValue) {
        if (Objects.equals(oldValue, newValue)) return false;
        record(actor, task, action, Objects.toString(oldValue, null), Objects.toString(newValue, null));
        return true;
    }

    private String details(TaskView view) {
        return json.createObjectNode().put("title", view.title()).put("description", view.description()).toString();
    }

    public void moved(UUID actor, Task task, TaskView before) {
        String oldPosition = position(before.status(), before.position());
        record(actor, task, TASK_MOVED, oldPosition, position(task.getStatus(), task.getPosition()));
    }

    private String position(TaskStatus status, double position) {
        return json.createObjectNode().put("status", status.name()).put("position", position).toString();
    }

    public void memberRemoved(UUID org, UUID actor, UUID assignee) {
        // The caller holds the organization write lock. The FK clears precisely these assignments at deletion.
        db.update("""
                insert into task_history(organization_id,project_id,task_id,task_title,actor_id,action,old_value)
                select organization_id,project_id,id,title,?,'ASSIGNEE_CHANGED',cast(assigned_to as text)
                from tasks where organization_id=? and assigned_to=?
                """, actor, org, assignee);
    }
}
