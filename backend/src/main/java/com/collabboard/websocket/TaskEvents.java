package com.collabboard.websocket;

import com.collabboard.dto.response.TaskView;
import com.collabboard.entity.User;
import com.collabboard.entity.Task;
import jakarta.persistence.EntityManager;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.event.TransactionalEventListener;
import java.time.Instant;
import java.util.UUID;

@Component
public class TaskEvents {
    public enum Type { TASK_CREATED, TASK_UPDATED, TASK_MOVED, TASK_DELETED, COMMENT_ADDED }
    public record Event(UUID eventId, Type type, UUID projectId, UUID taskId, UUID actorId, String actorName,
                        long version, TaskView task, Instant occurredAt) {}
    private final ApplicationEventPublisher events;
    private final EntityManager entities;
    private final SimpMessagingTemplate broker;
    public TaskEvents(ApplicationEventPublisher events, EntityManager entities, SimpMessagingTemplate broker) {
        this.events = events;
        this.entities = entities;
        this.broker = broker;
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void record(UUID actor, Type type, TaskView task) {
        boolean deleted = type == Type.TASK_DELETED;
        events.publishEvent(new Event(UUID.randomUUID(), type, task.projectId(), task.id(), actor,
                entities.getReference(User.class, actor).getName(), deleted ? task.version()+1 : task.version(),
                deleted ? null : task, Instant.now()));
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void unassigned(UUID actor, Task task) {
        entities.refresh(task);
        record(actor, Type.TASK_UPDATED, TaskView.from(task));
    }

    @TransactionalEventListener
    public void deliver(Event event) { broker.convertAndSend("/topic/projects/" + event.projectId(), event); }
}
