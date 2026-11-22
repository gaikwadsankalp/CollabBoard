package com.collabboard.dto.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.*;
import java.util.Set;

public record CommentCreate(@NotBlank @Size(max=5000) String content) {
    @JsonCreator(mode=JsonCreator.Mode.DELEGATING)
    public static CommentCreate from(JsonNode body) {
        var fields = new PatchFields(body);
        fields.validate(Set.of("content"));
        return new CommentCreate(fields.requiredText("content", 5000));
    }
}
