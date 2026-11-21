package com.collabboard.repository;

import com.collabboard.entity.Comment;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface CommentRepository extends Repository<Comment, UUID> {
    Comment save(Comment entity);

    Optional<Comment> findByIdAndTask_Organization_Id(UUID id, UUID organizationId);
}
