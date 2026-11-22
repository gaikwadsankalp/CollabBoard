package com.collabboard.security;

import com.collabboard.entity.Role;
import java.util.UUID;

/** Request attribute for the authenticated caller in the resource's stored organization. */
public record OrgContext(UUID organizationId, Role role) {}
