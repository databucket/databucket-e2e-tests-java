package pl.databucket.e2e.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.client.BucketApi;
import pl.databucket.e2e.client.Management;
import pl.databucket.e2e.client.Search;
import pl.databucket.e2e.model.AuthResponse;
import pl.databucket.e2e.model.DataClass;
import pl.databucket.e2e.model.DatasetImport;
import pl.databucket.e2e.model.DatasetInfo;
import pl.databucket.e2e.model.ManagedProject;
import pl.databucket.e2e.model.ManagedUser;
import pl.databucket.e2e.model.SignIn;
import pl.databucket.e2e.model.Tag;
import pl.databucket.e2e.model.Bucket;
import pl.databucket.e2e.model.Task;
import pl.databucket.e2e.model.TaskConfig;
import pl.databucket.e2e.support.DatabucketIcons;
import pl.databucket.e2e.support.Api;
import pl.databucket.e2e.support.ApiResponse;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.ApiSuite;
import pl.databucket.e2e.support.Env;
import pl.databucket.e2e.support.Role;
import pl.databucket.e2e.support.TestProject;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.UserKey.MEMBER;
import static pl.databucket.e2e.support.UserKey.ROBOT;
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verify;
import static pl.databucket.e2e.support.Verify.verifyAll;

/** The management of all projects and users (SUPER). Projects made here are removed, users disabled or deleted. */
@ApiSuite
@Area(Area.MANAGEMENT)
@DisplayName("Management")
class ManagementTest {

    private static final SecureRandom RANDOM = new SecureRandom();

    record Login(String login) {
    }

    private static String unique(String prefix) {
        return prefix + Long.toString(System.currentTimeMillis(), 36) + Integer.toString(RANDOM.nextInt(36 * 36 * 36), 36);
    }

    /** A project of the test, removed at the end (cleared first). */
    private record TempProject(Management management, ManagedProject project) implements AutoCloseable {

        static TempProject create(Management management, ManagedProject project) {
            return new TempProject(management, management.projects().create(project));
        }

        int id() {
            return project.id;
        }

        @Override
        public void close() {
            management.clear(project.id);
            management.projects().delete(project.id);
        }
    }

    /** Users made by the test: disabled at the end, unless the test deleted them. */
    private static final class TempUsers implements AutoCloseable {
        private final Management management;
        private final List<ManagedUser> users = new ArrayList<>();

        TempUsers(Management management) {
            this.management = management;
        }

        ManagedUser create(ManagedUser user) {
            ManagedUser created = management.users().create(user);
            users.add(created);
            return created;
        }

        /** A user that can sign in to the projects with the given password (temporary password changed once). */
        ManagedUser usable(String username, Role role, Set<Integer> projects, String password) {
            ManagedUser user = create(new ManagedUser().username(username).enabled(true)
                    .rolesIds(Set.of((short) role.id)).projectsIds(projects));
            setPassword(username, password);
            return user;
        }

        /** Sets the password as an admin does (reset), then the user changes the temporary one. */
        void setPassword(String username, String password) {
            verify("status", management.resetPassword(username, "tmp-" + password).status(), 200);
            AuthResponse first = signIn(username, "tmp-" + password, null).as(AuthResponse.class);
            verify("changePassword", first.changePassword(), true);
            verify("status", new Api(username).withToken(first.token()).settings()
                    .changePassword(username, "tmp-" + password, password).status(), 200);
        }

        /** Restores a deleted user (3.29.3), which is then disabled at the end again. */
        ApiResponse restore(ManagedUser user) {
            ApiResponse response = management.createOrRestoreUser(user);
            if (response.status() == 201)
                users.add(response.as(ManagedUser.class));
            return response;
        }

        /** Deletes the user (soft delete, 3.29.0), which then isn't disabled at the end. */
        ApiResponse delete(ManagedUser user) {
            ApiResponse response = management.users().tryDelete(user.id);
            if (response.status() == 204)
                users.remove(user);
            return response;
        }

        @Override
        public void close() {
            for (ManagedUser user : users)
                verify("disabled: status", management.users().tryUpdate(new ManagedUser().username(user.username)
                        .enabled(false).rolesIds(user.rolesIds).projectsIds(Set.of())).status(), 200);
        }
    }

