package com.collabboard.repository;

import com.collabboard.entity.Organization;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import java.util.*;

public interface OrganizationRepository extends Repository<Organization, UUID> {
    Organization save(Organization entity);
    void delete(Organization entity);

    @Query("select m.organization from OrganizationMember m where m.organization.id = :id and m.user.id = :userId")
    Optional<Organization> findForMember(UUID id, UUID userId);

    @Query(value = "select id from organizations where id=:id for share", nativeQuery = true)
    Optional<UUID> shareForTaskWrite(UUID id);

    @Query(value = """
            select o.id from organizations o where o.id=:id and exists
            (select 1 from organization_members m where m.organization_id=o.id and m.user_id=:userId)
            for update of o
            """, nativeQuery = true)
    Optional<UUID> lockForMember(UUID id, UUID userId);

    @Query(value = """
            select o.id from organizations o join invitations i on i.organization_id=o.id
            where i.token_hash=:hash for update of o
            """, nativeQuery = true)
    Optional<UUID> lockForInvitation(String hash);
}
