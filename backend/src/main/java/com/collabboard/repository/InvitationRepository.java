package com.collabboard.repository;

import com.collabboard.entity.Invitation;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.Repository;
import java.time.Instant;
import java.util.*;

public interface InvitationRepository extends Repository<Invitation, UUID> {
    Invitation save(Invitation entity);
    Invitation saveAndFlush(Invitation entity);
    void flush();
    Optional<Invitation> findByIdAndOrganization_Id(UUID id, UUID organizationId);
    Optional<Invitation> findByOrganization_IdAndTokenHash(UUID org, String digest);
    Optional<Invitation> findByOrganization_IdAndEmailIgnoreCaseAndAcceptedAtIsNullAndRevokedAtIsNull(UUID org, String email);
    List<Invitation> findByOrganization_IdAndAcceptedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(UUID org, Instant now);

    @Modifying
    @Query("update Invitation i set i.revokedAt=:now where i.acceptedAt is null and i.revokedAt is null and i.expiresAt <= :now")
    int revokeExpired(Instant now);
}
