package com.collabboard.controller;

import com.collabboard.dto.request.*;
import com.collabboard.dto.response.*;
import com.collabboard.entity.*;
import com.collabboard.service.TaskService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.*;

@RestController
@RequestMapping("/api")
public class TaskController {
    private final TaskService tasks;
    public TaskController(TaskService tasks) { this.tasks = tasks; }

    @GetMapping("/projects/{id}/tasks")
    public PageView<TaskView> list(@AuthenticationPrincipal UUID actor, @PathVariable UUID id,
            @RequestParam(required=false) TaskStatus status, @RequestParam(required=false) Priority priority,
            @RequestParam(required=false) UUID assigneeId, @RequestParam(defaultValue="") String q,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size,
            @RequestParam(defaultValue="createdAt,desc") String sort) {
        return tasks.list(actor, id, status, priority, assigneeId, q, new PageOptions(page, size, sort));
    }

    @GetMapping("/projects/{id}/board")
    public Map<TaskStatus, PageView<TaskView>> board(@AuthenticationPrincipal UUID actor, @PathVariable UUID id) {
        return tasks.board(actor, id);
    }

    @PostMapping("/projects/{id}/tasks")
    public ResponseEntity<TaskView> create(@AuthenticationPrincipal UUID actor, @PathVariable UUID id, @RequestBody @Valid TaskCreate input) {
        var task = tasks.create(actor, id, input);
        return ResponseEntity.created(URI.create("/api/tasks/" + task.id())).body(task);
    }

    @GetMapping("/tasks/{id}")
    public TaskView get(@AuthenticationPrincipal UUID actor, @PathVariable UUID id) { return tasks.get(actor, id); }

    @PatchMapping("/tasks/{id}")
    public TaskView update(@AuthenticationPrincipal UUID actor, @PathVariable UUID id, @RequestBody JsonNode patch) {
        return versioned(actor, id, () -> tasks.update(actor, id, new PatchFields(patch)));
    }

    @PostMapping("/tasks/{id}/move")
    public TaskView move(@AuthenticationPrincipal UUID actor, @PathVariable UUID id, @RequestBody JsonNode input) {
        return versioned(actor, id, () -> tasks.move(actor, id, new PatchFields(input)));
    }

    private TaskView versioned(UUID actor, UUID id, java.util.function.Supplier<TaskView> write) {
        try { return write.get(); }
        catch (org.springframework.orm.ObjectOptimisticLockingFailureException conflict) {
            // The failed transaction has rolled back. Recheck membership and read committed data.
            throw new com.collabboard.exception.StaleTask(tasks.get(actor, id));
        }
    }

    @DeleteMapping("/tasks/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UUID actor, @PathVariable UUID id) {
        tasks.delete(actor, id);
        return ResponseEntity.noContent().build();
    }
}
