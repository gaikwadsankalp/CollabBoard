package com.collabboard.repository;

import com.collabboard.entity.User;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends Repository<User, UUID> {
    User save(User entity);

    Optional<User> findByEmailIgnoreCase(String email);
}
