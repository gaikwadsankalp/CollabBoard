package com.collabboard.dto.response;

import com.collabboard.entity.Comment;
import java.time.Instant;
import java.util.UUID;

public record CommentView(UUID id, UUID taskId, UUID authorId, String authorName, String content, Instant createdAt) {
    public static CommentView from(Comment c) {
        return new CommentView(c.getId(), c.getTask().getId(), c.getAuthor().getId(), c.getAuthor().getName(),
                c.getContent(), c.getCreatedAt());
    }
}
