package com.collabboard.dto.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;

public interface StrictRequest {
    @JsonAnySetter
    default void unexpected(String field, Object value) { throw new IllegalArgumentException("Unexpected request field"); }
}
