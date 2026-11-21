package com.collabboard.repository;

import com.collabboard.entity.RefreshToken;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends Repository<RefreshToken, UUID> {
    RefreshToken save(RefreshToken entity);

    Optional<RefreshToken> findByTokenHash(String tokenHash);
}
