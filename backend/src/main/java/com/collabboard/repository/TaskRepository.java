package com.collabboard.repository;

import com.collabboard.entity.Task;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface TaskRepository extends Repository<Task, UUID> {
    Task save(Task entity);

    Optional<Task> findByIdAndOrganization_Id(UUID id, UUID organizationId);
}