    private static ApiResponse signIn(String username, String password, Integer projectId) {
        return new Api("anonymous").post("/api/public/signin",
                call().body(new SignIn(username, password, projectId == null ? null : projectId.longValue())));
    }

    @Nested
    @DisplayName("Projects")
    class Projects {

        @Test
        void creates_lists_and_changes_a_project(TestProject project) {
            Management management = project.management();
            String name = unique("e2e-m-");
            try (TempProject temp = TempProject.create(management, new ManagedProject().name(name).description("made by a test").enabled(true))) {
                verify("empty", temp.project().empty, true);
                List<String> names = management.projects().list().stream().map(p -> p.name).toList();
                check("projects: contain the new one", () -> assertThat(names).contains(name));

                ManagedProject changed = management.projects().update(temp.project().description("changed").publicVisible(true));

                verifyAll(v -> v
                        .that("description", changed.description, "changed")
                        .that("publicVisible", changed.publicVisible, true));
            }
            List<String> after = management.projects().list().stream().map(p -> p.name).toList();
            check("projects: without the removed one", () -> assertThat(after).doesNotContain(name));
        }

        @Test
        void a_project_name_has_at_most_30_characters(TestProject project) {
            verify("status", project.management().projects().tryCreate(new ManagedProject().name("x".repeat(31)).enabled(true))
                    .status(), 400);
        }

        @Test
        void counts_what_a_project_holds_and_clears_it(TestProject project) {
            project.createBucket("orders");
            project.quietly(ROBOT).bucket("orders", Login.class).insertAll(new Login("a"), new Login("b"));
            project.quietly(ADMIN).settings().tags().create(new Tag().name("new"));
            project.quietly(ADMIN).settings().classes().create(new DataClass().name("order"));
            Management management = project.management();

            Map<String, Integer> content = management.content((int) project.id());

            verify("content", content, Map.of("Buckets", 1, "Data rows", 2, "Tags", 1, "Classes", 1));

            management.clear((int) project.id());
            Map<String, Integer> cleared = management.content((int) project.id());
            check("content: all 0", () -> assertThat(cleared.values()).containsOnly(0));
            verify("data: status", project.as(ROBOT).bucket("orders", Login.class).tryFind(Search.all()).status(), 404);
        }

        @Test
        void a_project_that_is_not_empty_can_not_be_removed(TestProject project) {
            project.createBucket("orders");

            ApiResponse response = project.management().projects().tryDelete(project.id());

            verify("status", response.status(), 409);
            verify("data: status", project.as(ROBOT).bucket("orders", Login.class).tryFind(Search.all()).status(), 200);
        }

        @Test
        void nobody_signs_in_to_a_disabled_project(TestProject project) {
            Management management = project.management();
            ManagedProject self = management.projects().list().stream().filter(p -> p.id == project.id()).findFirst().orElseThrow();

            management.projects().update(self.enabled(false));
            try {
                ApiResponse response = signIn(project.user(MEMBER).username(), project.user(MEMBER).password(), (int) project.id());
                verifyAll(v -> v
                        .that("status", response.status(), 403)
                        .that("message", response.<String>path("message"), "The project is disabled!"));
            } finally {
                management.projects().update(self.enabled(true));
            }
        }

        @Test
        void nobody_signs_in_to_an_expired_project(TestProject project) {
            Management management = project.management();
            ManagedProject self = management.projects().list().stream().filter(p -> p.id == project.id()).findFirst().orElseThrow();

            management.projects().update(self.expirationDate(Instant.now().minus(1, ChronoUnit.DAYS)));
            try {
                ApiResponse response = signIn(project.user(MEMBER).username(), project.user(MEMBER).password(), (int) project.id());
                verifyAll(v -> v
                        .that("status", response.status(), 403)
                        .that("message", response.<String>path("message"), "The project expired!"));
            } finally {
                management.projects().update(self.expirationDate(null));
            }
        }

    }

    @Nested
    @DisplayName("Users")
    class Users {

