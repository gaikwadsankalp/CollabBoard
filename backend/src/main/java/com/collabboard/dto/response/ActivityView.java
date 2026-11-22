package com.collabboard.dto.response;

import com.collabboard.entity.*;
import java.time.Instant;
import java.util.UUID;

public record ActivityView(UUID id, UUID projectId, UUID taskId, String taskTitle, UUID actorId,
                           String actorName, HistoryAction action, String oldValue, String newValue, Instant createdAt) {
    public static ActivityView from(TaskHistory h) {
        return new ActivityView(h.getId(), h.getProject().getId(), h.getTaskId(), h.getTaskTitle(),
                h.getActor().getId(), h.getActor().getName(), h.getAction(), h.getOldValue(), h.getNewValue(), h.getCreatedAt());
    }
}
