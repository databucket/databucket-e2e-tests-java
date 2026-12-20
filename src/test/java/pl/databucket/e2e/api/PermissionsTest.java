package pl.databucket.e2e.api;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import pl.databucket.e2e.model.AccessTree;
import pl.databucket.e2e.support.Api;
import pl.databucket.e2e.support.ApiResponse;
import pl.databucket.e2e.support.ApiSuite;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.DatabucketIcons;
import pl.databucket.e2e.support.Role;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UserKey;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.databucket.e2e.api.McpServerTest.callTool;
import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.Json.arr;
import static pl.databucket.e2e.support.Json.obj;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.UserKey.AGENT;
import static pl.databucket.e2e.support.UserKey.MEMBER;
import static pl.databucket.e2e.support.UserKey.ROBOT;
import static pl.databucket.e2e.support.Verify.verifyAll;

/**
 * Who may do what: every endpoint of the API (and the MCP tools with a role of their own) called by each role of the
 * project, and who sees which bucket, group and view by role, team and chosen users.
 */
@ApiSuite
@Area(Area.ACCESS)
@DisplayName("Permissions of the roles")
class PermissionsTest {

    private static final String DATA = "data";
    private static final AtomicInteger SEQ = new AtomicInteger();

    private static final Set<UserKey> ALL = EnumSet.allOf(UserKey.class);
    private static final Set<UserKey> ROBOT_UP = EnumSet.of(ADMIN, MEMBER, ROBOT);
    private static final Set<UserKey> WEB = EnumSet.of(ADMIN, MEMBER);
    private static final Set<UserKey> ADMIN_ONLY = EnumSet.of(ADMIN);
    private static final Set<UserKey> NOBODY = EnumSet.noneOf(UserKey.class);

    /** One call of the API: who may make it and how (the call prepares what it needs as the admin, quietly). */
    record Endpoint(String name, Set<UserKey> allowed, BiFunction<TestProject, Api, ApiResponse> call) {
        @Override
        public String toString() {
            return name;
        }
    }

    private static String unique(String prefix) {
        return prefix + "-" + SEQ.incrementAndGet();
    }