        @Test
        void a_new_user_changes_the_temporary_password_and_signs_in(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-u-");
                users.usable(name, Role.MEMBER, Set.of((int) project.id()), Env.TEST_PASSWORD);

                AuthResponse signedIn = signIn(name, Env.TEST_PASSWORD, (int) project.id()).as(AuthResponse.class);

                verifyAll(v -> v
                        .check("token: not blank", () -> assertThat(signedIn.token()).isNotBlank())
                        .check("changePassword: none", () -> assertThat(signedIn.changePassword()).isNull())
                        .check("roles: MEMBER, ROBOT, AGENT", () -> assertThat(signedIn.roles())
                                .containsExactlyInAnyOrder("MEMBER", "ROBOT", "AGENT")));
                List<ManagedUser> all = management.users().list();
                check("user: in the project", () -> assertThat(all).filteredOn(u -> u.username.equals(name)).singleElement()
                        .satisfies(u -> assertThat(u.projectsIds).containsExactly((int) project.id())));
            }
        }

        @Test
        void a_password_reset_without_a_forced_change_can_be_used_at_once(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-u-");
                users.create(new ManagedUser().username(name).enabled(true)
                        .rolesIds(Set.of((short) Role.ROBOT.id)).projectsIds(Set.of((int) project.id())));

                verify("reset: status", management.resetPassword(name, Env.TEST_PASSWORD, false).status(), 200);
                AuthResponse signedIn = signIn(name, Env.TEST_PASSWORD, (int) project.id()).as(AuthResponse.class);
                verify("reset with a forced change: status", management.resetPassword(name, Env.TEST_PASSWORD, true).status(), 200);
                AuthResponse forced = signIn(name, Env.TEST_PASSWORD, (int) project.id()).as(AuthResponse.class);

                verifyAll(v -> v
                        .check("not forced: signed in to the project", () -> assertThat(signedIn.changePassword()).isNull())
                        .check("roles: ROBOT, AGENT", () -> assertThat(signedIn.roles()).containsExactlyInAnyOrder("ROBOT", "AGENT"))
                        .that("forced", forced.changePassword(), true));
            }
        }

        @Test
        void a_user_name_and_an_email_are_unique(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-u-");
                users.create(new ManagedUser().username(name).email(name + "@example.com").enabled(true)
                        .rolesIds(Set.of((short) Role.MEMBER.id)));

                verify("same name: status", management.users().tryCreate(new ManagedUser().username(name).enabled(true)).status(), 406);
                verify("same email: status", management.users().tryCreate(new ManagedUser().username(name + "-2")
                        .email(name.toUpperCase() + "@example.com").enabled(true)).status(), 406);
            }
        }

        @Test
        void a_user_has_one_role(TestProject project) {
            ApiResponse response = project.management().users().tryCreate(new ManagedUser().username(unique("e2e-u-"))
                    .enabled(true).rolesIds(Set.of((short) Role.MEMBER.id, (short) Role.ROBOT.id)));

            verify("status", response.status(), 400);
        }

        @Test
        void a_disabled_user_can_not_sign_in(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-u-");
                ManagedUser user = users.usable(name, Role.ROBOT, Set.of((int) project.id()), Env.TEST_PASSWORD);

                management.users().update(user.enabled(false).password(null));

                verify("status", signIn(name, Env.TEST_PASSWORD, (int) project.id()).status(), 401);
            }
        }

        @Test
        void a_user_whose_access_expired_can_not_sign_in(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-u-");
                ManagedUser user = users.usable(name, Role.ROBOT, Set.of((int) project.id()), Env.TEST_PASSWORD);

                management.users().update(user.expirationDate(Instant.now().minus(1, ChronoUnit.DAYS)).password(null));
                ApiResponse response = signIn(name, Env.TEST_PASSWORD, (int) project.id());

                verifyAll(v -> v
                        .that("status", response.status(), 403)
                        .that("message", response.<String>path("message"), "User access has expired!"));
            }
        }

        @Test
        void a_user_taken_out_of_a_project_can_not_sign_in_to_it(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-u-");
                ManagedUser user = users.usable(name, Role.ROBOT, Set.of((int) project.id()), Env.TEST_PASSWORD);

                management.users().update(user.projectsIds(Set.of()).password(null));

                verify("status", signIn(name, Env.TEST_PASSWORD, (int) project.id()).status(), 403);
            }
        }

        @Test
        void a_new_role_applies_to_the_next_sign_in(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-u-");
                ManagedUser user = users.usable(name, Role.AGENT, Set.of((int) project.id()), Env.TEST_PASSWORD);

                management.users().update(user.rolesIds(Set.of((short) Role.ADMIN.id)).password(null));
                AuthResponse signedIn = signIn(name, Env.TEST_PASSWORD, (int) project.id()).as(AuthResponse.class);

                check("roles: ADMIN and below", () -> assertThat(signedIn.roles())
                        .containsExactlyInAnyOrder("ADMIN", "MEMBER", "ROBOT", "AGENT"));
                verify("bucket settings: status", new Api(name).withToken(signedIn.token()).settings().buckets().tryList().status(), 200);
            }
        }

    }

    /** Deleting a user (3.29.0): a soft delete, the name stays taken because the history and the audit hold it. */
    @Nested
    @DisplayName("Deleting users")
    class DeletingUsers {

        @Test
        void a_deleted_user_can_not_sign_in_nor_use_a_token_and_is_not_listed(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-d-");
                ManagedUser user = users.usable(name, Role.ROBOT, Set.of((int) project.id()), Env.TEST_PASSWORD);
                String token = signIn(name, Env.TEST_PASSWORD, (int) project.id()).as(AuthResponse.class).token();

                verify("delete: status", users.delete(user).status(), 204);

                verifyAll(v -> v
                        .that("sign in: status", signIn(name, Env.TEST_PASSWORD, (int) project.id()).status(), 401)
                        .that("old token: status", new Api(name).withToken(token).settings().buckets().tryList().status(), 401)
                        .check("users: without the deleted one", () -> assertThat(management.users().list())
                                .extracting(u -> u.username).doesNotContain(name)));
            }
        }

        @Test
        void the_name_of_a_deleted_user_stays_taken_and_the_email_is_free(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-d-");
                ManagedUser user = users.create(new ManagedUser().username(name).email(name + "@example.com").enabled(true)
                        .rolesIds(Set.of((short) Role.MEMBER.id)));
                verify("delete: status", users.delete(user).status(), 204);

                verify("same name: status", management.users().tryCreate(new ManagedUser().username(name).enabled(true)
                        .rolesIds(Set.of((short) Role.MEMBER.id))).status(), 406);
                ManagedUser sameEmail = users.create(new ManagedUser().username(name + "-2").email(name + "@example.com")
                        .enabled(true).rolesIds(Set.of((short) Role.MEMBER.id)));
                verify("same email: email", sameEmail.email, name + "@example.com");
            }
        }

        @Test
        void a_deleted_user_can_not_be_changed_reset_or_deleted_again(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-d-");
                ManagedUser user = users.create(new ManagedUser().username(name).enabled(true).rolesIds(Set.of((short) Role.MEMBER.id)));
                verify("delete: status", users.delete(user).status(), 204);

                verifyAll(v -> v
                        .that("change: status", management.users().tryUpdate(new ManagedUser().username(name).enabled(true)
                                .rolesIds(Set.of((short) Role.MEMBER.id))).status(), 400)
                        .that("reset password: status", management.resetPassword(name, Env.TEST_PASSWORD).status(), 406)
                        .that("delete again: status", management.users().tryDelete(user.id).status(), 400));
            }
        }

        @Test
        void nobody_deletes_their_own_account(TestProject project) {
            Management management = project.management();
            ManagedUser self = management.users().list().stream().filter(u -> u.username.equals(Env.SUPER_USER)).findFirst().orElseThrow();

            ApiResponse response = management.users().tryDelete(self.id);

            verifyAll(v -> v
                    .that("status", response.status(), 400)
                    .that("message", response.<String>path("message"), "You can't delete your own account."));
        }

        @Test
        void a_deleted_user_leaves_the_projects_and_the_buckets(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-d-");
                ManagedUser user = users.create(new ManagedUser().username(name).enabled(true)
                        .rolesIds(Set.of((short) Role.MEMBER.id)).projectsIds(Set.of((int) project.id())));
                long bucketId = project.quietly(ADMIN).post("/api/buckets", call().body(Map.of(
                        "name", "private", "icon", DatabucketIcons.outlinedJson(), "history", false,
                        "usersIds", List.of(user.id))).expect(201)).<Number>path("id").longValue();

                verify("delete: status", users.delete(user).status(), 204);

                Bucket bucket = project.as(ADMIN).settings().buckets().list().stream().filter(b -> b.id == bucketId)
                        .findFirst().orElseThrow();
                ManagedProject self = management.projects().list().stream().filter(p -> p.id == project.id())
                        .findFirst().orElseThrow();
                verifyAll(v -> v
                        .check("bucket users: without the deleted one", () -> assertThat(bucket.usersIds == null ? Set.of() : bucket.usersIds)
                                .doesNotContain(user.id))
                        .check("project users: without the deleted one", () -> assertThat(self.usersIds == null ? Set.of() : self.usersIds)
                                .doesNotContain(user.id)));
            }
        }

        @Test
        void a_user_that_a_job_runs_as_is_deleted_only_after_the_job(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-d-");
                ManagedUser admin = users.usable(name, Role.ADMIN, Set.of((int) project.id()), Env.TEST_PASSWORD);
                Api asAdmin = new Api(name).withToken(signIn(name, Env.TEST_PASSWORD, (int) project.id()).as(AuthResponse.class).token());
                long bucketId = project.createBucket("orders");
                Task task = asAdmin.settings().tasks().create(new Task().name("mark").bucketsIds(Set.of(bucketId))
                        .configuration(new TaskConfig().properties(List.of()).actions(Map.of("type", "remove"))));
                // saved by the new admin, so it runs as them
                long jobId = asAdmin.post("/api/task-schedules", call().body(Map.of(
                        "name", "nightly", "taskId", task.id, "bucketId", bucketId, "rules", List.of(List.of("id", "<", 0)),
                        "timeZone", "UTC", "enabled", false)).expect(201)).<Number>path("id").longValue();

                ApiResponse refused = users.delete(admin);

                verifyAll(v -> v
                        .that("status", refused.status(), 409)
                        .check("message: names the job and the project", () -> assertThat(refused.<String>path("message"))
                                .contains("Job 'nightly' in the project '" + project.name() + "'")));

                project.as(ADMIN).delete("/api/task-schedules/" + jobId, call().expect(204));
                verify("after the job is deleted: status", users.delete(admin).status(), 204);
            }
        }
    }

    /** Restoring a deleted user (3.29.3): created again under its name with restore=true, the same account comes back. */
    @Nested
    @DisplayName("Restoring users")
    class RestoringUsers {

        @Test
        void the_name_of_a_deleted_user_is_refused_with_a_hint_to_restore(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-r-");
                ManagedUser user = users.create(new ManagedUser().username(name).enabled(true).rolesIds(Set.of((short) Role.MEMBER.id)));
                verify("delete: status", users.delete(user).status(), 204);

                ApiResponse refused = management.users().tryCreate(new ManagedUser().username(name).enabled(true)
                        .rolesIds(Set.of((short) Role.MEMBER.id)));

                verifyAll(v -> v
                        .that("status", refused.status(), 406)
                        .that("deletedUser", refused.<Boolean>path("deletedUser"), true)
                        .check("message: says restore", () -> assertThat(refused.<String>path("message"))
                                .contains("belongs to a deleted user").contains("Restore that user")));
            }
        }

        @Test
        void a_restored_user_is_the_same_account_with_the_entered_values(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-r-");
                ManagedUser user = users.create(new ManagedUser().username(name).email(name + "@example.com")
                        .description("before").enabled(true).rolesIds(Set.of((short) Role.MEMBER.id)));
                verify("delete: status", users.delete(user).status(), 204);

                ApiResponse restored = users.restore(new ManagedUser().username(name).email(name + "-new@example.com")
                        .description("back").enabled(true).rolesIds(Set.of((short) Role.ROBOT.id))
                        .projectsIds(Set.of((int) project.id())));

                verify("status", restored.status(), 201);
                ManagedUser back = restored.as(ManagedUser.class);
                ManagedUser listed = management.users().list().stream().filter(u -> u.username.equals(name)).findFirst().orElse(null);
                verifyAll(v -> v
                        .that("id: the same", back.id, user.id)
                        .that("email", back.email, name + "-new@example.com")
                        .that("description", back.description, "back")
                        .that("rolesIds", back.rolesIds, Set.of((short) Role.ROBOT.id))
                        .that("projectsIds", back.projectsIds, Set.of((int) project.id()))
                        .that("enabled", back.enabled, true)
                        .check("users: listed again", () -> assertThat(listed).isNotNull()));
            }
        }

        @Test
        void the_tokens_and_the_password_from_before_the_deletion_stay_invalid(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-r-");
                ManagedUser user = users.usable(name, Role.ROBOT, Set.of((int) project.id()), Env.TEST_PASSWORD);
                String oldToken = signIn(name, Env.TEST_PASSWORD, (int) project.id()).as(AuthResponse.class).token();
                verify("delete: status", users.delete(user).status(), 204);

                verify("restore: status", users.restore(new ManagedUser().username(name).enabled(true)
                        .rolesIds(Set.of((short) Role.ROBOT.id)).projectsIds(Set.of((int) project.id()))).status(), 201);

                verifyAll(v -> v
                        .that("old token: status", new Api(name).withToken(oldToken).settings().tags().tryList().status(), 401)
                        .that("old password: status", signIn(name, Env.TEST_PASSWORD, (int) project.id()).status(), 401));

                // the admin sets a new password, as for a new user
                users.setPassword(name, Env.TEST_PASSWORD + "-2");
                String newToken = signIn(name, Env.TEST_PASSWORD + "-2", (int) project.id()).as(AuthResponse.class).token();
                verify("new token: status", new Api(name).withToken(newToken).settings().tags().tryList().status(), 200);
            }
        }

        @Test
        void a_restore_with_an_email_in_use_is_refused_and_the_user_stays_deleted(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-r-");
                ManagedUser user = users.create(new ManagedUser().username(name).enabled(true).rolesIds(Set.of((short) Role.MEMBER.id)));
                ManagedUser other = users.create(new ManagedUser().username(name + "-o").email(name + "@example.com")
                        .enabled(true).rolesIds(Set.of((short) Role.MEMBER.id)));
                verify("delete: status", users.delete(user).status(), 204);

                ApiResponse refused = users.restore(new ManagedUser().username(name).email(other.email).enabled(true)
                        .rolesIds(Set.of((short) Role.MEMBER.id)));

                verifyAll(v -> v
                        .that("status", refused.status(), 406)
                        .check("users: still without the deleted one", () -> assertThat(management.users().list())
                                .extracting(u -> u.username).doesNotContain(name)));
            }
        }

        @Test
        void restore_creates_a_new_user_when_the_name_is_free_and_refuses_an_active_name(TestProject project) {
            Management management = project.management();
            try (TempUsers users = new TempUsers(management)) {
                String name = unique("e2e-r-");
                ManagedUser user = new ManagedUser().username(name).enabled(true).rolesIds(Set.of((short) Role.MEMBER.id));

                ApiResponse created = users.restore(user);
                ApiResponse again = users.restore(user);

                verifyAll(v -> v
                        .that("free name: status", created.status(), 201)
                        .that("active name: status", again.status(), 406)
                        .check("active name: no deletedUser", () -> assertThat(again.<Boolean>path("deletedUser")).isNull()));
            }
        }
    }

    @Nested
    @DisplayName("Datasets")
    class Datasets {

        @Test
        void the_built_in_DEMO_dataset_is_offered(TestProject project) {
            List<DatasetInfo> datasets = project.management().datasets();

            List<DatasetInfo> demo = datasets.stream().filter(d -> d.id().equals("demo")).toList();
            verifyAll(v -> v
                    .that("demo: found", demo.size(), 1)
                    .check("demo.source: built-in", () -> assertThat(demo.get(0).source()).isEqualTo("built-in"))
                    .check("demo.buckets: positive", () -> assertThat(demo.get(0).buckets()).isPositive())
                    .check("demo.rows: positive", () -> assertThat(demo.get(0).rows()).isPositive()));
        }

        @Test
        void a_project_exported_and_imported_into_an_empty_one_has_the_same_content(TestProject project) {
            project.createBucket("orders");
            project.quietly(ROBOT).bucket("orders", Login.class).insertAll(new Login("a"), new Login("b"), new Login("c"));
            project.quietly(ADMIN).settings().tags().create(new Tag().name("new"));
            Management management = project.management();

            JsonNode dataset = management.export((int) project.id());
            try (TempProject copy = TempProject.create(management, new ManagedProject().name(unique("e2e-c-")).enabled(true))) {
                ApiResponse imported = management.importDataset(copy.id(), dataset);

                verifyAll(v -> v
                        .that("status", imported.status(), 200)
                        .that("rows", imported.<Integer>path("rows"), 3));
                Map<String, Integer> original = management.content((int) project.id());
                Map<String, Integer> copied = management.content(copy.id());
                verifyAll(v -> v
                        .that("content: size", copied.size(), original.size())
                        .that("content", copied, original));
            }
        }

        @Test
        void a_dataset_is_imported_only_into_an_empty_project(TestProject project) {
            project.createBucket("orders");
            Management management = project.management();
            JsonNode dataset = management.export((int) project.id());

            verify("status", management.importDataset((int) project.id(), dataset).status(), 409);
        }

        @Test
        void a_dataset_imported_in_the_background_ends_DONE_with_the_same_content(TestProject project) {
            project.createBucket("orders");
            project.quietly(ROBOT).bucket("orders", Login.class).insertAll(new Login("a"), new Login("b"), new Login("c"));
            Management management = project.management();

            JsonNode dataset = management.export((int) project.id());
            try (TempProject copy = TempProject.create(management, new ManagedProject().name(unique("e2e-c-")).enabled(true))) {
                ApiResponse started = management.importDatasetInBackground(copy.id(), dataset);
                verify("status", started.status(), 202);
                DatasetImport running = started.as(DatasetImport.class);
                verifyAll(v -> v
                        .that("projectId", running.projectId(), copy.id())
                        .that("state", running.state(), "RUNNING")
                        .that("startedBy", running.startedBy(), Env.SUPER_USER)
                        .check("rows: none yet", () -> assertThat(running.rows()).isNull()));

                DatasetImport done = management.waitForImport(copy.id(), running.id());
                verifyAll(v -> v
                        .that("state", done.state(), "DONE")
                        .that("rows", done.rows(), 3)
                        .check("message: none", () -> assertThat(done.message()).isNull())
                        .check("finishedAt: set", () -> assertThat(done.finishedAt()).isNotNull()));
                verify("content", management.content(copy.id()), management.content((int) project.id()));
            }
        }

        @Test
        void the_DEMO_dataset_is_imported_in_the_background_one_import_at_a_time(TestProject project) {
            Management management = project.management();
            DatasetInfo demo = management.datasets().stream().filter(d -> d.id().equals("demo")).findFirst().orElseThrow();
            try (TempProject target = TempProject.create(management, new ManagedProject().name(unique("e2e-d-")).enabled(true))) {
                ApiResponse started = management.importBuiltIn(target.id(), "demo", true);
                verify("status", started.status(), 202);
                DatasetImport running = started.as(DatasetImport.class);
                verifyAll(v -> v
                        .that("dataset", running.dataset(), demo.name())
                        .that("state", running.state(), "RUNNING"));

                // DEMO with its history takes seconds: a second import meanwhile is refused (or, if the first one
                // is already done, the project is no longer empty) - 409 either way
                verify("second import: status", management.importBuiltIn(target.id(), "demo", true).status(), 409);

                DatasetImport done = management.waitForImport(target.id(), running.id());
                verifyAll(v -> v
                        .that("state", done.state(), "DONE")
                        .that("rows", done.rows(), demo.rows()));
                verify("content: data rows", management.content(target.id()).get("Data rows"), demo.rows());
            }
        }

        @Test
        void a_background_import_is_refused_at_once_and_an_unknown_import_is_not_found(TestProject project) {
            project.createBucket("orders");
            Management management = project.management();
            JsonNode dataset = management.export((int) project.id());

            verify("not empty: status", management.importDatasetInBackground((int) project.id(), dataset).status(), 409);
            ((ObjectNode) dataset).put("format", 99);
            try (TempProject copy = TempProject.create(management, new ManagedProject().name(unique("e2e-c-")).enabled(true))) {
                verify("format 99: status", management.importDatasetInBackground(copy.id(), dataset).status(), 400);
                verify("unknown import: status", management.datasetImport(copy.id(), Long.MAX_VALUE).status(), 404);
            }
        }

        @Test
        void a_broken_dataset_is_refused(TestProject project) {
            Management management = project.management();
            JsonNode dataset = management.export((int) project.id());
            ((ObjectNode) dataset).put("format", 99);
            try (TempProject copy = TempProject.create(management, new ManagedProject().name(unique("e2e-c-")).enabled(true))) {
                verify("format 99: status", management.importDataset(copy.id(), dataset).status(), 400);
                verify("buckets not a list: status", management.importDataset(copy.id(), Map.of("buckets", "not a list")).status(), 400);
            }
        }
    }
}
