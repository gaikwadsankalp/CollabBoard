package com.collabboard.dto.response;

import com.collabboard.entity.*;
import java.util.UUID;

public record OrganizationView(UUID id, String name, Role role) {
    public static OrganizationView from(OrganizationMember m) {
        return new OrganizationView(m.getOrganization().getId(), m.getOrganization().getName(), m.getRole());
    }
}
