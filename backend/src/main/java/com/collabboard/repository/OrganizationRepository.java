package com.collabboard.repository;

import com.collabboard.entity.Organization;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface OrganizationRepository extends Repository<Organization, UUID> {
    Organization save(Organization entity);

    @Query("select m.organization from OrganizationMember m where m.organization.id = :id and m.user.id = :userId")
    Optional<Organization> findForMember(UUID id, UUID userId);
}
