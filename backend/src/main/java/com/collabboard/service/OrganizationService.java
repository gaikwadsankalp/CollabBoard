package com.collabboard.service;

import com.collabboard.dto.response.*;
import com.collabboard.entity.*;
import com.collabboard.exception.AuthProblem;
import com.collabboard.repository.*;
import com.collabboard.websocket.LiveSessions.AccessChanged;
import com.collabboard.websocket.TaskEvents;
import org.springframework.context.ApplicationEventPublisher;
import org.slf4j.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.collabboard.security.Permissions.Action.*;

@Service
@Transactional
public class OrganizationService {
    private static final Logger LOG = LoggerFactory.getLogger(OrganizationService.class);
    private final OrgAccessService access;
    private final OrganizationMemberRepository members;
    private final OrganizationRepository orgs;
    private final UserRepository users;

    private final DashboardService dashboard;

    private final AuditService audit;

    private final ApplicationEventPublisher events;
    private final TaskEvents taskEvents;
    private final TaskRepository tasks;

    public OrganizationService(ApplicationEventPublisher events, TaskEvents taskEvents, TaskRepository tasks, AuditService audit, DashboardService dashboard, OrgAccessService access, OrganizationMemberRepository members,
                               OrganizationRepository orgs, UserRepository users) {
        this.events = events;
        this.taskEvents = taskEvents;
        this.tasks = tasks;
        this.audit = audit;
        this.dashboard = dashboard;
        this.access = access; this.members = members; this.orgs = orgs; this.users = users;
    }

    public OrganizationView create(UUID actor, String name) {
        var user = users.findById(actor).orElseThrow(AuthProblem::unauthenticated);
        var org = new Organization();
        org.setName(name);
        org.setCreatedBy(user);
        orgs.save(org);
        var owner = new OrganizationMember();
        owner.setOrganization(org);
        owner.setUser(user);
        owner.setRole(Role.OWNER);
        return OrganizationView.from(members.save(owner));
    }

    @Transactional(readOnly=true)
    public List<OrganizationView> mine(UUID actor) {
        return members.findByUser_IdOrderByOrganization_NameAsc(actor).stream().map(OrganizationView::from).toList();
    }

    @Transactional(readOnly=true)
    public OrganizationView get(UUID org, UUID actor) { return OrganizationView.from(access.requireMember(org, actor)); }

    public OrganizationView rename(UUID org, UUID actor, String name) {
        var caller = access.lockMember(org, actor);
        access.requireRole(caller, RENAME, null, false);
        caller.getOrganization().setName(name);
        return OrganizationView.from(caller);
    }

    public void delete(UUID org, UUID actor) {
        var caller = access.lockMember(org, actor);
        access.requireRole(caller, DELETE_ORG, null, false);
        dashboard.changed(org);
        orgs.delete(caller.getOrganization());
        accessChanged(org, null);
    }

    @Transactional(readOnly=true)
    public List<MemberView> listMembers(UUID org, UUID actor) {
        access.requireMember(org, actor);
        return members.findByOrganization_IdOrderByJoinedAtAsc(org).stream().map(MemberView::from).toList();
    }

    public MemberView changeRole(UUID org, UUID actor, UUID member, Role role) {
        var caller = access.lockMember(org, actor);
        var target = members.findByOrganization_IdAndId(org, member).orElseThrow(OrgAccessService::missing);
        access.requireRole(caller, role == Role.OWNER ? TRANSFER : CHANGE_ROLE, null, false);
        if (target.getRole() == Role.OWNER) throw ownerConflict();
        if (role == Role.OWNER) {
            caller.setRole(Role.ADMIN);
            accessChanged(org, actor);
            members.flush();
        }
        target.setRole(role);
        accessChanged(org, target.getUser().getId());
        LOG.info("membership_role_changed org={} member={} role={}", org, member, role);
        return MemberView.from(target);
    }

    public void remove(UUID org, UUID actor, UUID member) {
        var caller = access.lockMember(org, actor);
        var target = members.findByOrganization_IdAndId(org, member).orElseThrow(OrgAccessService::missing);
        if (caller.getId().equals(member) && target.getRole() == Role.OWNER) throw ownerConflict();
        access.requireRole(caller, REMOVE, target.getRole(), caller.getId().equals(member));
        audit.memberRemoved(org, actor, target.getUser().getId());
        var unassigned = tasks.findByOrganization_IdAndAssignedTo_IdOrderByDueDateAscIdAsc(org, target.getUser().getId());
        members.delete(target);
        members.flush(); // The FK and version trigger have now applied the unassignments.
        for (var task : unassigned) taskEvents.unassigned(actor, task);
        accessChanged(org, target.getUser().getId());
        dashboard.changed(org);
        LOG.info("membership_removed org={} member={}", org, member);
    }

    private void accessChanged(UUID org, UUID actor) {
        events.publishEvent(new AccessChanged(org, actor));
    }

    private AuthProblem ownerConflict() {
        return new AuthProblem(HttpStatus.CONFLICT, "OWNER_REQUIRED", "Transfer ownership to another member first.");
    }
}
