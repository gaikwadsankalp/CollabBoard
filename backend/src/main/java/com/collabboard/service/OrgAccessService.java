package com.collabboard.service;

import com.collabboard.entity.*;
import com.collabboard.exception.AuthProblem;
import com.collabboard.repository.*;
import com.collabboard.security.OrgContext;
import com.collabboard.security.Permissions;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service
public class OrgAccessService {
    private final OrganizationMemberRepository members;
    private final OrganizationRepository orgs;

    private final ProjectRepository projects;
    private final TaskRepository tasks;
    private final CommentRepository comments;

    public OrgAccessService(OrganizationMemberRepository members, OrganizationRepository orgs,
                            ProjectRepository projects, TaskRepository tasks, CommentRepository comments) {
        this.members = members;
        this.orgs = orgs;
        this.projects = projects; this.tasks = tasks; this.comments = comments;
    }

    public static AuthProblem missing() {
        return new AuthProblem(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found.");
    }

    public OrganizationMember requireMember(UUID org, UUID actor) {
        return members.findByOrganization_IdAndUser_Id(org, actor).orElseThrow(OrgAccessService::missing);
    }

    @Transactional(readOnly = true)
    public OrgContext context(UUID org, UUID actor) {
        return new OrgContext(org, requireMember(org, actor).getRole());
    }

    @Transactional(readOnly = true)
    public OrgContext resourceContext(String kind, UUID id, UUID actor) {
        return switch (kind) {
            case "organizations" -> context(id, actor);
            case "projects" -> projects.contextForMember(id, actor).orElseThrow(OrgAccessService::missing);
            case "tasks" -> tasks.contextForMember(id, actor).orElseThrow(OrgAccessService::missing);
            case "comments" -> comments.contextForMember(id, actor).orElseThrow(OrgAccessService::missing);
            default -> throw missing();
        };
    }

    /** Mutations acquire the parent lock before loading either membership. */
    public OrganizationMember lockMember(UUID org, UUID actor) {
        orgs.lockForMember(org, actor).orElseThrow(OrgAccessService::missing);
        return requireMember(org, actor);
    }

    public OrganizationMember memberForTaskWrite(UUID org, UUID actor) {
        orgs.shareForTaskWrite(org).orElseThrow(OrgAccessService::missing);
        return requireMember(org, actor);
    }

    public void requireRole(OrganizationMember caller, Permissions.Action action, Role target, boolean self) {
        if (!Permissions.allows(caller.getRole(), action, target, self, false)) throw AuthProblem.forbidden();
    }
}
