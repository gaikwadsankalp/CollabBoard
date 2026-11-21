package com.collabboard.repository;

import com.collabboard.entity.Project;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository extends Repository<Project, UUID> {
    Project save(Project entity);

    Optional<Project> findByIdAndOrganization_Id(UUID id, UUID organizationId);
}