    private static Api admin(TestProject project) {
        return project.quietly(ADMIN);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> created(TestProject project, String path, Map<String, Object> body) {
        return new LinkedHashMap<>(admin(project).post(path, call().body(body).expect(201)).as(Map.class));
    }

    // the API tokens of the member (Settings > Users > API tokens)
    private static String tokensPath(TestProject project) {
        long memberId = admin(project).settings().users().list().stream()
                .filter(u -> u.username.equals(project.user(MEMBER).username())).findFirst().orElseThrow().id;
        return "/api/users/" + memberId + "/api-tokens";
    }

    private static Object id(Map<String, Object> item) {
        return item.get("id");
    }

    private static long rowId(TestProject project) {
        return admin(project).post("/api/bucket/" + DATA, call().body(obj("properties", obj("login", unique("user"))))
                .expect(201)).<Number>path("id").longValue();
    }

    private static long dataBucketId(TestProject project) {
        return admin(project).settings().buckets().list().stream().filter(b -> b.name.equals(DATA)).findFirst()
                .orElseThrow().id;
    }

    private static Object byId(long id) {
        return obj("rules", arr(arr("id", "==", id)));
    }

    // ---------------------------------------------------------------- bodies of the settings

    private static Map<String, Object> columnsBody() {
        return obj("name", unique("columns"), "configuration", obj("properties", arr(), "columns", arr(obj(
                "uuid", "uuid_data_id", "enabled", true, "sorting", true, "filtering", true, "editable", "never"))));
    }

    private static Map<String, Object> taskBody(TestProject project, Map<String, Object> actions) {
        return obj("name", unique("task"), "bucketsIds", arr(dataBucketId(project)),
                "configuration", obj("properties", arr(), "actions", actions));
    }

    private static Map<String, Object> jobBody(TestProject project, String keyword) {
        Object taskId = id(created(project, "/api/tasks", taskBody(project, obj("type", "modify", "setReserved", true, "reserved", false))));
        return obj("name", unique("job"), "taskId", taskId, "bucketId", dataBucketId(project), "cron", "",
                "keyword", keyword, "timeZone", "UTC", "enabled", true, "rules", arr(arr("id", ">", 0)));
    }

    /** The four calls of a settings list: list (by who may read it), create, change and remove (ADMIN). */
    private static Stream<Endpoint> settings(String path, Set<UserKey> readers,
                                             Function<TestProject, Map<String, Object>> body) {
        return Stream.of(
                new Endpoint("GET " + path, readers, (p, api) -> api.get(path)),
                new Endpoint("POST " + path, ADMIN_ONLY, (p, api) -> api.post(path, call().body(body.apply(p)))),
                new Endpoint("PUT " + path, ADMIN_ONLY, (p, api) -> {
                    Map<String, Object> item = created(p, path, body.apply(p));
                    item.put("description", "changed");
                    return api.put(path, call().body(item));
                }),
                new Endpoint("DELETE " + path + "/{id}", ADMIN_ONLY,
                        (p, api) -> api.delete(path + "/" + id(created(p, path, body.apply(p))))));
    }

    static Stream<Endpoint> endpoints() {
        List<Stream<Endpoint>> all = new ArrayList<>();

        // settings of the project
        all.add(settings("/api/buckets", ADMIN_ONLY, p -> obj("name", unique("bucket"), "icon", obj("name", "storage"),
                "history", false, "protectedData", false, "roleId", Role.AGENT.id)));
        all.add(settings("/api/classes", ALL, p -> obj("name", unique("class"))));
        all.add(settings("/api/columns", ADMIN_ONLY, p -> columnsBody()));
        all.add(settings("/api/enums", ALL, p -> obj("name", unique("enum"), "items", arr(obj("value", "a", "text", "A")))));
        all.add(settings("/api/filters", ALL, p -> obj("name", unique("filter"), "configuration", obj(
                "properties", arr(obj("path", "$.login", "title", "Login", "type", "string", "uuid", "u-login")),
                "logic", obj("==", arr(obj("var", "$.login"), "x"))))));
        all.add(settings("/api/groups", ADMIN_ONLY, p -> obj("name", unique("group"), "shortName", "GRP",
                "roleId", Role.MEMBER.id)));
        all.add(settings("/api/svg", ALL, p -> obj("name", unique("icon"), "structure", DatabucketIcons.OUTLINED)));
        all.add(settings("/api/tags", ALL, p -> obj("name", unique("tag"))));
        all.add(settings("/api/tasks", ALL, p -> taskBody(p, obj("type", "modify", "setReserved", true, "reserved", false))));
        all.add(settings("/api/teams", ADMIN_ONLY, p -> obj("name", unique("team"))));
        all.add(settings("/api/views", ADMIN_ONLY, p -> obj("name", unique("view"),
                "columnsId", id(created(p, "/api/columns", columnsBody())), "roleId", Role.MEMBER.id,
                "featuresIds", arr(1), "sort", "desc(id)")));

        // jobs
        all.add(settings("/api/task-schedules", ADMIN_ONLY, p -> jobBody(p, "")));
        all.add(Stream.of(
                new Endpoint("GET /api/task-schedules/{id}/runs", ADMIN_ONLY,
                        (p, api) -> api.get("/api/task-schedules/" + id(created(p, "/api/task-schedules", jobBody(p, ""))) + "/runs")),
                new Endpoint("POST /api/task-schedules/{id}/run", ADMIN_ONLY,
                        (p, api) -> api.post("/api/task-schedules/" + id(created(p, "/api/task-schedules", jobBody(p, ""))) + "/run",
                                call())),
                new Endpoint("POST /api/task-schedules/run (keyword)", ROBOT_UP, (p, api) -> {
                    created(p, "/api/task-schedules", jobBody(p, "permissions"));
                    return api.post("/api/task-schedules/run?preview=true", call().body(obj("keyword", "permissions")));
                })));

        // users, roles, the session of the web application, the overview, the activity
        all.add(Stream.of(
                new Endpoint("GET /api/users", WEB, (p, api) -> api.get("/api/users")),
                new Endpoint("PUT /api/users", ADMIN_ONLY, (p, api) -> api.put("/api/users",
                        call().body(obj("username", p.user(MEMBER).username(), "teamsIds", arr())))),
                new Endpoint("POST /api/users/change-project", WEB,
                        (p, api) -> api.post("/api/users/change-project", call().body(obj("projectId", p.id())))),
                new Endpoint("GET /api/users/api-tokens/config", ADMIN_ONLY, (p, api) -> api.get("/api/users/api-tokens/config")),
                new Endpoint("GET /api/users/{id}/api-tokens", ADMIN_ONLY, (p, api) -> api.get(tokensPath(p))),
                new Endpoint("POST /api/users/{id}/api-tokens", ADMIN_ONLY,
                        (p, api) -> api.post(tokensPath(p), call().body(obj("name", unique("token"), "days", 30)))),
                new Endpoint("DELETE /api/users/{id}/api-tokens/{tokenId}", ADMIN_ONLY,
                        (p, api) -> api.delete(tokensPath(p) + "/" + id(created(p, tokensPath(p), obj("name", unique("token"), "days", 30))))),
                new Endpoint("GET /api/roles", WEB, (p, api) -> api.get("/api/roles")),
                new Endpoint("GET /api/session/access-tree", WEB, (p, api) -> api.get("/api/session/access-tree")),
                new Endpoint("GET /api/session/projects", WEB, (p, api) -> api.get("/api/session/projects")),
                new Endpoint("GET /api/session/columns/{ids}", WEB,
                        (p, api) -> api.get("/api/session/columns/" + id(created(p, "/api/columns", columnsBody())))),
                new Endpoint("GET /api/session/filters/{ids}", WEB, (p, api) -> api.get("/api/session/filters/0")),
                new Endpoint("GET /api/session/tasks/{ids}", WEB, (p, api) -> api.get("/api/session/tasks/0")),
                new Endpoint("GET /api/overview", WEB, (p, api) -> api.get("/api/overview")),
                new Endpoint("DELETE /api/overview/bucket/{bucket}/history", ADMIN_ONLY,
                        (p, api) -> api.delete("/api/overview/bucket/" + DATA + "/history")),
                new Endpoint("GET /api/activity", ADMIN_ONLY, (p, api) -> api.get("/api/activity")),
                new Endpoint("GET /api/activity/export", ADMIN_ONLY, (p, api) -> api.get("/api/activity/export")),
                new Endpoint("GET /api/activity/facets", ADMIN_ONLY, (p, api) -> api.get("/api/activity/facets"))));

        // the management of all projects: SUPER only
        all.add(Stream.of(
                new Endpoint("GET /api/manage/projects", NOBODY, (p, api) -> api.get("/api/manage/projects")),
                new Endpoint("GET /api/manage/users", NOBODY, (p, api) -> api.get("/api/manage/users")),
                new Endpoint("GET /api/manage/audit", NOBODY, (p, api) -> api.get("/api/manage/audit")),
                new Endpoint("GET /api/manage/projects/datasets", NOBODY, (p, api) -> api.get("/api/manage/projects/datasets"))));

        // the data of a bucket every role may use
        String data = "/api/bucket/" + DATA;
        all.add(Stream.of(
                new Endpoint("POST " + data, ALL, (p, api) -> api.post(data, call().body(obj("properties", obj("login", "a"))))),
                new Endpoint("POST " + data + "/multi", ALL,
                        (p, api) -> api.post(data + "/multi", call().body(arr(obj("properties", obj("login", "b")))))),
                new Endpoint("POST " + data + "/generate", ALL, (p, api) -> api.post(data + "/generate",
                        call().body(obj("count", 1, "fields", obj("$.login", "gen-{n}"))))),
                new Endpoint("POST " + data + "/generate?preview=true", ALL, (p, api) -> api.post(data + "/generate?preview=true",
                        call().body(obj("count", 1, "fields", obj("$.login", "gen-{n}"))))),
                new Endpoint("POST " + data + "/get", ALL, (p, api) -> api.post(data + "/get", call().body(obj()))),
                new Endpoint("GET " + data + "/{ids}", ALL, (p, api) -> api.get(data + "/" + rowId(p))),
                new Endpoint("PATCH " + data + "/{ids}", ALL, (p, api) -> api.patch(data + "/" + rowId(p),
                        call().body(obj("propertiesToSet", obj("$.login", "changed"))))),
                new Endpoint("PATCH " + data + " (rules)", ALL, (p, api) -> api.patch(data,
                        call().body(obj("propertiesToSet", obj("$.login", "changed"), "rules", arr(arr("id", "==", rowId(p))))))),
                new Endpoint("PUT " + data + "/{ids}", ALL, (p, api) -> api.put(data + "/" + rowId(p),
                        call().body(obj("propertiesToSet", obj("$.login", "changed"))))),
                new Endpoint("PUT " + data + " (rules)", ALL, (p, api) -> api.put(data,
                        call().body(obj("propertiesToSet", obj("$.login", "changed"), "rules", arr(arr("id", "==", rowId(p))))))),
                new Endpoint("POST " + data + "/reserve", ALL, (p, api) -> {
                    long id = rowId(p);
                    return api.post(data + "/reserve", call().body(byId(id)));
                }),
                new Endpoint("DELETE " + data + "/{ids}", ROBOT_UP, (p, api) -> api.delete(data + "/" + rowId(p))),
                new Endpoint("DELETE " + data + " (rules)", ROBOT_UP, (p, api) -> api.delete(data, call().body(byId(rowId(p))))),
                new Endpoint("GET " + data + "/{id}/history", ALL, (p, api) -> api.get(data + "/" + rowId(p) + "/history")),
                new Endpoint("GET " + data + "/{id}/history/{ids}", ALL, (p, api) -> {
                    long id = rowId(p);
                    Number entry = admin(p).get(data + "/" + id + "/history", call().expect(200)).path("[0].id");
                    return api.get(data + "/" + id + "/history/" + entry);
                }),
                new Endpoint("POST " + data + "/history/get", ALL, (p, api) -> api.post(data + "/history/get", call().body(obj()))),
                new Endpoint("DELETE " + data + "/{id}/history/clear", ROBOT_UP,
                        (p, api) -> api.delete(data + "/" + rowId(p) + "/history/clear")),
                new Endpoint("DELETE " + data + "/history/clear", ROBOT_UP,
                        (p, api) -> api.delete(data + "/history/clear", call().body(byId(rowId(p))))),
                new Endpoint("POST " + data + "/tasks/{id}/run (a changing task)", ALL, (p, api) -> {
                    Object taskId = id(created(p, "/api/tasks", taskBody(p, obj("type", "modify", "setReserved", true, "reserved", false))));
                    return api.post(data + "/tasks/" + taskId + "/run?preview=true", call().body(obj("rules", arr(arr("id", ">", 0)))));
                }),
                new Endpoint("POST " + data + "/tasks/{id}/run (a removing task)", ROBOT_UP, (p, api) -> {
                    Object taskId = id(created(p, "/api/tasks", taskBody(p, obj("type", "remove"))));
                    return api.post(data + "/tasks/" + taskId + "/run?preview=true", call().body(obj("rules", arr(arr("id", ">", 0)))));
                })));

        return all.stream().flatMap(s -> s);
    }

    @BeforeEach
    void bucket(TestProject project) {
        project.createBucket(DATA);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    @DisplayName("each role may call an endpoint or gets 403")
    void endpoint(Endpoint endpoint, TestProject project) {
        // the refused roles first: the calls of the allowed ones change the project
        List<UserKey> order = new ArrayList<>();
        Stream.of(UserKey.values()).filter(k -> !endpoint.allowed().contains(k)).forEach(order::add);
        Stream.of(UserKey.values()).filter(k -> endpoint.allowed().contains(k)).forEach(order::add);

        Map<UserKey, Integer> statuses = new LinkedHashMap<>();
        for (UserKey key : order)
            statuses.put(key, endpoint.call().apply(project, project.as(key)).status());

        verifyAll(v -> statuses.forEach((key, status) -> {
            if (endpoint.allowed().contains(key))
                v.check(key + ": allowed (2xx), was " + status, () -> assertThat(status).isBetween(200, 299));
            else
                v.that(key + ": status", status, 403);
        }));
    }

    @Nested
    @DisplayName("MCP tools with a role of their own")
    class Mcp {

        @Test
        @DisplayName("create_bucket: ADMIN only")
        void create_bucket(TestProject project) {
            verifyAll(v -> {
                for (UserKey key : UserKey.values()) {
                    boolean error = callTool(project.as(key), "create_bucket", obj("name", unique("mcp"),
                            "sample", obj("login", "x"))).isError();
                    v.that(key + ": refused", error, key != ADMIN);
                }
            });
        }

        @Test
        @DisplayName("delete_data: ROBOT and up")
        void delete_data(TestProject project) {
            verifyAll(v -> {
                for (UserKey key : UserKey.values()) {
                    boolean error = callTool(project.as(key), "delete_data", obj("bucket", DATA, "ids", arr(rowId(project))))
                            .isError();
                    v.that(key + ": refused", error, !ROBOT_UP.contains(key));
                }
            });
        }

        @Test
        @DisplayName("run_jobs: ROBOT and up")
        void run_jobs(TestProject project) {
            created(project, "/api/task-schedules", jobBody(project, "mcp-permissions"));
            verifyAll(v -> {
                for (UserKey key : UserKey.values()) {
                    boolean error = callTool(project.as(key), "run_jobs", obj("keyword", "mcp-permissions", "preview", true))
                            .isError();
                    v.that(key + ": refused", error, !ROBOT_UP.contains(key));
                }
            });
        }

        @Test
        @DisplayName("get_activity: ADMIN only")
        void get_activity(TestProject project) {
            verifyAll(v -> {
                for (UserKey key : UserKey.values()) {
                    boolean error = callTool(project.as(key), "get_activity", obj()).isError();
                    v.that(key + ": refused", error, key != ADMIN);
                }
            });
        }
    }

    @Nested
    @DisplayName("Who sees what")
    class Visibility {

        private long userId(TestProject project, UserKey key) {
            return admin(project).settings().users().list().stream()
                    .filter(u -> u.username.equals(project.user(key).username())).findFirst().orElseThrow().id;
        }

        private long team(TestProject project, UserKey... members) {
            List<Long> ids = Stream.of(members).map(k -> userId(project, k)).toList();
            return ((Number) id(created(project, "/api/teams", obj("name", unique("team"), "usersIds", ids)))).longValue();
        }

        private long bucket(TestProject project, String name, Map<String, Object> access) {
            Map<String, Object> body = obj("name", name, "icon", obj("name", "storage"), "history", false, "protectedData", false);
            body = new LinkedHashMap<>(body);
            body.putAll(access);
            return ((Number) id(created(project, "/api/buckets", body))).longValue();
        }

        private int dataStatus(TestProject project, UserKey key, String bucket) {
            return project.as(key).post("/api/bucket/" + bucket + "/get", call().body(obj())).status();
        }

        @ParameterizedTest(name = "a bucket for {0} and up")
        @EnumSource(value = Role.class, names = {"ADMIN", "MEMBER", "ROBOT", "AGENT"})
        @DisplayName("a bucket for a role is used by that role and the higher ones")
        void bucket_by_role(Role role, TestProject project) {
            bucket(project, "by-role", obj("roleId", role.id));

            verifyAll(v -> {
                for (UserKey key : UserKey.values()) {
                    boolean allowed = key.role.id <= role.id;
                    v.that(key + ": status", dataStatus(project, key, "by-role"), allowed ? 200 : 404);
                }
            });
        }

        @Test
        @DisplayName("a bucket for a team and a role in a group: only the team members of that role see it in the group")
        void team_bucket_in_a_group(TestProject project) {
            long team = team(project, MEMBER, AGENT);
            long notes = bucket(project, "qa-notes", obj("roleId", Role.MEMBER.id, "teamsIds", arr(team)));
            created(project, "/api/groups", obj("name", "Development", "shortName", "DEV", "roleId", Role.MEMBER.id,
                    "bucketsIds", arr(notes, dataBucketId(project))));

            AccessTree member = project.as(MEMBER).settings().accessTree();
            AccessTree adminTree = project.as(ADMIN).settings().accessTree();

            verifyAll(v -> v
                    .check("member: the bucket in the group", () -> assertThat(member.groups().get(0).bucketsIds()).contains(notes))
                    .check("member: the bucket listed", () -> assertThat(member.bucketNames()).contains("qa-notes"))
                    .check("admin outside the team: not in the group", () -> assertThat(adminTree.groups().get(0).bucketsIds())
                            .doesNotContain(notes))
                    .check("admin outside the team: not listed", () -> assertThat(adminTree.bucketNames()).doesNotContain("qa-notes"))
                    .that("admin outside the team: data status", dataStatus(project, ADMIN, "qa-notes"), 404)
                    .that("agent in the team, below the role: data status", dataStatus(project, AGENT, "qa-notes"), 404)
                    .that("member: data status", dataStatus(project, MEMBER, "qa-notes"), 200)
                    .check("admin: still in the settings", () -> assertThat(admin(project).settings().buckets().list())
                            .extracting(b -> b.name).contains("qa-notes")));
        }

        @Test
        @DisplayName("a bucket for a team without a role: every member of the team, whatever the role")
        void team_bucket_without_a_role(TestProject project) {
            long team = team(project, MEMBER, AGENT);
            bucket(project, "team-only", obj("teamsIds", arr(team)));

            verifyAll(v -> {
                for (UserKey key : UserKey.values())
                    v.that(key + ": status", dataStatus(project, key, "team-only"), key == MEMBER || key == AGENT ? 200 : 404);
            });
        }

        @Test
        @DisplayName("a group for a team is shown only to its members")
        void group_for_a_team(TestProject project) {
            long team = team(project, MEMBER);
            created(project, "/api/groups", obj("name", "Team group", "shortName", "TG", "teamsIds", arr(team),
                    "bucketsIds", arr(dataBucketId(project))));

            verifyAll(v -> v
                    .check("member", () -> assertThat(project.as(MEMBER).settings().accessTree().groupNames()).contains("Team group"))
                    .check("admin", () -> assertThat(project.as(ADMIN).settings().accessTree().groupNames())
                            .doesNotContain("Team group")));
        }

        @Test
        @DisplayName("a group given to chosen users is shown only to them")
        void group_for_users(TestProject project) {
            created(project, "/api/groups", obj("name", "Mine", "shortName", "MY", "usersIds", arr(userId(project, MEMBER)),
                    "bucketsIds", arr(dataBucketId(project))));

            verifyAll(v -> v
                    .check("member", () -> assertThat(project.as(MEMBER).settings().accessTree().groupNames()).contains("Mine"))
                    .check("admin", () -> assertThat(project.as(ADMIN).settings().accessTree().groupNames()).doesNotContain("Mine")));
        }

        @Test
        @DisplayName("a view for a team or for chosen users is shown only to them")
        void views_for_a_team_and_for_users(TestProject project) {
            long bucketId = dataBucketId(project);
            long team = team(project, MEMBER);
            Object columnsId = id(created(project, "/api/columns", columnsBody()));
            created(project, "/api/views", obj("name", "team view", "columnsId", columnsId, "bucketsIds", arr(bucketId),
                    "teamsIds", arr(team), "featuresIds", arr(1), "sort", "desc(id)"));
            created(project, "/api/views", obj("name", "admin view", "columnsId", columnsId, "bucketsIds", arr(bucketId),
                    "usersIds", arr(userId(project, ADMIN)), "featuresIds", arr(1), "sort", "desc(id)"));

            List<String> member = project.as(MEMBER).settings().accessTree().viewNames();
            List<String> adminViews = project.as(ADMIN).settings().accessTree().viewNames();
            verifyAll(v -> v
                    .check("member: the team view only", () -> assertThat(member).contains("team view").doesNotContain("admin view"))
                    .check("admin: the own view only", () -> assertThat(adminViews).contains("admin view").doesNotContain("team view")));
        }
    }
}
