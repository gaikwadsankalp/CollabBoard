package com.collabboard.integration;

import com.collabboard.config.AuthSettings;
import com.collabboard.dto.request.*;
import com.collabboard.dto.response.TaskView;
import com.collabboard.entity.*;
import com.collabboard.security.JwtService;
import com.collabboard.service.*;
import com.fasterxml.jackson.databind.*;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import javax.crypto.spec.SecretKeySpec;
import java.lang.reflect.Type;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import static java.util.concurrent.TimeUnit.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, useMainMethod=SpringBootTest.UseMainMethod.ALWAYS)
class RealtimeIT extends DatabaseIntegrationTest {
    @LocalServerPort int port;
    @Autowired JwtService jwt;
    @Autowired AuthSettings settings;
    @Autowired JdbcTemplate db;
    @Autowired OrganizationService organizations;
    @Autowired ProjectService projects;
    @Autowired TaskService tasks;
    @Autowired CollaborationService discussion;
    @Autowired TransactionTemplate tx;
    @Autowired ObjectMapper json;
    final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    final WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
    final List<StompSession> sessions = new ArrayList<>();
    UUID owner, member, org, project, membership;

    @BeforeEach void setup() {
        scheduler.initialize();
        client.setTaskScheduler(scheduler);
        client.setDefaultHeartbeat(new long[]{0,0});
        client.start();
        owner=user(); member=user();
        org=organizations.create(owner,"Team").id();
        membership=db.queryForObject("insert into organization_members(organization_id,user_id,role) values (?,?,'ADMIN') returning id",
                UUID.class,org,member);
        project=projects.create(owner,org,new ProjectCreate("Project",null)).id();
    }
    @AfterEach void stop() {
        for (var session:sessions) if (session.isConnected()) session.disconnect();
        client.stop(); scheduler.shutdown();
    }
    UUID user() {
        return db.queryForObject("insert into users(name,email,password_hash) values ('Tester',?,'fixture') returning id",
                UUID.class,UUID.randomUUID()+"@example.test");
    }
    String topic() { return "/topic/projects/"+project; }
    static class Peer extends StompSessionHandlerAdapter {
        final CompletableFuture<Void> closed = new CompletableFuture<>();
        final BlockingQueue<byte[]> events = new LinkedBlockingQueue<>();
        StompSession session;
        @Override public Type getPayloadType(StompHeaders h) { return byte[].class; }
        @Override public void handleFrame(StompHeaders h,Object body) { closed.complete(null); }
        @Override public void handleTransportError(StompSession s,Throwable t) { closed.complete(null); }
        void subscribe(String destination) {
            session.subscribe(destination,new StompFrameHandler() {
                public Type getPayloadType(StompHeaders headers) { return byte[].class; }
                public void handleFrame(StompHeaders headers,Object payload) { events.add((byte[])payload); }
            });
        }
        void ready(String destination) throws Exception {
            var received = new CompletableFuture<Void>();
            var headers = new StompHeaders();
            headers.setDestination(destination);
            headers.setReceipt(UUID.randomUUID().toString());
            var sub=session.subscribe(headers,new StompFrameHandler() {
                public Type getPayloadType(StompHeaders h) { return byte[].class; }
                public void handleFrame(StompHeaders h,Object payload) { events.add((byte[])payload); }
            });
            sub.addReceiptTask(() -> received.complete(null));
            received.get(5,SECONDS);
        }
    }
    Peer connect(String token) throws Exception {
        var headers=new StompHeaders();
        if (token!=null) headers.set("Authorization","Bearer "+token);
        var peer=new Peer();
        var connected=client.connectAsync("ws://localhost:"+port+"/ws/websocket",new org.springframework.web.socket.WebSocketHttpHeaders(),headers,peer);
        peer.closed.thenRun(() -> connected.completeExceptionally(new IllegalStateException("Transport closed")));
        peer.session=connected.get(5,SECONDS);
        sessions.add(peer.session);
        return peer;
    }
    String token(Instant expiry) {
        var key=new SecretKeySpec(Base64.getDecoder().decode(settings.jwtSecret()),"HmacSHA256");
        return Jwts.builder().subject(member.toString()).issuedAt(Date.from(Instant.now().minusSeconds(30)))
                .expiration(Date.from(expiry)).claim("type","access").signWith(key,Jwts.SIG.HS256).compact();
    }
    TaskView create(String title) { return tasks.create(owner,project,new TaskCreate(title,null,null,null,null,null)); }

