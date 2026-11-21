package com.collabboard.repository;

import com.collabboard.entity.OrganizationMember;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface OrganizationMemberRepository extends Repository<OrganizationMember, UUID> {
    OrganizationMember save(OrganizationMember entity);

    Optional<OrganizationMember> findByOrganization_IdAndUser_Id(UUID organizationId, UUID userId);
}
