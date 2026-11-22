package com.collabboard.repository;

import com.collabboard.entity.TaskHistory;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface TaskHistoryRepository extends Repository<TaskHistory, UUID> {
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths="actor")
    java.util.List<TaskHistory> findByOrganization_IdAndTaskIdOrderByCreatedAtDescIdAsc(UUID org, UUID task);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths="actor")
    org.springframework.data.domain.Page<TaskHistory> findByOrganization_IdAndProject_Id(
            UUID org, UUID project, org.springframework.data.domain.Pageable page);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths="actor")
    java.util.List<TaskHistory> findTop10ByOrganization_IdOrderByCreatedAtDescIdAsc(UUID org);

    TaskHistory save(TaskHistory entity);

    Optional<TaskHistory> findByIdAndOrganization_Id(UUID id, UUID organizationId);
}
