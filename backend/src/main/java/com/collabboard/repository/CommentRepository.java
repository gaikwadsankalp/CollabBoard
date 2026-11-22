package com.collabboard.repository;

import com.collabboard.entity.Comment;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface CommentRepository extends Repository<Comment, UUID> {
    Comment save(Comment entity);
    Comment saveAndFlush(Comment entity);
    void delete(Comment entity);
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths="author")
    java.util.List<Comment> findByTask_Organization_IdAndTask_IdOrderByCreatedAtAscIdAsc(UUID org, UUID task);

    Optional<Comment> findByIdAndTask_Organization_Id(UUID id, UUID organizationId);

    @org.springframework.data.jpa.repository.Query("""
            select new com.collabboard.security.OrgContext(m.organization.id, m.role)
            from OrganizationMember m, Comment c
            where c.id=:id and c.task.organization.id=m.organization.id and m.user.id=:actor
            """)
    Optional<com.collabboard.security.OrgContext> contextForMember(UUID id, UUID actor);
}