    @Test void connectRequiresAValidAccessTokenAndExpiresIdleSessions() throws Exception {
        for (String invalid : Arrays.asList(null,"bad",token(Instant.now().minusSeconds(5))))
            assertThatThrownBy(() -> connect(invalid)).isInstanceOf(ExecutionException.class);
        var peer=connect(token(Instant.now().plusSeconds(3)));
        peer.ready(topic());
        peer.closed.get(6,SECONDS);
        create("After expiry");
        assertThat(peer.events.poll(250,MILLISECONDS)).isNull();
    }
    @Test void destinationAndSendRulesAreEnforced() throws Exception {
        var outsider=connect(jwt.issue(user()));
        outsider.subscribe(topic());
        outsider.closed.get(5,SECONDS);
        for (String destination:List.of("/topic/projects/*","/queue/notifications","/user/"+owner+"/queue/notifications")) {
            var peer=connect(jwt.issue(member));
            peer.subscribe(destination);
            peer.closed.get(5,SECONDS);
        }
        var allowed=connect(jwt.issue(member));
        allowed.ready(topic());
        allowed.ready("/user/queue/notifications");
        for (String destination:List.of(topic(),"/app/tasks","/user/queue/notifications")) {
            var sender=connect(jwt.issue(owner));
            sender.session.send(destination,new byte[]{1});
            sender.closed.get(5,SECONDS);
        }
        assertThat(allowed.events.poll(250,MILLISECONDS)).isNull();
    }
    @Test void afterCommitFanoutAndRollback() throws Exception {
        var first=connect(jwt.issue(owner)); var second=connect(jwt.issue(member));
        first.ready(topic()); second.ready(topic());
        tx.executeWithoutResult(status -> { create("Rolled back"); status.setRollbackOnly(); });
        assertThat(first.events.poll(250,MILLISECONDS)).isNull();
        var task=tx.execute(status -> {
            var created=create("Committed");
            assertThat(first.events).isEmpty();
            return created;
        });
        var patch=new PatchFields(json.createObjectNode().put("title","Edited").put("version",0));
        tasks.update(owner,task.id(),patch);
        tasks.move(owner,task.id(),new PatchFields(json.createObjectNode().put("status","DONE").put("position",1).put("version",1)));
        discussion.add(member,task.id(),"Reviewed");
        tasks.delete(owner,task.id());
        for (String type:List.of("TASK_CREATED","TASK_UPDATED","TASK_MOVED","COMMENT_ADDED","TASK_DELETED")) {
            byte[] payload=first.events.poll(5,SECONDS);
            assertThat(payload).isNotNull();
            assertThat(second.events.poll(5,SECONDS)).containsExactly(payload);
            var event=json.readTree(payload);
            assertThat(event.path("type").asText()).isEqualTo(type);
            assertThat(event.path("taskId").asText()).isEqualTo(task.id().toString());
            assertThat(event.path("projectId").asText()).isEqualTo(project.toString());
            assertThat(event.path("actorId").asText()).isEqualTo((type.equals("COMMENT_ADDED")?member:owner).toString());
            assertThat(event.path("actorName").asText()).isEqualTo("Tester");
            assertThat(UUID.fromString(event.path("eventId").asText())).isNotNull();
            assertThat(Instant.parse(event.path("occurredAt").asText())).isNotNull();
            if (type.equals("TASK_DELETED")) {
                assertThat(event.path("task").isNull()).isTrue();
                assertThat(event.path("version").asLong()).isEqualTo(3);
            } else assertThat(event.at("/task/version")).isEqualTo(event.path("version"));
        }
    }
    @Test void roleChangeReauthenticatesAndRemovedMemberCannotResume() throws Exception {
        var assigned=tasks.create(owner,project,new TaskCreate("Assigned",null,null,null,member,null));
        var observer=connect(jwt.issue(owner)); observer.ready(topic());
        var admin=connect(jwt.issue(member)); admin.ready(topic());
        organizations.changeRole(org,owner,membership,Role.MEMBER);
        admin.closed.get(5,SECONDS);
        var restricted=connect(jwt.issue(member)); restricted.ready(topic());
        assertThatThrownBy(() -> projects.create(member,org,new ProjectCreate("Denied",null)))
                .isInstanceOf(com.collabboard.exception.AuthProblem.class);
        organizations.remove(org,owner,membership);
        restricted.closed.get(5,SECONDS);
        var update=json.readTree(observer.events.poll(5,SECONDS));
        assertThat(update.path("type").asText()).isEqualTo("TASK_UPDATED");
        assertThat(update.path("taskId").asText()).isEqualTo(assigned.id().toString());
        assertThat(update.path("version").asLong()).isEqualTo(assigned.version()+1);
        assertThat(update.at("/task/assigneeId").isNull()).isTrue();
        create("Private");
        assertThat(restricted.events.poll(250,MILLISECONDS)).isNull();
        var removed=connect(jwt.issue(member));
        removed.subscribe(topic());
        removed.closed.get(5,SECONDS);
    }
}
