package com.collabboard.controller;

import com.collabboard.dto.request.*;
import com.collabboard.dto.response.*;
import com.collabboard.service.ProjectService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class ProjectController {
    private final ProjectService projects;
    public ProjectController(ProjectService projects) { this.projects = projects; }

    @GetMapping("/organizations/{org}/projects")
    public PageView<ProjectView> list(@AuthenticationPrincipal UUID actor, @PathVariable UUID org,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size,
            @RequestParam(defaultValue="createdAt,desc") String sort) {
        return projects.list(actor, org, new PageOptions(page, size, sort));
    }

    @PostMapping("/organizations/{org}/projects")
    public ResponseEntity<ProjectView> create(@AuthenticationPrincipal UUID actor, @PathVariable UUID org,
                                               @Valid @RequestBody ProjectCreate input) {
        var result = projects.create(actor, org, input);
        return ResponseEntity.created(URI.create("/api/projects/" + result.id())).body(result);
    }

    @GetMapping("/projects/{id}")
    public ProjectView get(@AuthenticationPrincipal UUID actor, @PathVariable UUID id) { return projects.get(actor, id); }

    @PatchMapping("/projects/{id}")
    public ProjectView update(@AuthenticationPrincipal UUID actor, @PathVariable UUID id, @RequestBody JsonNode patch) {
        return projects.update(actor, id, new PatchFields(patch));
    }

    @DeleteMapping("/projects/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UUID actor, @PathVariable UUID id) {
        projects.delete(actor, id);
        return ResponseEntity.noContent().build();
    }
}
