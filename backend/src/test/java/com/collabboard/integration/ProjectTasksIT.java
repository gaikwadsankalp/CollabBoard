package com.collabboard.integration;

import com.collabboard.entity.Role;
import com.collabboard.security.JwtService;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
class ProjectTasksIT extends DatabaseIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate db;
    @Autowired JwtService jwt;

    private record Team(UUID id, UUID owner) {
        String collection() { return "/api/organizations/" + id + "/projects"; }
    }

    private UUID user() {
        return db.queryForObject("insert into users(name,email,password_hash) values ('Tester',?,'fixture') returning id",
                UUID.class, UUID.randomUUID()+"@example.test");
    }
    private ResultActions send(UUID actor, MockHttpServletRequestBuilder request, Object body) throws Exception {
        if (body != null) request.contentType("application/json").content(mapper.writeValueAsBytes(body));
        return mvc.perform(request.header("Authorization","Bearer "+jwt.issue(actor)));
    }
    private JsonNode body(ResultActions res, int expected) throws Exception {
        return mapper.readTree(res.andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray());
    }
    private Team team() throws Exception {
        UUID owner=user();
        var org=body(send(owner,post("/api/organizations"),Map.of("name","Team")),201);
        return new Team(UUID.fromString(org.get("id").asText()),owner);
    }
    private UUID join(Team team, Role role) {
        UUID actor=user();
        db.update("insert into organization_members(organization_id,user_id,role) values (?,?,?)",team.id,actor,role.name());
        return actor;
    }
    private String project(Team team, String name) throws Exception {
        var res=body(send(team.owner,post(team.collection()),Map.of("name",name)),201);
        return "/api/projects/"+res.get("id").asText();
    }
    private String task(UUID actor, String project, Map<String,?> data) throws Exception {
        return "/api/tasks/"+body(send(actor,post(project+"/tasks"),data),201).get("id").asText();
    }

    @ParameterizedTest @EnumSource(Role.class)
    void projectPermissionsAndCrud(Role role) throws Exception {
        var team=team(); var actor=role==Role.OWNER ? team.owner : join(team,role);
        String path=project(team,"First");
        boolean manager=role!=Role.MEMBER;
        var create=send(actor,post(team.collection()),Map.of("name","Second","description","Context"));
        create.andExpect(status().is(manager?201:403));
        if (manager) {
            var result=body(create,201);
            create.andExpect(header().string("Location","/api/projects/"+result.get("id").asText()));
            assertThat(result.get("createdBy").asText()).isEqualTo(actor.toString());
        }
        send(actor,get(team.collection()),null).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(manager?2:1));
        send(actor,get(path),null).andExpect(status().isOk()).andExpect(jsonPath("$.organizationId").value(team.id.toString()));
        send(actor,patch(path),Map.of("name","Renamed")).andExpect(status().is(manager?200:403));
        send(actor,get(path),null).andExpect(jsonPath("$.name").value(manager?"Renamed":"First"));
        send(actor,delete(path),null).andExpect(status().is(manager?204:403));
        send(actor,get(path),null).andExpect(status().is(manager?404:200));
    }

    @Test void uniquenessIsCaseInsensitiveOrgScopedAndAtomic() throws Exception {
        Team a=team(), b=team();
        String first=project(a,"Design"), second=project(a,"Beta");
        project(b,"DESIGN");
        send(a.owner,post(a.collection()),Map.of("name","design")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROJECT_NAME_EXISTS"));
        send(a.owner,patch(second),Map.of("name","Design","description","Must roll back")).andExpect(status().isConflict());
        send(a.owner,get(second),null).andExpect(jsonPath("$.name").value("Beta")).andExpect(jsonPath("$.description").isEmpty());
        send(a.owner,patch(first),Map.of("name","DESIGN")).andExpect(status().isOk());
        var start=new CountDownLatch(1);
        var ready=new CountDownLatch(2);
        Callable<Integer> create=() -> {
            ready.countDown();
            if (!start.await(10,TimeUnit.SECONDS)) throw new TimeoutException();
            return send(a.owner,post(a.collection()),Map.of("name","Concurrent")).andReturn().getResponse().getStatus();
        };
        try (var pool=Executors.newFixedThreadPool(2)) {
            var x=pool.submit(create); var y=pool.submit(create);
            assertThat(ready.await(10,TimeUnit.SECONDS)).isTrue(); start.countDown();
            assertThat(List.of(x.get(15,TimeUnit.SECONDS),y.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,409);
        }
    }

    @Test void invalidInputMissingAndForeignProjects() throws Exception {
        Team a=team(), b=team(); String foreign=project(b,"Other");
        for (String name : List.of("", "  ", "a".repeat(101)))
            send(a.owner,post(a.collection()),Map.of("name",name)).andExpect(status().isBadRequest());
        send(a.owner,post(a.collection()),Map.of("name",123)).andExpect(status().isBadRequest());
        send(a.owner,post(a.collection()),Map.of("description","Missing name")).andExpect(status().isBadRequest());
        send(a.owner,post(a.collection()),Map.of("name","Override","organizationId",b.id)).andExpect(status().isBadRequest());
        String path=project(a,"Mine");
        for (var patch : List.of(Map.of(),Map.of("organizationId",b.id),Map.of("createdBy",b.owner),Map.of("name","  "),Map.of("name","x".repeat(101))))
            send(a.owner,patch(path),patch).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
        send(a.owner,patch(path),Map.of("description","Notes")).andExpect(jsonPath("$.name").value("Mine"));
        send(a.owner,patch(path),Collections.singletonMap("description",null)).andExpect(status().isOk()).andExpect(jsonPath("$.description").isEmpty());
        for (String id : List.of(foreign,"/api/projects/"+UUID.randomUUID())) {
            send(a.owner,get(id),null).andExpect(status().isNotFound());
            send(a.owner,patch(id),Map.of("name","Other")).andExpect(status().isNotFound());
            send(a.owner,delete(id),null).andExpect(status().isNotFound());
        }
        send(a.owner,post(b.collection()),Map.of("name","Denied")).andExpect(status().isNotFound());
        send(a.owner,get(b.collection()),null).andExpect(status().isNotFound());
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        send(b.owner,get(foreign),null).andExpect(jsonPath("$.name").value("Other"));
    }

    @Test void projectPaginationAndWhitelistedSort() throws Exception {
        Team t=team();
        for (String s:List.of("Gamma","Alpha","Beta")) project(t,s);
        var result=body(send(t.owner,get(t.collection()).param("sort","name,asc").param("page","1").param("size","1"),null),200);
        assertThat(result.at("/content/0/name").asText()).isEqualTo("Beta");
        assertThat(result.get("page").asInt()).isOne();
        assertThat(result.get("size").asInt()).isOne();
        assertThat(result.get("totalPages").asInt()).isEqualTo(3);
        send(t.owner,get(t.collection()).param("sort","name,desc"),null).andExpect(jsonPath("$.content[0].name").value("Gamma"));
        for (var spec:List.of("page=-1","size=0","size=101","sort=organization,asc","sort=name,xyz","sort=name","page=invalid"))
            send(t.owner,get(t.collection()+"?"+spec),null).andExpect(status().isBadRequest());
        send(t.owner,get(t.collection()).param("page","8"),null).andExpect(jsonPath("$.content").isEmpty());
    }

    @Test void updatePreservesChildrenAndDeletionCascadesOnlySelectedProject() throws Exception {
        Team t=team(); String p=project(t,"Delete"), keep=project(t,"Keep");
        String task=task(t.owner,p,Map.of("title","Child"));
        String survivor=task(t.owner,keep,Map.of("title","Survivor"));
        UUID tid=UUID.fromString(task.substring("/api/tasks/".length()));
        UUID pid=UUID.fromString(p.substring("/api/projects/".length()));
        db.update("insert into comments(task_id,author_id,content) values (?,?,'Comment')",tid,t.owner);
        db.update("insert into task_history(organization_id,project_id,task_id,task_title,actor_id,action) values (?,?,?,'Child',?,'TASK_CREATED')",
                t.id,pid,tid,t.owner);
        send(t.owner,patch(p),Map.of("name","Updated")).andExpect(status().isOk());
        send(t.owner,get(task),null).andExpect(jsonPath("$.projectId").value(pid.toString()));
        assertThat(db.queryForObject("select count(*) from task_history where project_id=?",Integer.class,pid)).isOne();
        assertThat(db.queryForObject("select count(*) from comments where task_id=?",Integer.class,tid)).isOne();
        send(t.owner,delete(p),null).andExpect(status().isNoContent());
        send(t.owner,get(task),null).andExpect(status().isNotFound());
        assertThat(db.queryForObject("select count(*) from task_history where project_id=?",Integer.class,pid)).isZero();
        assertThat(db.queryForObject("select count(*) from comments where task_id=?",Integer.class,tid)).isZero();
        send(t.owner,get(survivor),null).andExpect(status().isOk());
    }

    @Test void tasksEnforceMembershipCreatorAndAssigneeRules() throws Exception {
        Team t=team(), other=team(); UUID author=join(t,Role.MEMBER), assigned=join(t,Role.MEMBER), unrelated=join(t,Role.MEMBER), admin=join(t,Role.ADMIN);
        String p=project(t,"Tasks");
        String task=task(author,p,Map.of("title","Plan","assigneeId",assigned));
        send(unrelated,get(task),null).andExpect(status().isOk());
        send(unrelated,patch(task),Map.of("title","Denied")).andExpect(status().isForbidden());
        send(assigned,patch(task),Map.of("title","Assigned edit","status","IN_REVIEW","version",0)).andExpect(status().isOk());
        send(assigned,delete(task),null).andExpect(status().isForbidden());
        send(author,patch(task),Map.of("assigneeId",other.owner,"title","Roll back","version",1)).andExpect(status().isBadRequest());
        send(author,get(task),null).andExpect(jsonPath("$.title").value("Assigned edit"));
        send(admin,patch(task),Map.of("dueDate","2026-12-12","priority","URGENT","version",1)).andExpect(status().isOk());
        var unassign = mapper.createObjectNode().putNull("assigneeId").put("version",2);
        send(author,patch(task),unassign).andExpect(status().isOk()).andExpect(jsonPath("$.assigneeId").isEmpty());
        send(other.owner,get(p+"/board"),null).andExpect(status().isNotFound());
        send(other.owner,post(p+"/tasks"),Map.of("title","Forbidden")).andExpect(status().isNotFound());
        send(other.owner,delete(task),null).andExpect(status().isNotFound());
        send(author,patch(task),Map.of("projectId",UUID.randomUUID())).andExpect(status().isBadRequest());
        send(author,patch(task),Map.of("status","INVALID","version",3)).andExpect(status().isBadRequest());
        send(admin,post(p+"/tasks"),Map.of("title","  ")).andExpect(status().isBadRequest());
        send(author,delete(task),null).andExpect(status().isNoContent());
    }

    private List<MvcResult> race(Callable<ResultActions> first, Callable<ResultActions> second,
                                 Runnable afterStart) throws Exception {
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var responses = new ArrayList<Future<MvcResult>>();
            for (var request : List.of(first, second)) {
                responses.add(pool.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) throw new TimeoutException();
                    return request.call().andReturn();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            afterStart.run();
            return List.of(responses.get(0).get(15, TimeUnit.SECONDS), responses.get(1).get(15, TimeUnit.SECONDS));
        }
    }

    @Test void concurrentEditorsGetOneWinnerAndItsCommittedState() throws Exception {
        var team = team();
        var admin = join(team, Role.ADMIN);
        var project = project(team, "Concurrency");
        var path = task(team.owner, project, Map.of("title", "Initial"));
        List<MvcResult> results;
        // Hold the target row until both HTTP workers are executing their conditional UPDATE.
        // This forces a Hibernate flush collision even on a single-core test runner.
        try (var blocker = Objects.requireNonNull(db.getDataSource()).getConnection()) {
            blocker.setAutoCommit(false);
            try (var lock = blocker.prepareStatement("select id from tasks where id=? for update")) {
                lock.setObject(1, UUID.fromString(path.substring("/api/tasks/".length())));
                lock.executeQuery().close();
            }
            results = race(() -> send(admin, patch(path), Map.of("title", "Admin edit", "version", 0)),
                    () -> send(team.owner, patch(path), Map.of("title", "Owner edit", "version", 0)), () -> {
                        try {
                            org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(8)).until(() ->
                                db.queryForObject("select count(*) from pg_stat_activity where wait_event_type='Lock' and query ilike 'update tasks %'",
                                        Integer.class) == 2);
                        } finally {
                            try { blocker.rollback(); }
                            catch (java.sql.SQLException ex) { throw new IllegalStateException(ex); }
                        }
                    });
        }
        assertThat(results).extracting(r -> r.getResponse().getStatus()).containsExactlyInAnyOrder(200,409);
        var stored = body(send(admin, get(path), null), 200);
        assertThat(stored.path("version").asInt()).isOne();
        for (int i = 0; i < results.size(); i++) {
            var response = results.get(i).getResponse();
            var json = mapper.readTree(response.getContentAsByteArray());
            if (response.getStatus() == 200) {
                assertThat(json.path("title").asText()).isEqualTo(i == 0 ? "Admin edit" : "Owner edit");
                assertThat(json).isEqualTo(stored);
            } else {
                assertThat(json.path("code").asText()).isEqualTo("STALE_VERSION");
                assertThat(json.path("currentTask")).isEqualTo(stored);
            }
        }
        assertThat(db.queryForObject("select title from tasks where id=?", String.class,
                UUID.fromString(stored.path("id").asText()))).isEqualTo(stored.path("title").asText());
        var other = task(admin, project, Map.of("title","Independent"));
        var separate = race(() -> send(admin, patch(path), Map.of("title","Next", "version",1)),
                () -> send(team.owner, patch(other), Map.of("title","Independent edit","version",0)), () -> {});
        assertThat(separate).extracting(r -> r.getResponse().getStatus()).containsExactly(200,200);
        send(admin,get(path),null).andExpect(jsonPath("$.version").value(2));
        send(admin,get(other),null).andExpect(jsonPath("$.version").value(1));
    }

    @Test void movesValidateVersionAndPositionAndShareEditConflictContract() throws Exception {
        var team = team();
        var path = task(team.owner, project(team,"Moves"), Map.of("title","Task"));
        String move = path + "/move";
        send(team.owner,patch(path),Map.of("title","Unversioned")).andExpect(status().isBadRequest());
        for (Object version : List.of("0", -1, 1.5)) {
            send(team.owner,patch(path),Map.of("title","Invalid","version",version)).andExpect(status().isBadRequest());
        }
        send(team.owner,post(move),Map.of("status","DONE","position",1)).andExpect(status().isBadRequest());
        send(team.owner,post(move),Map.of("status","DONE","position","NaN","version",0)).andExpect(status().isBadRequest());
        var input = Map.of("status","DONE","position",0.5,"version",0);
        send(join(team, Role.MEMBER),post(move),input).andExpect(status().isForbidden());
        send(team().owner,post(move),input).andExpect(status().isNotFound());
        send(team.owner,post(move),input).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.status").value("DONE")).andExpect(jsonPath("$.position").value(0.5));
        send(team.owner,post(move),input).andExpect(status().isConflict()).andExpect(jsonPath("$.currentTask.version").value(1));
        send(team.owner,patch(path),Map.of("title","Old","version",0)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.currentTask.status").value("DONE"));
        send(team.owner,patch(path),Map.of("title","Task","version",1)).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
    }

    @Test void databaseUnassignmentInvalidatesAnOpenEditor() throws Exception {
        var team = team();
        var member = join(team, Role.MEMBER);
        var path = task(team.owner, project(team,"Membership"), Map.of("title","Assigned","assigneeId",member));
        db.update("delete from organization_members where organization_id=? and user_id=?",team.id,member);
        send(team.owner,patch(path),Map.of("title","Stale","version",0)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.currentTask.assigneeId").isEmpty()).andExpect(jsonPath("$.currentTask.version").value(1));
    }

    @Test void boardAndTaskQueriesAreOrderedBoundedAndScoped() throws Exception {
        Team t=team(), other=team(); String p=project(t,"Board"); UUID member=join(t,Role.MEMBER);
        task(t.owner,p,Map.of("title","Alpha %","status","DONE","assigneeId",member,"priority","HIGH"));
        task(t.owner,p,Map.of("title","Beta","priority","LOW"));
        String collection=p+"/tasks";
        send(member,get(collection).param("q","PHA %").param("status","DONE").param("priority","HIGH").param("assigneeId",member.toString()),null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.content[0].title").value("Alpha %"));
        send(member,get(collection).param("q","no match"),null).andExpect(jsonPath("$.content").isEmpty());
        send(member,get(collection).param("sort","title,asc").param("size","1").param("page","1"),null)
                .andExpect(jsonPath("$.content[0].title").value("Beta")).andExpect(jsonPath("$.totalPages").value(2));
        send(member,get(collection).param("assigneeId",other.owner.toString()),null).andExpect(status().isBadRequest());
        send(member,get(collection).param("sort","organization.id,asc"),null).andExpect(status().isBadRequest());
        UUID pid=UUID.fromString(p.substring("/api/projects/".length()));
        db.update("""
                insert into tasks(organization_id,project_id,created_by,title,status,priority,position)
                select ?,?,?, 'More','TODO','MEDIUM',n from generate_series(2,52) n
                """,t.id,pid,t.owner);
        var board=body(send(member,get(p+"/board"),null),200);
        assertThat(board.at("/TODO/content")).hasSize(50);
        assertThat(board.at("/TODO/totalElements").asInt()).isEqualTo(52);
        assertThat(board.at("/TODO/content/0/title").asText()).isEqualTo("Beta");
        assertThat(board.at("/DONE/content/0/title").asText()).isEqualTo("Alpha %");
        assertThat(board.at("/IN_PROGRESS/content")).isEmpty();
        assertThat(board.at("/IN_REVIEW/content")).isEmpty();
    }
}
