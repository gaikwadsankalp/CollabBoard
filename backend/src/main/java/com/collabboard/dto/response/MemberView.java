package com.collabboard.dto.response;

import com.collabboard.entity.*;
import java.util.UUID;

public record MemberView(UUID id, UUID userId, String name, String email, Role role) {
    public static MemberView from(OrganizationMember m) {
        var u = m.getUser();
        return new MemberView(m.getId(), u.getId(), u.getName(), u.getEmail(), m.getRole());
    }
}
