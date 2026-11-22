package com.collabboard.controller;

import com.collabboard.dto.request.*;
import com.collabboard.dto.response.*;
import com.collabboard.service.CollaborationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.*;

@RestController
@RequestMapping("/api")
public class CollaborationController {
    private final CollaborationService service;
    public CollaborationController(CollaborationService service) { this.service = service; }

    @GetMapping("/tasks/{id}/comments")
    public List<CommentView> comments(@AuthenticationPrincipal UUID actor, @PathVariable UUID id) {
        return service.comments(actor, id);
    }

    @PostMapping("/tasks/{id}/comments")
    public ResponseEntity<CommentView> add(@AuthenticationPrincipal UUID actor, @PathVariable UUID id,
                                           @RequestBody @Valid CommentCreate input) {
        var result = service.add(actor, id, input.content());
        return ResponseEntity.created(URI.create("/api/comments/" + result.id())).body(result);
    }

    @DeleteMapping("/comments/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UUID actor, @PathVariable UUID id) {
        service.delete(actor, id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/tasks/{id}/history")
    public List<ActivityView> history(@AuthenticationPrincipal UUID actor, @PathVariable UUID id) {
        return service.history(actor, id);
    }

    @GetMapping("/projects/{id}/activity")
    public PageView<ActivityView> activity(@AuthenticationPrincipal UUID actor, @PathVariable UUID id,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size,
            @RequestParam(defaultValue="createdAt,desc") String sort) {
        return service.activity(actor, id, new PageOptions(page, size, sort));
    }
}
