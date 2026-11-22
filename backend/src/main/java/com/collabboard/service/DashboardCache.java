package com.collabboard.service;

import com.collabboard.dto.response.DashboardView.*;
import com.collabboard.entity.*;
import org.springframework.cache.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import java.util.*;

@Component
public class DashboardCache {
    private final JdbcTemplate db;
    public DashboardCache(JdbcTemplate db) { this.db = db; }

    public record Changed(UUID organizationId) {}

    @TransactionalEventListener
    @CacheEvict(cacheNames="dashboard", key="#event.organizationId()")
    public void afterCommit(Changed event) { }

    @Cacheable(cacheNames="dashboard", key="#org")
    public Snapshot read(UUID org, long revision) { return aggregate(org, revision); }

    @CachePut(cacheNames="dashboard", key="#org")
    public Snapshot refresh(UUID org, long revision) { return aggregate(org, revision); }

    private Snapshot aggregate(UUID org, long revision) {
        var statuses = new EnumMap<TaskStatus, Long>(TaskStatus.class);
        var priorities = new EnumMap<Priority, Long>(Priority.class);
        for (var s : TaskStatus.values()) statuses.put(s, 0L);
        for (var p : Priority.values()) priorities.put(p, 0L);
        long overdue = 0;
        var groups = db.queryForList("""
                select status, priority, count(*) as total,
                       count(*) filter (where status <> 'DONE' and due_date < current_date) as overdue
                from tasks where organization_id=? group by status, priority
                """, org);
        for (var row : groups) {
            long total = ((Number) row.get("total")).longValue();
            statuses.merge(TaskStatus.valueOf((String) row.get("status")), total, Long::sum);
            priorities.merge(Priority.valueOf((String) row.get("priority")), total, Long::sum);
            overdue += ((Number) row.get("overdue")).longValue();
        }
        return new Snapshot(org, revision, new Statistics(statuses, priorities, overdue));
    }
}
