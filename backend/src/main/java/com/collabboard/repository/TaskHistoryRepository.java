package com.collabboard.repository;

import com.collabboard.entity.TaskHistory;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface TaskHistoryRepository extends Repository<TaskHistory, UUID> {
    TaskHistory save(TaskHistory entity);

    Optional<TaskHistory> findByIdAndOrganization_Id(UUID id, UUID organizationId);
}
