package pl.databucket.e2e.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.support.Api;
import pl.databucket.e2e.support.ApiResponse;
import pl.databucket.e2e.support.ApiSuite;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.TestProject;

import java.util.List;
import java.util.Map;

import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.Json.arr;
import static pl.databucket.e2e.support.Json.obj;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.UserKey.MEMBER;
import static pl.databucket.e2e.support.Verify.verify;

/** Users belong to many projects: an ADMIN changes only what they have in the ADMIN's own project (from 4.5.1). */
@ApiSuite
@Area(Area.ACCESS)
@DisplayName("Users of other projects")
class UserProjectsTest {

    @Test
    void the_teams_of_a_user_of_another_project_can_not_be_changed_or_read(TestProject project) {
        try (TestProject other = TestProject.create()) {
            String member = other.user(MEMBER).username();
            Number team = createTeam(other, "theirs", userId(other, member));

            Api admin = project.as(ADMIN);
            verify("clear: status", admin.put("/api/users", call().body(obj("username", member, "teamsIds", arr()))).status(), 404);
            verify("read: status", admin.put("/api/users", call().body(obj("username", member))).status(), 404);
            verify("teams of the user", teams(other, member), List.of(team.intValue()));
        }
    }

    @Test
    void a_user_of_another_project_can_not_be_added_to_a_team(TestProject project) {
        try (TestProject other = TestProject.create()) {
            Number stranger = userId(other, other.user(MEMBER).username());
            Number own = userId(project, project.user(MEMBER).username());

            ApiResponse created = project.as(ADMIN).post("/api/teams",
                    call().body(obj("name", "ours", "usersIds", arr(stranger, own))).expect(201));

            List<Integer> expected = List.of(own.intValue());
            verify("users of the team: answer", ids(created.path("usersIds")), expected);
            Number team = created.path("id");
            verify("teams of the stranger", teams(other, other.user(MEMBER).username()), List.of());

            ApiResponse modified = project.as(ADMIN).put("/api/teams",
                    call().body(obj("id", team, "name", "ours", "usersIds", arr(stranger, own))).expect(200));
            verify("users after a change: answer", ids(modified.path("usersIds")), expected);

            List<Map<String, Object>> saved = project.as(ADMIN).get("/api/teams").path("$");
            verify("users of the team: saved", ids(saved.get(0).get("usersIds")), expected);
        }
    }

    private static Number createTeam(TestProject project, String name, Number user) {
        return project.quietly(ADMIN).post("/api/teams", call().body(obj("name", name, "usersIds", arr(user))).expect(201)).path("id");
    }

    private static Number userId(TestProject project, String username) {
        return (Number) user(project, username).get("id");
    }

    private static List<Integer> teams(TestProject project, String username) {
        return ids(user(project, username).get("teamsIds"));
    }

    private static List<Integer> ids(Object ids) {
        return ids == null ? List.of() : ((List<?>) ids).stream().map(id -> ((Number) id).intValue()).toList();
    }

    private static Map<String, Object> user(TestProject project, String username) {
        List<Map<String, Object>> users = project.quietly(ADMIN).get("/api/users").path("$");
        return users.stream().filter(user -> username.equals(user.get("username"))).findFirst().orElseThrow();
    }
}
