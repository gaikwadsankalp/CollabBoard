package com.collabboard.dto.response;

import com.collabboard.entity.Priority;
import com.collabboard.entity.TaskStatus;
import java.util.*;

public record DashboardView(Statistics statistics, List<TaskView> myTasks, List<ActivityView> recentActivity) {
    public record Statistics(Map<TaskStatus, Long> byStatus, Map<Priority, Long> byPriority, long overdue) {}
    public record Snapshot(UUID organizationId, long revision, Statistics statistics) {}
}
