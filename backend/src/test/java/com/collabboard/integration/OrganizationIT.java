package com.collabboard.integration;

import com.collabboard.entity.Role;
import com.collabboard.exception.AuthProblem;
import com.collabboard.repository.*;
import com.collabboard.security.JwtService;
import com.collabboard.service.*;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.data.redis.core.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
class OrganizationIT extends DatabaseIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired JwtService jwt;
    @Autowired OrganizationService service;
    @Autowired InvitationService invitations;
    @Autowired OrgAccessService access;
    @Autowired TaskHistoryRepository history;
    @Autowired StringRedisTemplate redis;
    private static final AtomicInteger IPS = new AtomicInteger();
    private record Actor(UUID id, String email, String bearer) {}
    private record Team(Actor owner, UUID id) {
        String path() { return "/api/organizations/" + id; }
    }
    private Actor actor() {
        String email = UUID.randomUUID() + "@example.test";
        UUID id = db.queryForObject("insert into users(name,email,password_hash) values ('Tester',?,'fixture') returning id", UUID.class, email);
        return new Actor(id, email, jwt.issue(id));
    }
    private ResultActions send(Actor actor, MockHttpServletRequestBuilder request, Object body) throws Exception {
        if (body != null) request.contentType("application/json").content(json.writeValueAsBytes(body));
        return mvc.perform(request.header("Authorization", "Bearer " + actor.bearer)
                .with(r -> { r.setRemoteAddr("test-" + IPS.incrementAndGet()); return r; }));
    }
    private JsonNode result(ResultActions action, int status) throws Exception {
        return json.readTree(action.andExpect(status().is(status)).andReturn().getResponse().getContentAsString());
    }
    private Team team() throws Exception {
        Actor owner = actor();
        JsonNode created = result(send(owner, post("/api/organizations"), Map.of("name","Team")), 201);
        assertThat(created.path("role").asText()).isEqualTo("OWNER");
        return new Team(owner, UUID.fromString(created.get("id").asText()));
    }
    private UUID add(Team team, Actor who, Role role) {
        return db.queryForObject("insert into organization_members(organization_id,user_id,role) values (?,?,?) returning id",
                UUID.class, team.id, who.id, role.name());
    }
    private UUID memberId(Team team, Actor who) {
        return db.queryForObject("select id from organization_members where organization_id=? and user_id=?", UUID.class, team.id, who.id);
    }
    private ResultActions invite(Team t, Actor caller, Actor recipient, Role role) throws Exception {
        return send(caller, post(t.path()+"/invitations"), Map.of("email",recipient.email.toUpperCase(Locale.ROOT),"role",role));
    }
    private String token(JsonNode created) { return created.get("link").asText().split("token=",2)[1]; }
    private ResultActions accept(Actor who, String token) throws Exception {
        return send(who, post("/api/invitations/accept"), Map.of("token",token));
    }

    @ParameterizedTest @EnumSource(Role.class)
    void organizationMemberAndInvitationEndpointsRespectCallerRole(Role role) throws Exception {
        Team t = team();
        Actor caller = role == Role.OWNER ? t.owner : actor();
        if (role != Role.OWNER) add(t,caller,role);
        Actor another = actor();
        UUID target = add(t,another,Role.MEMBER);
        boolean owner = role == Role.OWNER;
        boolean manager = role != Role.MEMBER;
        assertThat(result(send(caller, get("/api/organizations"),null),200)).hasSize(1);
        send(caller,get(t.path()),null).andExpect(status().isOk());
        send(caller,get(t.path()+"/members"),null).andExpect(status().isOk());
        send(caller,patch(t.path()),Map.of("name","Renamed")).andExpect(status().is(owner ? 200 : 403));
        send(caller,patch(t.path()+"/members/"+target),Map.of("role","ADMIN")).andExpect(status().is(owner ? 200 : 403));
        send(caller,get(t.path()+"/invitations"),null).andExpect(status().is(manager ? 200 : 403));
        for (Role desired : Role.values())
            invite(t,caller,actor(),desired).andExpect(status().is(desired == Role.MEMBER && manager || desired == Role.ADMIN && owner ? 201 : 403));
        JsonNode created = result(invite(t,t.owner,actor(),Role.MEMBER),201);
        send(caller,delete(t.path()+"/invitations/"+created.at("/invitation/id").asText()),null).andExpect(status().is(manager ? 204 : 403));
        Actor admin = actor(); UUID adminId = add(t,admin,Role.ADMIN);
        send(caller,delete(t.path()+"/members/"+adminId),null).andExpect(status().is(owner ? 204 : 403));
        send(caller,delete(t.path()+"/members/"+target),null).andExpect(status().is(manager ? 204 : 403));
        send(caller,delete(t.path()),null).andExpect(status().is(owner ? 204 : 403));
    }

    @Test void crossOrganizationAndMixedIdsReturnNotFoundWithoutMutations() throws Exception {
        Team a = team(), b = team();
        Actor victim = actor();
        UUID member = add(b,victim,Role.MEMBER);
        UUID invite = UUID.fromString(result(invite(b,b.owner,actor(),Role.MEMBER),201).at("/invitation/id").asText());
        for (String suffix : List.of("", "/members","/invitations","/projects","/dashboard"))
            send(a.owner,get(b.path()+suffix),null).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        send(a.owner,patch(b.path()),Map.of("name","Other")).andExpect(status().isNotFound());
        send(a.owner,delete(b.path()),null).andExpect(status().isNotFound());
        send(a.owner,post(b.path()+"/invitations"),Map.of("email",actor().email,"role","MEMBER")).andExpect(status().isNotFound());
        for (String base : List.of(a.path(),b.path())) {
            send(a.owner,patch(base+"/members/"+member),Map.of("role","OWNER")).andExpect(status().isNotFound());
            send(a.owner,delete(base+"/members/"+member),null).andExpect(status().isNotFound());
            send(a.owner,delete(base+"/invitations/"+invite),null).andExpect(status().isNotFound());
        }
        assertThatThrownBy(() -> service.rename(b.id,a.owner.id,"Other")).isInstanceOfSatisfying(AuthProblem.class,e -> assertThat(e.status.value()).isEqualTo(404));
        assertThatThrownBy(() -> invitations.revoke(a.id,a.owner.id,invite)).isInstanceOfSatisfying(AuthProblem.class,e -> assertThat(e.status.value()).isEqualTo(404));
        send(a.owner,patch(a.path()),Map.of("name","Other","organizationId",b.id)).andExpect(status().isBadRequest());
        send(a.owner,post(a.path()+"/invitations"),Map.of("email",victim.email,"role","ADMIN","memberId",member))
                .andExpect(status().isBadRequest());
        assertThat(service.get(a.id,a.owner.id).name()).isEqualTo("Team");
        assertThat(memberId(b,victim)).isEqualTo(member);
        assertThat(service.get(b.id,b.owner.id).name()).isEqualTo("Team");
        assertThat(invitations.pending(b.id,b.owner.id)).hasSize(1);
    }

    @Test void storedTenantControlsProjectTaskCommentHistoryBoardAndActivityLookups() throws Exception {
        Team a=team(), b=team();
        UUID project=db.queryForObject("insert into projects(organization_id,created_by,name) values (?,?,'Private fixture') returning id",UUID.class,b.id,b.owner.id);
        UUID task=db.queryForObject("insert into tasks(organization_id,project_id,created_by,title,status,priority,position) values (?,?,?,'Fixture','TODO','LOW',0) returning id",UUID.class,b.id,project,b.owner.id);
        UUID comment=db.queryForObject("insert into comments(task_id,author_id,content) values (?,?,'Fixture') returning id",UUID.class,task,b.owner.id);
        UUID event=db.queryForObject("insert into task_history(organization_id,project_id,task_id,task_title,actor_id,action) values (?,?,?,'Fixture',?,'TASK_CREATED') returning id",UUID.class,b.id,project,task,b.owner.id);
        for (var resource : Map.of("projects",project,"tasks",task,"comments",comment).entrySet()) {
            assertThat(access.resourceContext(resource.getKey(),resource.getValue(),b.owner.id).organizationId()).isEqualTo(b.id);
            String path="/api/"+resource.getKey()+"/"+resource.getValue();
            send(a.owner,get(path),null).andExpect(status().isNotFound());
            send(a.owner,patch(path),Map.of("organizationId",a.id)).andExpect(status().isNotFound());
            send(a.owner,delete(path),null).andExpect(status().isNotFound());
        }
        for (String suffix : List.of("/board","/activity","/tasks"))
            send(a.owner,get("/api/projects/"+project+suffix),null).andExpect(status().isNotFound());
        for (String suffix : List.of("/history","/comments"))
            send(a.owner,get("/api/tasks/"+task+suffix),null).andExpect(status().isNotFound());
        send(a.owner,post("/api/tasks/"+task+"/move"),Map.of("projectId",project)).andExpect(status().isNotFound());
        assertThat(history.findByIdAndOrganization_Id(event,a.id)).isEmpty();
        assertThat(history.findByIdAndOrganization_Id(event,b.id)).isPresent();
    }

    private Properties redisCommands() {
        return redis.execute((RedisCallback<Properties>) c -> c.serverCommands().info("commandstats"));
    }

    @Test void nextRequestUsesPostgresAfterDemotionAndRemovalWithoutRedisReads() throws Exception {
        Team t=team(); Actor admin=actor();
        UUID id=add(t,admin,Role.ADMIN);
        var before=redisCommands();
        send(admin,get(t.path()+"/invitations"),null).andExpect(status().isOk());
        send(t.owner,patch(t.path()+"/members/"+id),Map.of("role","MEMBER")).andExpect(status().isOk());
        send(admin,get(t.path()+"/invitations"),null).andExpect(status().isForbidden());
        send(t.owner,delete(t.path()+"/members/"+id),null).andExpect(status().isNoContent());
        send(admin,get(t.path()),null).andExpect(status().isNotFound());
        assertThat(result(send(admin,get("/api/organizations"),null),200)).isEmpty();
        var after=redisCommands();
        for (String key : List.of("cmdstat_get","cmdstat_mget","cmdstat_hget","cmdstat_hgetall","cmdstat_set","cmdstat_hset"))
            assertThat(after.getProperty(key)).as(key).isEqualTo(before.getProperty(key));
    }

    @Test void validatesInvitationStateEmailReplacementAndSingleUse() throws Exception {
        Team t=team(); Actor recipient=actor(), wrong=actor();
        var first=result(invite(t,t.owner,recipient,Role.ADMIN),201);
        String token=token(first); UUID id=UUID.fromString(first.at("/invitation/id").asText());
        String hash=db.queryForObject("select token_hash from invitations where id=?",String.class,id);
        assertThat(hash).hasSize(64).isNotEqualTo(token);
        assertThat(result(send(t.owner,get(t.path()+"/invitations"),null),200).toString()).doesNotContain(token,hash);
        accept(wrong,token).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INVITATION_EMAIL_MISMATCH"));
        invite(t,t.owner,recipient,Role.ADMIN).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVITATION_PENDING"));
        db.update("update invitations set expires_at=now()-interval '1 second' where id=?",id);
        accept(recipient,token).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVITATION_EXPIRED"));
        var replacement=result(invite(t,t.owner,recipient,Role.ADMIN),201);
        assertThat(db.queryForObject("select revoked_at is not null from invitations where id=?",Boolean.class,id)).isTrue();
        accept(recipient,token).andExpect(status().isConflict());
        send(t.owner,delete(t.path()+"/invitations/"+replacement.at("/invitation/id").asText()),null).andExpect(status().isNoContent());
        accept(recipient,token(replacement)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVITATION_REVOKED"));
        String live=token(result(invite(t,t.owner,recipient,Role.ADMIN),201));
        result(accept(recipient,live),201);
        accept(recipient,live).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVITATION_USED"));
        assertThat(service.get(t.id,recipient.id).role()).isEqualTo(Role.ADMIN);
    }

    private List<Integer> race(Callable<ResultActions> first, Callable<ResultActions> second) throws Exception {
        var ready=new CountDownLatch(2); var start=new CountDownLatch(1);
        try (var pool=Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> futures=new ArrayList<>();
            for (var work : List.of(first,second)) futures.add(pool.submit(() -> {
                ready.countDown();
                if (!start.await(10,TimeUnit.SECONDS)) throw new TimeoutException();
                return work.call().andReturn().getResponse().getStatus();
            }));
            assertThat(ready.await(10,TimeUnit.SECONDS)).isTrue(); start.countDown();
            return List.of(futures.get(0).get(15,TimeUnit.SECONDS),futures.get(1).get(15,TimeUnit.SECONDS));
        }
    }

    @Test void concurrentInvitationCreationAndAcceptanceHaveOneWinnerEach() throws Exception {
        Team t=team(); Actor recipient=actor();
        Callable<ResultActions> create=() -> invite(t,t.owner,recipient,Role.MEMBER);
        assertThat(race(create,create)).containsExactlyInAnyOrder(201,409);
        assertThat(invitations.pending(t.id,t.owner.id)).hasSize(1);
        Actor second=actor();
        String raw=token(result(invite(t,t.owner,second,Role.ADMIN),201));
        Callable<ResultActions> join=() -> accept(second,raw);
        assertThat(race(join,join)).containsExactlyInAnyOrder(201,409);
        assertThat(db.queryForObject("select count(*) from organization_members where organization_id=? and user_id=?",Integer.class,t.id,second.id)).isOne();
        assertThat(service.get(t.id,second.id).role()).isEqualTo(Role.ADMIN);
    }

    @Test void soleOwnerProtectionAndConcurrentTransfer() throws Exception {
        Team t=team(); Actor one=actor(), two=actor();
        UUID first=add(t,one,Role.ADMIN), second=add(t,two,Role.MEMBER);
        String prefix=t.path()+"/members/";
        UUID owner=memberId(t,t.owner);
        send(t.owner,delete(prefix+owner),null).andExpect(status().isConflict());
        send(t.owner,patch(prefix+owner),Map.of("role","MEMBER")).andExpect(status().isConflict());
        send(one,patch(prefix+second),Map.of("role","OWNER")).andExpect(status().isForbidden());
        send(two,patch(prefix+first),Map.of("role","OWNER")).andExpect(status().isForbidden());
        assertThat(race(() -> send(t.owner,patch(prefix+first),Map.of("role","OWNER")),
                () -> send(t.owner,patch(prefix+second),Map.of("role","OWNER")))).containsExactlyInAnyOrder(200,403);
        assertThat(db.queryForObject("select count(*) from organization_members where organization_id=? and role='OWNER'",Integer.class,t.id)).isOne();
        assertThat(service.get(t.id,t.owner.id).role()).isEqualTo(Role.ADMIN);
        send(t.owner,delete(prefix+owner),null).andExpect(status().isNoContent());
        send(t.owner,get(t.path()),null).andExpect(status().isNotFound());
    }
}
