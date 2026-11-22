package com.collabboard.service;

import com.collabboard.entity.*;
import com.collabboard.repository.TaskHistoryRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AuditServiceTest {
    @ParameterizedTest @EnumSource(HistoryAction.class)
    void capturesActorScopeSnapshotAndValues(HistoryAction action) {
        var repo = mock(TaskHistoryRepository.class);
        var entities = mock(EntityManager.class);
        var actorId = UUID.randomUUID();
        var actor = new User();
        when(entities.getReference(User.class, actorId)).thenReturn(actor);
        var task = mock(Task.class);
        when(task.getId()).thenReturn(UUID.randomUUID());
        when(task.getTitle()).thenReturn("Design");
        when(task.getOrganization()).thenReturn(new Organization());
        when(task.getProject()).thenReturn(new Project());
        new AuditService(repo,entities,new ObjectMapper(),null).record(actorId,task,action,"before","after");
        var captured=ArgumentCaptor.forClass(TaskHistory.class);
        verify(repo).save(captured.capture());
        var h=captured.getValue();
        assertThat(h.getAction()).isEqualTo(action);
        assertThat(h.getActor()).isSameAs(actor);
        assertThat(h.getOrganization()).isSameAs(task.getOrganization());
        assertThat(h.getProject()).isSameAs(task.getProject());
        assertThat(h.getTaskId()).isEqualTo(task.getId());
        assertThat(h.getTaskTitle()).isEqualTo("Design");
        assertThat(h.getOldValue()).isEqualTo("before");
        assertThat(h.getNewValue()).isEqualTo("after");
    }
}
