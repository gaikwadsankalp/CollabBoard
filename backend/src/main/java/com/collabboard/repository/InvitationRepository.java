package com.collabboard.repository;

import com.collabboard.entity.Invitation;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface InvitationRepository extends Repository<Invitation, UUID> {
    Invitation save(Invitation entity);

    Optional<Invitation> findByIdAndOrganization_Id(UUID id, UUID organizationId);
}
