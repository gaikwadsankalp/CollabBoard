package com.collabboard.repository;

import com.collabboard.entity.Task;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface TaskRepository extends Repository<Task, UUID> {
    Task save(Task entity);

    Optional<Task> findByIdAndOrganization_Id(UUID id, UUID organizationId);

    @org.springframework.data.jpa.repository.Query("""
            select new com.collabboard.security.OrgContext(m.organization.id, m.role)
            from OrganizationMember m, Task t
            where t.id=:id and t.organization.id=m.organization.id and m.user.id=:actor
            """)
    Optional<com.collabboard.security.OrgContext> contextForMember(UUID id, UUID actor);
}
