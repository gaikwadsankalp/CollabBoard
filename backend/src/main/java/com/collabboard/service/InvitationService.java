package com.collabboard.service;

import com.collabboard.dto.response.*;
import com.collabboard.entity.*;
import com.collabboard.exception.AuthProblem;
import com.collabboard.repository.*;
import com.collabboard.security.AuthRateLimiter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import static com.collabboard.security.Permissions.Action.*;

@Service
@Transactional
public class InvitationService {
    public record Created(InvitationView invitation, String link) {
        @Override public String toString() { return "Created[redacted]"; }
    }
    private static final SecureRandom RANDOM = new SecureRandom();
    private final OrgAccessService access;
    private final OrganizationRepository orgs;
    private final OrganizationMemberRepository members;
    private final InvitationRepository invitations;
    private final UserRepository users;
    private final AuthRateLimiter limiter;

    public InvitationService(OrgAccessService access, OrganizationRepository orgs, OrganizationMemberRepository members,
                             InvitationRepository invitations, UserRepository users, AuthRateLimiter limiter) {
        this.access = access; this.orgs = orgs; this.members = members;
        this.invitations = invitations; this.users = users; this.limiter = limiter;
    }

    public Created create(UUID org, UUID actor, String email, Role role) {
        var caller = access.lockMember(org, actor);
        access.requireRole(caller, INVITE, role, false);
        email = email.toLowerCase(Locale.ROOT);
        if (members.existsByOrganization_IdAndUser_EmailIgnoreCase(org, email)) throw conflict("ALREADY_MEMBER", "Already a member.");
        Instant now = Instant.now();
        invitations.findByOrganization_IdAndEmailIgnoreCaseAndAcceptedAtIsNullAndRevokedAtIsNull(org, email).ifPresent(old -> {
            if (old.getExpiresAt().isAfter(now)) throw pending();
            old.setRevokedAt(now);
            invitations.flush();
        });
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var invite = new Invitation();
        invite.setOrganization(caller.getOrganization());
        invite.setInvitedBy(caller.getUser());
        invite.setEmail(email);
        invite.setRole(role);
        invite.setExpiresAt(now.plus(Duration.ofDays(7)));
        invite.setTokenHash(TokenService.hash(token));
        try { invitations.saveAndFlush(invite); }
        catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof org.hibernate.exception.ConstraintViolationException violation
                    && "uq_invitations_pending".equals(violation.getConstraintName())) throw pending();
            throw ex;
        }
        return new Created(InvitationView.from(invite), "/invite/accept?token=" + token);
    }

    @Transactional(readOnly=true)
    public List<InvitationView> pending(UUID org, UUID actor) {
        var caller = access.requireMember(org, actor);
        access.requireRole(caller, REVOKE, null, false);
        return invitations.findByOrganization_IdAndAcceptedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(org, Instant.now())
                .stream().map(InvitationView::from).toList();
    }

    public void revoke(UUID org, UUID actor, UUID id) {
        var caller = access.lockMember(org, actor);
        var invite = invitations.findByIdAndOrganization_Id(id, org).orElseThrow(OrgAccessService::missing);
        access.requireRole(caller, REVOKE, null, false);
        requirePending(invite);
        invite.setRevokedAt(Instant.now());
    }

    public OrganizationView accept(String token, UUID actor) {
        var user = users.findById(actor).orElseThrow(AuthProblem::unauthenticated);
        limiter.check("invitation-accept-email", user.getEmail());
        String digest = TokenService.hash(token);
        UUID org = orgs.lockForInvitation(digest).orElseThrow(OrgAccessService::missing);
        var invite = invitations.findByOrganization_IdAndTokenHash(org, digest).orElseThrow(OrgAccessService::missing);
        if (!user.getEmail().equalsIgnoreCase(invite.getEmail()))
            throw new AuthProblem(HttpStatus.FORBIDDEN, "INVITATION_EMAIL_MISMATCH", "Sign in with the invited email.");
        requirePending(invite);
        if (members.findByOrganization_IdAndUser_Id(org, actor).isPresent()) throw conflict("ALREADY_MEMBER", "Already a member.");
        var membership = new OrganizationMember();
        membership.setOrganization(invite.getOrganization());
        membership.setUser(user);
        membership.setRole(invite.getRole());
        invite.setAcceptedAt(Instant.now());
        return OrganizationView.from(members.save(membership));
    }

    private static void requirePending(Invitation i) {
        if (i.getAcceptedAt() != null) throw conflict("INVITATION_USED", "Invitation already accepted.");
        if (!i.getExpiresAt().isAfter(Instant.now())) throw conflict("INVITATION_EXPIRED", "Invitation expired.");
        if (i.getRevokedAt() != null) throw conflict("INVITATION_REVOKED", "Invitation revoked.");
    }

    private static AuthProblem conflict(String code, String detail) { return new AuthProblem(HttpStatus.CONFLICT, code, detail); }
    private static AuthProblem pending() { return conflict("INVITATION_PENDING", "A pending invitation already exists."); }

    @Scheduled(fixedDelayString="PT1H")
    public void expirePending() { invitations.revokeExpired(Instant.now()); }
}
