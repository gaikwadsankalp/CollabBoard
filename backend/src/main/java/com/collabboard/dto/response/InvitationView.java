package com.collabboard.dto.response;

import com.collabboard.entity.*;
import java.util.UUID;
import java.time.Instant;

public record InvitationView(UUID id, String email, Role role, Instant expiresAt) {
    public static InvitationView from(Invitation i) {
        return new InvitationView(i.getId(), i.getEmail(), i.getRole(), i.getExpiresAt());
    }
}
