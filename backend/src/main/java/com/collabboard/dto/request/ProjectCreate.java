package com.collabboard.dto.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record ProjectCreate(@NotBlank @Size(max=100) String name, String description) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ProjectCreate from(JsonNode body) {
        var fields = new PatchFields(body);
        fields.validate(Set.of("name", "description"));
        return new ProjectCreate(fields.has("name") ? fields.text("name", false) : null,
                fields.has("description") ? fields.text("description", true) : null);
    }
}
