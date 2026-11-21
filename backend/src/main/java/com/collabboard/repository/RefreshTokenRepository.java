package com.collabboard.repository;

import com.collabboard.entity.RefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.Repository;
import java.time.Instant;
import java.util.*;

public interface RefreshTokenRepository extends Repository<RefreshToken, UUID> {
    RefreshToken save(RefreshToken entity);
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Query("select t.user.id from RefreshToken t where t.tokenHash = :hash")
    Optional<UUID> ownerId(String hash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshToken t where t.tokenHash = :hash")
    Optional<RefreshToken> lockByHash(String hash);

    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :now where t.familyId = :family and t.revokedAt is null")
    int revokeFamily(UUID family, Instant now);

    @Modifying
    @Query("delete from RefreshToken t where t.expiresAt < :cutoff or t.revokedAt < :cutoff")
    int removeOld(Instant cutoff);
}
