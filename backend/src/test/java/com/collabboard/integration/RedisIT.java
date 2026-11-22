package com.collabboard.integration;

import com.collabboard.security.*;
import com.collabboard.service.DashboardService;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.autoconfigure.web.servlet.*;
import org.springframework.data.redis.cache.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.awaitility.Awaitility;
import java.time.Duration;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
class RedisIT extends DatabaseIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired StringRedisTemplate redis;
    @Autowired RedisCacheManager manager;
    @Autowired DashboardService dashboards;
    @Autowired TransactionTemplate transactions;
    @Autowired @Qualifier("redis") GenericContainer<?> server;

    private UUID user() {
        return db.queryForObject("insert into users(name,email,password_hash) values ('Test',?,'test') returning id",
                UUID.class, UUID.randomUUID()+"@example.test");
    }
    private ResultActions send(UUID actor, MockHttpServletRequestBuilder req, Object body) throws Exception {
        if (body != null) req.contentType("application/json").content(json.writeValueAsBytes(body));
        return mvc.perform(req.header("Authorization","Bearer "+jwt.issue(actor)));
    }
    private JsonNode result(ResultActions request, int statusCode) throws Exception {
        return json.readTree(request.andExpect(status().is(statusCode)).andReturn().getResponse().getContentAsByteArray());
    }
    private UUID org(UUID actor) throws Exception {
        return UUID.fromString(result(send(actor,post("/api/organizations"),Map.of("name","Team")),201).path("id").asText());
    }
    private String project(UUID actor, UUID org) throws Exception {
        return "/api/projects/"+result(send(actor,post("/api/organizations/"+org+"/projects"),Map.of("name","Plan")),201).path("id").asText();
    }
    private JsonNode dashboard(UUID actor, UUID org) throws Exception {
        return result(send(actor,get("/api/organizations/"+org+"/dashboard"),null),200);
    }
    private RedisCache cache() { return (RedisCache) Objects.requireNonNull(manager.getCache("dashboard")); }

    @Test void dashboardMissHitAndIsolationWithFreshPostgresAuthorization() throws Exception {
        UUID owner=user(), member=user(), outsider=user(), org=org(owner), other=org(outsider);
        db.update("insert into organization_members(organization_id,user_id,role) values (?,?,'MEMBER')",org,member);
        String project=project(owner,org);
        result(send(owner,post(project+"/tasks"),Map.of("title","Private assignment","assigneeId",member,
                "dueDate","2000-01-01","priority","HIGH")),201);
        long misses=cache().getStatistics().getMisses();
        var first=dashboard(owner,org);
        assertThat(cache().getStatistics().getMisses()).isEqualTo(misses+1);
        assertThat(first.at("/statistics/overdue").asInt()).isOne();
        assertThat(first.at("/statistics/byPriority/HIGH").asInt()).isOne();
        assertThat(first.path("myTasks")).isEmpty();
        long hits=cache().getStatistics().getHits();
        var second=dashboard(member,org);
        assertThat(cache().getStatistics().getHits()).isEqualTo(hits+1);
        assertThat(second.at("/myTasks/0/title").asText()).isEqualTo("Private assignment");
        String key="dashboard:"+org, value=redis.opsForValue().get(key);
        assertThat(value).contains("byStatus").doesNotContain("Private assignment","myTasks",member.toString());
        assertThat(redis.getExpire(key)).isBetween(1L,30L);
        // Even a misplaced entry must not return another tenant's statistics.
        redis.opsForValue().set("dashboard:"+other,value,Duration.ofSeconds(30));
        assertThat(dashboard(outsider,other).at("/statistics/byStatus/TODO").asInt()).isZero();
        db.update("delete from organization_members where organization_id=? and user_id=?",org,member);
        send(member,get("/api/organizations/"+org+"/dashboard"),null).andExpect(status().isNotFound());
        assertThat(redis.opsForValue().get(key)).isEqualTo(value);
    }

    @Test void changesEvictOnlyAfterCommitAndOnlyForTheOwningOrganization() throws Exception {
        UUID actor=user(), org=org(actor), other=org(actor);
        String key="dashboard:"+org;
        dashboard(actor,other);
        dashboard(actor,org);
        String project=project(actor,org);
        assertThat(redis.hasKey(key)).isFalse();
        dashboard(actor,org);
        send(actor,patch(project),Map.of("name","Renamed")).andExpect(status().isOk());
        assertThat(redis.hasKey(key)).isFalse();
        dashboard(actor,org);
        String task="/api/tasks/"+result(send(actor,post(project+"/tasks"),Map.of("title","New")),201).path("id").asText();
        assertThat(redis.hasKey(key)).isFalse();
        dashboard(actor,org);
        send(actor,patch(task),Map.of("priority","URGENT","version",0)).andExpect(status().isOk());
        assertThat(redis.hasKey(key)).isFalse();
        assertThat(dashboard(actor,org).at("/statistics/byPriority/URGENT").asInt()).isOne();
        send(actor,post(task+"/move"),Map.of("status","DONE","position",1,"version",1)).andExpect(status().isOk());
        assertThat(redis.hasKey(key)).isFalse();
        assertThat(dashboard(actor,org).at("/statistics/byStatus/DONE").asInt()).isOne();
        String before=redis.opsForValue().get(key);
        transactions.executeWithoutResult(tx -> {
            dashboards.changed(org);
            assertThat(redis.opsForValue().get(key)).isEqualTo(before);
            tx.setRollbackOnly();
        });
        assertThat(redis.opsForValue().get(key)).isEqualTo(before);
        send(actor,delete(task),null).andExpect(status().isNoContent());
        assertThat(redis.hasKey(key)).isFalse();
        assertThat(dashboard(actor,org).at("/statistics/byStatus/DONE").asInt()).isZero();
        send(actor,delete(project),null).andExpect(status().isNoContent());
        assertThat(redis.hasKey(key)).isFalse();
        assertThat(redis.hasKey("dashboard:"+other)).isTrue();
    }

    private ResultActions loginAttempt(String ip) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType("application/json").content("{}")
                .with(req -> { req.setRemoteAddr(ip); return req; }));
    }
    @Test void independentLimitersShareTheExpiringRedisBudget() throws Exception {
        String ip="192.0.2.73";
        var otherProcess=new AuthRateLimiter(redis);
        for (int i=0;i<4;i++) loginAttempt(ip).andExpect(status().isBadRequest());
        for (int i=0;i<6;i++) otherProcess.check("login-ip",ip);
        loginAttempt(ip).andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After","60"));
        var keys=redis.keys("rate:login-ip:*");
        assertThat(keys).anySatisfy(key -> {
            assertThat(redis.opsForValue().get(key)).isEqualTo("11");
            assertThat(redis.getExpire(key)).isBetween(1L,60L);
            assertThat(key).doesNotContain(ip);
        });
    }

    @Test void stoppedRedisFallsBackAndRecoveryRejectsAnOldSnapshot() throws Exception {
        UUID actor=user(), org=org(actor);
        String project=project(actor,org), key="dashboard:"+org;
        dashboard(actor,org);
        String stale=redis.opsForValue().get(key);
        String email = UUID.randomUUID() + "@example.test";
        String password = "Demo-fixture-pass";
        mvc.perform(post("/api/auth/register").with(req -> { req.setRemoteAddr("198.51.100.70"); return req; }).contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("name","Tester","email",email,"password",password))))
                .andExpect(status().isCreated());
        assertThat(server.execInContainer("redis-cli","SHUTDOWN","SAVE").getExitCode()).isZero();
        try {
            assertThat(server.execInContainer("redis-cli","PING").getExitCode()).isNotZero();
            mvc.perform(post("/api/auth/login").with(req -> { req.setRemoteAddr("198.51.100.70"); return req; }).contentType("application/json")
                    .content(json.writeValueAsBytes(Map.of("email",email,"password",password))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty());
            result(send(actor,post(project+"/tasks"),Map.of("title","During outage")),201);
            assertThat(dashboard(actor,org).at("/statistics/byStatus/TODO").asInt()).isOne();
            send(user(),get("/api/organizations/"+org+"/dashboard"),null).andExpect(status().isNotFound());
            for (int i=0;i<10;i++) loginAttempt("192.0.2.74").andExpect(status().isBadRequest());
            loginAttempt("192.0.2.74").andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After","60"));
        } finally {
            assertThat(server.execInContainer("redis-server","--daemonize","yes").getExitCode()).isZero();
            Awaitility.await().atMost(Duration.ofSeconds(15)).ignoreExceptions().until(() -> redis.hasKey(key) != null);
        }
        // Replay a delayed pre-commit fill independently of elapsed TTL or Redis persistence.
        redis.opsForValue().set(key,stale,Duration.ofSeconds(30));
        assertThat(dashboard(actor,org).at("/statistics/byStatus/TODO").asInt()).isOne();
        assertThat(redis.opsForValue().get(key)).isNotEqualTo(stale);
        loginAttempt("192.0.2.74").andExpect(status().isTooManyRequests());
        String freshIp = "192.0.2.75";
        String hash = HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(freshIp.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        loginAttempt(freshIp).andExpect(status().isBadRequest());
        assertThat(redis.opsForValue().get("rate:login-ip:" + hash)).isEqualTo("1");
    }
}
