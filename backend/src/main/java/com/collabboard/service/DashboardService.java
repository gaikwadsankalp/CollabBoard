package com.collabboard.service;

import com.collabboard.dto.response.*;
import com.collabboard.repository.TaskRepository;
import com.collabboard.repository.TaskHistoryRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.util.UUID;

@Service
public class DashboardService {
    private final OrgAccessService access;
    private final DashboardCache cache;
    private final TaskRepository tasks;
    private final JdbcTemplate db;
    private final ApplicationEventPublisher events;

    private final TaskHistoryRepository history;

    public DashboardService(TaskHistoryRepository history, OrgAccessService access, DashboardCache cache, TaskRepository tasks,
                            JdbcTemplate db, ApplicationEventPublisher events) {
        this.history = history;
        this.access = access;
        this.cache = cache;
        this.tasks = tasks;
        this.db = db;
        this.events = events;
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public DashboardView get(UUID org, UUID actor) {
        access.requireMember(org, actor);
        long revision = db.queryForObject("""
                select coalesce((select revision from dashboard_revisions where organization_id=?),0)
                """, Long.class, org);
        var snapshot = cache.read(org, revision);
        if (!org.equals(snapshot.organizationId()) || snapshot.revision() != revision)
            snapshot = cache.refresh(org, revision);
        var mine = tasks.findByOrganization_IdAndAssignedTo_IdOrderByDueDateAscIdAsc(org, actor)
                .stream().map(TaskView::from).toList();
        var recent = history.findTop10ByOrganization_IdOrderByCreatedAtDescIdAsc(org).stream().map(ActivityView::from).toList();
        return new DashboardView(snapshot.statistics(), mine, recent);
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public void changed(UUID org) {
        db.update("""
                insert into dashboard_revisions(organization_id, revision) values (?,1)
                on conflict (organization_id) do update set revision=dashboard_revisions.revision+1
                """, org);
        events.publishEvent(new DashboardCache.Changed(org));
    }
}
