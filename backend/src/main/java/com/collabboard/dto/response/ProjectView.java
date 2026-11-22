package com.collabboard.dto.response;

import com.collabboard.entity.Project;
import java.time.Instant;
import java.util.UUID;

public record ProjectView(UUID id, UUID organizationId, String name, String description, UUID createdBy,
                          Instant createdAt, Instant updatedAt) {
    public static ProjectView from(Project p) {
        return new ProjectView(p.getId(), p.getOrganization().getId(), p.getName(), p.getDescription(),
                p.getCreatedBy().getId(), p.getCreatedAt(), p.getUpdatedAt());
    }
}
