package pl.databucket.e2e.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.client.Search;
import pl.databucket.e2e.model.ManagedUser;
import pl.databucket.e2e.support.Api;
import pl.databucket.e2e.support.ApiResponse;
import pl.databucket.e2e.support.ApiSuite;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UserKey;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.Json.obj;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.UserKey.AGENT;
import static pl.databucket.e2e.support.UserKey.MEMBER;
import static pl.databucket.e2e.support.UserKey.ROBOT;
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verify;
import static pl.databucket.e2e.support.Verify.verifyAll;

/**
 * API tokens (4.3.0, Settings > Users > API tokens): an admin makes a long-lived token of a user of the project for AI
 * agents and robots, sent as "Authorization: Bearer dbk_..."; it acts as the user until it expires or is revoked.
 */
@ApiSuite
@Area(Area.ACCESS)
@DisplayName("API tokens")
class ApiTokensTest {

    record Login(String login) {
    }

    private static long userId(TestProject project, UserKey key) {
        return project.quietly(ADMIN).settings().users().list().stream()
                .filter(u -> u.username.equals(project.user(key).username())).findFirst().orElseThrow().id;
    }

    private static String tokensPath(TestProject project, UserKey key) {
        return "/api/users/" + userId(project, key) + "/api-tokens";
    }

    private static ApiResponse create(TestProject project, UserKey key, Map<String, Object> body) {
        return project.as(ADMIN).post(tokensPath(project, key), call().body(body));
    }

    private static String createToken(TestProject project, UserKey key, String name) {
        return create(project, key, obj("name", name, "days", 30)).<String>path("token");
    }

    @Test
    void an_admin_creates_a_token_of_an_agent_that_works_with_the_api_and_mcp(TestProject project) {
        project.createBucket("orders");

        ApiResponse created = create(project, AGENT, obj("name", "Claude Code", "days", 90));
        String token = created.path("token");
        Instant expiresAt = Instant.parse(created.path("expiresAt"));
        verifyAll(v -> v
                .that("status", created.status(), 201)
                .check("token: starts with dbk_", () -> assertThat(token).startsWith("dbk_"))
                .check("prefix: the beginning of the token", () -> assertThat(token).startsWith(created.<String>path("prefix")))
                .check("expiresAt: in 90 days", () -> assertThat(expiresAt)
                        .isBetween(Instant.now().plus(89, ChronoUnit.DAYS), Instant.now().plus(91, ChronoUnit.DAYS))));

        Api agent = new Api("agent").withToken(token);
        verify("status of a data call with the token", agent.bucket("orders", Login.class).tryFind(Search.all()).status(), 200);
        ApiResponse buckets0 = agent.get("/api/buckets");
        verify("header Databucket-Token-Expires: when the token expires (the clients warn before)",
                Instant.parse(buckets0.headers().get("databucket-token-expires")), expiresAt);
        McpServerTest.ToolResult buckets = McpServerTest.callTool(agent, "list_buckets", obj());
        verifyAll(v -> v
                .that("MCP list_buckets: no error", buckets.isError(), false)
                .check("MCP list_buckets: the bucket", () -> assertThat(buckets.text()).contains("orders")));

        ApiResponse list = project.as(ADMIN).get(tokensPath(project, AGENT), call().expect(200));
        verifyAll(v -> v
                .that("tokens", list.<List<String>>path("name"), List.of("Claude Code"))
                .check("the token itself: not in the list", () -> assertThat(list.text()).doesNotContain(token))
                .check("lastUsedAt: set by the calls", () -> assertThat(list.<List<String>>path("lastUsedAt").get(0)).isNotNull()));
    }

    @Test
    void a_revoked_token_stops_working_at_once(TestProject project) {
        project.createBucket("orders");
        ApiResponse created = create(project, ROBOT, obj("name", "CI", "days", 30));
        Api robot = new Api("robot").withToken(created.path("token"));
        verify("status before", robot.bucket("orders", Login.class).tryFind(Search.all()).status(), 200);

        project.as(ADMIN).delete(tokensPath(project, ROBOT) + "/" + created.<Number>path("id"), call().expect(200));

        verify("status after the revoke", robot.bucket("orders", Login.class).tryFind(Search.all()).status(), 401);
    }

