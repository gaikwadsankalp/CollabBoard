package com.collabboard.repository;

import com.collabboard.entity.OrganizationMember;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;
import java.util.*;

public interface OrganizationMemberRepository extends Repository<OrganizationMember, UUID> {
    OrganizationMember save(OrganizationMember entity);
    void delete(OrganizationMember entity);
    void flush();
    Optional<OrganizationMember> findByOrganization_IdAndUser_Id(UUID organizationId, UUID userId);
    Optional<OrganizationMember> findByOrganization_IdAndId(UUID organizationId, UUID id);

    @EntityGraph(attributePaths="organization")
    List<OrganizationMember> findByUser_IdOrderByOrganization_NameAsc(UUID userId);
    @EntityGraph(attributePaths="user")
    List<OrganizationMember> findByOrganization_IdOrderByJoinedAtAsc(UUID organizationId);
    boolean existsByOrganization_IdAndUser_EmailIgnoreCase(UUID org, String email);
}
