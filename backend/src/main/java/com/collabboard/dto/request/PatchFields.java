package com.collabboard.dto.request;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;
import static com.collabboard.dto.request.PageOptions.invalid;

/** Preserve the distinction between an omitted field and an explicit null in a PATCH. */
public record PatchFields(JsonNode body) {
    public void validate(Set<String> allowed) {
        if (body == null || !body.isObject() || body.isEmpty()) throw invalid("Supply one or more fields.");
        body.fieldNames().forEachRemaining(key -> {
            if (!allowed.contains(key)) throw invalid("Unexpected update field.");
        });
    }

    public boolean has(String field) { return body.has(field); }

    public String text(String field, boolean nullable) {
        JsonNode value = body.get(field);
        if (nullable && value.isNull()) return null;
        if (!value.isTextual()) throw invalid("Invalid value for " + field + ".");
        return value.textValue();
    }

    public String requiredText(String field, int max) {
        String value = text(field, false);
        if (value.isBlank() || value.length() > max) throw invalid("Invalid " + field + ".");
        return value;
    }
}