    @Test
    void a_token_stops_working_when_its_user_is_disabled_and_goes_when_the_user_leaves_the_project(TestProject project) {
        project.createBucket("orders");
        String token = createToken(project, ROBOT, "CI");
        String path = tokensPath(project, ROBOT);
        ManagedUser robot = project.management().users().list().stream()
                .filter(u -> u.username.equals(project.user(ROBOT).username())).findFirst().orElseThrow();

        project.management().users().update(robot.enabled(false));
        verify("status with the user disabled", new Api("robot").withToken(token).bucket("orders", Login.class)
                .tryFind(Search.all()).status(), 401);

        project.management().users().update(robot.enabled(true).projectsIds(Set.of()));
        verify("status out of the project", new Api("robot").withToken(token).bucket("orders", Login.class)
                .tryFind(Search.all()).status(), 401);

        // back in the project: the token is gone and doesn't work again
        project.management().users().update(robot.projectsIds(Set.of((int) project.id())));
        verifyAll(v -> v
                .that("status back in the project", new Api("robot").withToken(token).bucket("orders", Login.class)
                        .tryFind(Search.all()).status(), 401)
                .that("tokens of the user", project.as(ADMIN).get(path, call().expect(200)).<List<String>>path("name"), List.of()));
    }

    @Test
    void a_token_needs_a_name_and_an_end_within_the_limit(TestProject project) {
        createToken(project, AGENT, "used");

        verifyAll(v -> v
                .that("without a name", create(project, AGENT, obj("name", " ", "days", 30)).status(), 406)
                .that("a name used by the user", create(project, AGENT, obj("name", "USED", "days", 30)).status(), 406)
                .that("without an end", create(project, AGENT, obj("name", "endless")).status(), 406)
                .that("longer than 365 days", create(project, AGENT, obj("name", "long", "days", 366)).status(), 406)
                .that("already expired", create(project, AGENT, obj("name", "past",
                        "expiresAt", Instant.now().minusSeconds(60).toString())).status(), 406)
                .that("until a date", create(project, AGENT, obj("name", "dated",
                        "expiresAt", Instant.now().plus(10, ChronoUnit.DAYS).toString())).status(), 201));
    }

    @Test
    void only_an_admin_handles_the_tokens(TestProject project) {
        String path = tokensPath(project, AGENT);
        for (UserKey key : List.of(MEMBER, ROBOT, AGENT)) {
            Api api = project.as(key);
            verifyAll(v -> v
                    .that(key.key() + ": list", api.get(path).status(), 403)
                    .that(key.key() + ": create", api.post(path, call().body(obj("name", "mine", "days", 30))).status(), 403));
        }
    }

    @Test
    void a_token_of_an_admin_makes_no_tokens_and_no_sign_in_tokens(TestProject project) {
        Api admin = new Api("admin").withToken(createToken(project, ADMIN, "admin script"));

        verifyAll(v -> v
                .that("a data call: allowed", admin.get("/api/buckets").status(), 200)
                .that("a new token: refused", admin.post(tokensPath(project, AGENT), call().body(obj("name", "more", "days", 30))).status(), 403)
                .that("a sign-in token of the project: refused", admin.post("/api/users/change-project",
                        call().body(obj("projectId", project.id()))).status(), 403));
    }

    @Test
    void a_token_of_another_project_user_is_not_found(TestProject project) {
        ApiResponse response = project.as(ADMIN).get("/api/users/999999/api-tokens");

        verify("status", response.status(), 404);
    }

    @Test
    void creating_and_revoking_a_token_is_in_the_activity(TestProject project) {
        ApiResponse created = create(project, AGENT, obj("name", "audited", "days", 30));
        project.as(ADMIN).delete(tokensPath(project, AGENT) + "/" + created.<Number>path("id"), call().expect(200));

        ApiResponse activity = project.as(ADMIN).get("/api/activity?type=API%20token", call().expect(200));
        String text = activity.text();
        check("CREATE and DELETE of the token 'audited', its hash masked", () -> assertThat(text)
                .contains("audited").contains("CREATE").contains("DELETE")
                .doesNotContain(created.<String>path("token")));
    }
}
