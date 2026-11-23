package com.collabboard.service;

import com.collabboard.entity.OrganizationMember;
import com.collabboard.entity.Role;
import com.collabboard.entity.User;
import com.collabboard.exception.AuthProblem;
import com.collabboard.repository.*;
import com.collabboard.websocket.LiveSessions.AccessChanged;
import com.collabboard.websocket.TaskEvents;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class OwnershipTest {
    private final UUID org = UUID.randomUUID(), actor = UUID.randomUUID(), ownerId = UUID.randomUUID();
    private final OrgAccessService access = mock(OrgAccessService.class);
    private final OrganizationMemberRepository members = mock(OrganizationMemberRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final OrganizationService service = new OrganizationService(events, mock(TaskEvents.class),
            mock(TaskRepository.class), mock(AuditService.class), mock(DashboardService.class), access,
            members, mock(OrganizationRepository.class), mock(UserRepository.class));
    private final OrganizationMember owner = spy(new OrganizationMember());

    OwnershipTest() {
        owner.setRole(Role.OWNER);
        when(owner.getId()).thenReturn(ownerId);
        when(access.lockMember(org, actor)).thenReturn(owner);
        when(members.findByOrganization_IdAndId(org, ownerId)).thenReturn(Optional.of(owner));
    }

    @Test void transferReleasesUniqueOwnerSlotBeforePromotingTheSuccessor() {
        UUID successorId = UUID.randomUUID(), userId = UUID.randomUUID();
        var successor = spy(new OrganizationMember());
        var user = mock(User.class);
        when(user.getId()).thenReturn(userId);
        successor.setUser(user);
        successor.setRole(Role.MEMBER);
        when(members.findByOrganization_IdAndId(org, successorId)).thenReturn(Optional.of(successor));

        var result = service.changeRole(org, actor, successorId, Role.OWNER);

        var order = inOrder(owner, members, successor);
        order.verify(owner).setRole(Role.ADMIN);
        order.verify(members).flush();
        order.verify(successor).setRole(Role.OWNER);
        assertThat(owner.getRole()).isEqualTo(Role.ADMIN);
        assertThat(result.role()).isEqualTo(Role.OWNER);
        assertThat(result.userId()).isEqualTo(userId);
        verify(events).publishEvent(new AccessChanged(org, actor));
        verify(events).publishEvent(new AccessChanged(org, userId));
    }

    @Test void soleOwnerCannotLeaveOrBeDemotedInPlace() {
        assertThatThrownBy(() -> service.remove(org, actor, ownerId))
                .isInstanceOfSatisfying(AuthProblem.class, e -> assertThat(e.code).isEqualTo("OWNER_REQUIRED"));
        assertThatThrownBy(() -> service.changeRole(org, actor, ownerId, Role.MEMBER))
                .isInstanceOfSatisfying(AuthProblem.class, e -> assertThat(e.code).isEqualTo("OWNER_REQUIRED"));
        assertThat(owner.getRole()).isEqualTo(Role.OWNER);
        verify(members, never()).delete(any());
        verify(members, never()).flush();
        verifyNoInteractions(events);
    }
}
