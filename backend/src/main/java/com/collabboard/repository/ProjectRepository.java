package com.collabboard.repository;

import com.collabboard.entity.Project;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository extends Repository<Project, UUID> {
    Project save(Project entity);

    Optional<Project> findByIdAndOrganization_Id(UUID id, UUID organizationId);

    @org.springframework.data.jpa.repository.Query("""
            select new com.collabboard.security.OrgContext(m.organization.id, m.role)
            from OrganizationMember m, Project p
            where p.id=:id and p.organization.id=m.organization.id and m.user.id=:actor
            """)
    Optional<com.collabboard.security.OrgContext> contextForMember(UUID id, UUID actor);
}
