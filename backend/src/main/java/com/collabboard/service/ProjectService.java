package com.collabboard.service;

import com.collabboard.dto.request.*;
import com.collabboard.dto.response.*;
import com.collabboard.entity.Project;
import com.collabboard.exception.AuthProblem;
import com.collabboard.repository.ProjectRepository;
import com.collabboard.security.Permissions.Action;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@Transactional
public class ProjectService {
    private final ProjectRepository projects;
    private final OrgAccessService access;

    private final DashboardService dashboard;

    public ProjectService(DashboardService dashboard, ProjectRepository projects, OrgAccessService access) {
        this.dashboard = dashboard;
        this.projects = projects;
        this.access = access;
    }

    @Transactional(readOnly=true)
    public PageView<ProjectView> list(UUID actor, UUID org, PageOptions options) {
        access.requireMember(org, actor);
        var page = options.validated(Set.of("name", "createdAt", "updatedAt"));
        return PageView.from(projects.findByOrganization_Id(org, page).map(ProjectView::from));
    }

    public ProjectView create(UUID actor, UUID org, ProjectCreate input) {
        var caller = access.lockMember(org, actor);
        access.requireRole(caller, Action.PROJECT_WRITE, null, false);
        var project = new Project();
        project.setOrganization(caller.getOrganization());
        project.setCreatedBy(caller.getUser());
        project.setName(input.name());
        project.setDescription(input.description());
        return persist(project);
    }

    @Transactional(readOnly=true)
    public ProjectView get(UUID actor, UUID id) { return ProjectView.from(load(actor, id, false)); }

    public ProjectView update(UUID actor, UUID id, PatchFields patch) {
        var project = load(actor, id, true);
        patch.validate(Set.of("name", "description"));
        if (patch.has("name")) project.setName(patch.requiredText("name", 100));
        if (patch.has("description")) project.setDescription(patch.text("description", true));
        return persist(project);
    }

    public void delete(UUID actor, UUID id) {
        var project = load(actor, id, true);
        projects.delete(project);
        dashboard.changed(project.getOrganization().getId());
    }

    private Project load(UUID actor, UUID id, boolean write) {
        UUID org = access.resourceContext("projects", id, actor).organizationId();
        if (write) access.requireRole(access.lockMember(org, actor), Action.PROJECT_WRITE, null, false);
        return projects.findByIdAndOrganization_Id(id, org).orElseThrow(OrgAccessService::missing);
    }

    private ProjectView persist(Project project) {
        try {
            var result = ProjectView.from(projects.saveAndFlush(project));
            dashboard.changed(result.organizationId());
            return result;
        }
        catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof org.hibernate.exception.ConstraintViolationException violation
                    && "uq_projects_org_name".equals(violation.getConstraintName()))
                throw new AuthProblem(HttpStatus.CONFLICT, "PROJECT_NAME_EXISTS", "This project name is already in use.");
            throw ex;
        }
    }
}
