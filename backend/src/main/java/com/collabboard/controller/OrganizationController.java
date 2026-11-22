package com.collabboard.controller;

import com.collabboard.dto.response.*;
import com.collabboard.entity.Role;
import com.collabboard.service.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.*;

@RestController
@RequestMapping("/api")
public class OrganizationController {
    // No request DTO accepts a caller, tenant or member ID in place of the authenticated/path identity.
    public interface StrictRequest {
        @com.fasterxml.jackson.annotation.JsonAnySetter
        default void unexpected(String field, Object value) { throw new IllegalArgumentException("Unexpected request field"); }
    }
    public record Name(@NotBlank @Size(max=100) String name) implements StrictRequest {}
    public record ChangeRole(@NotNull Role role) implements StrictRequest {}
    public record Invite(@NotBlank @Email @Size(max=255) String email, @NotNull Role role) implements StrictRequest {}
    public record Accept(@NotBlank @Pattern(regexp="[A-Za-z0-9_-]{43}") String token) implements StrictRequest {
        @Override public String toString() { return "Accept[redacted]"; }
    }
    private final OrganizationService organizations;
    private final InvitationService invitations;
    public OrganizationController(OrganizationService organizations, InvitationService invitations) {
        this.organizations = organizations; this.invitations = invitations;
    }

    @GetMapping("/organizations")
    public List<OrganizationView> mine(@AuthenticationPrincipal UUID actor) { return organizations.mine(actor); }

    @PostMapping("/organizations")
    public ResponseEntity<OrganizationView> create(@AuthenticationPrincipal UUID actor, @Valid @RequestBody Name body) {
        var org = organizations.create(actor, body.name());
        return ResponseEntity.created(URI.create("/api/organizations/" + org.id())).body(org);
    }

    @GetMapping("/organizations/{org}")
    public OrganizationView get(@PathVariable UUID org, @AuthenticationPrincipal UUID actor) { return organizations.get(org, actor); }

    @PatchMapping("/organizations/{org}")
    public OrganizationView rename(@PathVariable UUID org, @AuthenticationPrincipal UUID actor, @Valid @RequestBody Name body) {
        return organizations.rename(org, actor, body.name());
    }

    @DeleteMapping("/organizations/{org}")
    public ResponseEntity<Void> delete(@PathVariable UUID org, @AuthenticationPrincipal UUID actor) {
        organizations.delete(org, actor);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/organizations/{org}/members")
    public List<MemberView> members(@PathVariable UUID org, @AuthenticationPrincipal UUID actor) {
        return organizations.listMembers(org, actor);
    }

    @PatchMapping("/organizations/{org}/members/{member}")
    public MemberView role(@PathVariable UUID org, @PathVariable UUID member, @AuthenticationPrincipal UUID actor,
                           @Valid @RequestBody ChangeRole body) {
        return organizations.changeRole(org, actor, member, body.role());
    }

    @DeleteMapping("/organizations/{org}/members/{member}")
    public ResponseEntity<Void> remove(@PathVariable UUID org, @PathVariable UUID member, @AuthenticationPrincipal UUID actor) {
        organizations.remove(org, actor, member);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/organizations/{org}/invitations")
    public List<InvitationView> pending(@PathVariable UUID org, @AuthenticationPrincipal UUID actor) {
        return invitations.pending(org, actor);
    }

    @PostMapping("/organizations/{org}/invitations")
    public ResponseEntity<InvitationService.Created> invite(@PathVariable UUID org, @AuthenticationPrincipal UUID actor,
                                                           @Valid @RequestBody Invite body) {
        var created = invitations.create(org, actor, body.email(), body.role());
        return ResponseEntity.created(URI.create("/api/organizations/" + org + "/invitations/" + created.invitation().id())).body(created);
    }

    @DeleteMapping("/organizations/{org}/invitations/{id}")
    public ResponseEntity<Void> revoke(@PathVariable UUID org, @PathVariable UUID id, @AuthenticationPrincipal UUID actor) {
        invitations.revoke(org, actor, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/invitations/accept")
    public ResponseEntity<OrganizationView> accept(@AuthenticationPrincipal UUID actor, @Valid @RequestBody Accept body) {
        var org = invitations.accept(body.token(), actor);
        return ResponseEntity.created(URI.create("/api/organizations/" + org.id())).body(org);
    }
}
