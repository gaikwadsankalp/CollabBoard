package com.collabboard.websocket;

import com.collabboard.security.JwtService;
import com.collabboard.service.OrgAccessService;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.*;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;

import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class LiveSessions implements ChannelInterceptor {
    private static final String TOPIC = "/topic/projects/";
    private static final String PERSONAL = "/user/queue/notifications";
    private final Map<String, Session> connections = new ConcurrentHashMap<>();
    private final JwtService jwt;
    private final OrgAccessService access;

    private static class Session {
        final WebSocketSession socket;
        JwtService.Access identity;
        boolean closed;
        final Map<String, UUID> organizations = new HashMap<>();
        Session(WebSocketSession socket) { this.socket = socket; }
    }

    public LiveSessions(JwtService jwt, OrgAccessService access) {
        this.jwt = jwt;
        this.access = access;
    }

    public WebSocketHandler track(WebSocketHandler handler) {
        return new WebSocketHandlerDecorator(handler) {
            @Override public void afterConnectionEstablished(WebSocketSession socket) throws Exception {
                connections.put(socket.getId(), new Session(socket));
                super.afterConnectionEstablished(socket);
            }
            @Override public void afterConnectionClosed(WebSocketSession socket, CloseStatus status) throws Exception {
                connections.remove(socket.getId());
                super.afterConnectionClosed(socket, status);
            }
        };
    }

    @Override public Message<?> preSend(Message<?> message, MessageChannel channel) {
        var frame = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (frame == null) throw denied();
        var command = frame.getCommand();
        if (command == StompCommand.DISCONNECT) return message;
        var session = connections.get(frame.getSessionId());
        if (session == null) throw denied();
        synchronized (session) {
            try { return authorize(message, frame, command, session); }
            catch (RuntimeException rejected) {
                org.slf4j.LoggerFactory.getLogger(LiveSessions.class).warn("stomp_frame_denied command={}", command);
                close(session);
                return null;
            }
        }
    }

    private Message<?> authorize(Message<?> message, StompHeaderAccessor frame, StompCommand command, Session session) {
        if (session.closed) throw denied();
        if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
            var headers = frame.getNativeHeader("Authorization");
            frame.removeNativeHeader("Authorization");
            if (session.identity != null || headers == null || headers.size() != 1 || !headers.get(0).startsWith("Bearer ")) throw denied();
            try { session.identity = jwt.verify(headers.get(0).substring(7)); }
            catch (RuntimeException ex) { throw denied(); }
            frame.setUser(() -> session.identity.userId().toString());
            return message;
        }
        if (!valid(session)) throw denied();
        if (command == StompCommand.SUBSCRIBE) {
            String dest = frame.getDestination();
            String id = frame.getSubscriptionId();
            if (dest == null || id == null || id.isBlank() || session.organizations.containsKey(id)) throw denied();
            if (PERSONAL.equals(dest)) {
                session.organizations.put(id, null);
            } else {
                UUID project = projectId(dest);
                var context = access.resourceContext("projects", project, session.identity.userId());
                session.organizations.put(id, context.organizationId());
            }
        } else if (command == StompCommand.UNSUBSCRIBE) {
            session.organizations.remove(frame.getSubscriptionId());
        } else if (frame.getMessageType() != SimpMessageType.HEARTBEAT) throw denied();
        return message;
    }

    private static UUID projectId(String dest) {
        if (!dest.startsWith(TOPIC)) throw denied();
        var id = UUID.fromString(dest.substring(TOPIC.length()));
        if (!dest.equals(TOPIC + id)) throw denied();
        return id;
    }

    private static boolean valid(Session s) {
        return !s.closed && s.identity != null && s.identity.expiresAt().isAfter(Instant.now()) && s.socket.isOpen();
    }

    // Authorize on the delivery thread as well: a queued frame can outlive a subscription or membership.
    public final ExecutorChannelInterceptor delivery = new ExecutorChannelInterceptor() {
        @Override public Message<?> beforeHandle(Message<?> message, MessageChannel channel, MessageHandler handler) {
            var h = SimpMessageHeaderAccessor.wrap(message);
            if (h.getMessageType() != SimpMessageType.MESSAGE) return message;
            var s = connections.get(h.getSessionId());
            if (s == null) return null;
            synchronized (s) {
                if (!valid(s)) return null;
                String dest = h.getDestination();
                if (dest != null && dest.startsWith(TOPIC)) {
                    try {
                        var org = access.resourceContext("projects", projectId(dest), s.identity.userId()).organizationId();
                        if (!org.equals(s.organizations.get(h.getSubscriptionId()))) return null;
                    } catch (RuntimeException ex) { return null; }
                }
                return message;
            }
        }
    };

    public record AccessChanged(UUID organizationId, UUID userId) {}

    @TransactionalEventListener
    public void revoke(AccessChanged change) {
        for (var s : connections.values()) synchronized (s) {
            if (s.identity != null && (change.userId() == null || change.userId().equals(s.identity.userId()))
                    && s.organizations.containsValue(change.organizationId())) close(s);
        }
    }

    @Scheduled(fixedDelay=1000)
    public void expire() {
        for (var s : connections.values()) synchronized (s) {
            if (s.identity != null && !valid(s)) close(s);
        }
    }

    private static void close(Session session) {
        session.closed = true;
        try { session.socket.close(CloseStatus.POLICY_VIOLATION); }
        catch (IOException ignored) { /* Transport already disconnected. */ }
    }
    private static IllegalArgumentException denied() { return new IllegalArgumentException("STOMP request denied"); }
}
