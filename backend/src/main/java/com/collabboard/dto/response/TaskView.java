package com.collabboard.dto.response;

import com.collabboard.entity.*;
import java.time.*;
import java.util.UUID;

public record TaskView(UUID id, UUID projectId, UUID organizationId, String title, String description,
                       TaskStatus status, Priority priority, UUID assigneeId, UUID createdBy,
                       LocalDate dueDate, double position, long version, Instant createdAt, Instant updatedAt) {
    public static TaskView from(Task t) {
        return new TaskView(t.getId(), t.getProject().getId(), t.getOrganization().getId(), t.getTitle(), t.getDescription(),
                t.getStatus(), t.getPriority(), t.getAssignedTo() == null ? null : t.getAssignedTo().getId(),
                t.getCreatedBy().getId(), t.getDueDate(), t.getPosition(), t.getVersion(), t.getCreatedAt(), t.getUpdatedAt());
    }
}
