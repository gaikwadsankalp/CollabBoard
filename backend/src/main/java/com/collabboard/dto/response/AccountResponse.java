package com.collabboard.dto.response;

import com.collabboard.entity.User;
import java.util.UUID;

public record AccountResponse(UUID id, String name, String email) {
    public static AccountResponse from(User user) {
        return new AccountResponse(user.getId(), user.getName(), user.getEmail());
    }
}
