package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.model.AuthResponse;
import pl.databucket.e2e.model.SignIn;
import pl.databucket.e2e.support.Api;
import pl.databucket.e2e.support.ApiResponse;
import pl.databucket.e2e.model.ManagedUser;
import pl.databucket.e2e.pages.ManagementUsersPage;
import pl.databucket.e2e.pages.MasterDetailPage;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.Env;
import pl.databucket.e2e.support.Role;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verifyAll;

/** Management > Users: deleting a user (3.29.0) is confirmed by typing the user name; a deleted user is restored
 * from the form of a new one (3.29.3). */
@UiSuite
@Area(Area.MANAGEMENT)
@DisplayName("Management users")
class ManagementUsersTest {

    private static final SecureRandom RANDOM = new SecureRandom();

    private static String unique() {
        return "e2e-ui-d-" + Long.toString(System.currentTimeMillis(), 36) + Integer.toString(RANDOM.nextInt(36 * 36 * 36), 36);
    }

    @Test
    void a_user_is_deleted_after_its_name_is_typed(TestProject project, Page page) {
        String name = unique();
        project.management().users().create(new ManagedUser().username(name).enabled(true)
                .rolesIds(Set.of((short) Role.MEMBER.id)).projectsIds(Set.of((int) project.id())));
        ManagementUsersPage users = new ManagementUsersPage(page);
        users.openAsSuper(project);
        users.search(name);

        users.openDelete(name);
        users.confirmName(name.substring(0, name.length() - 1));
        assertThat(users.deleteButton()).isDisabled();
        users.confirmName(name);
        users.delete();

        verifyAll(v -> v
                .check("the dialog is closed", () -> assertThat(users.dialog()).isHidden())
                .check("the row is gone", () -> assertThat(users.row(name)).isHidden())
                .check("users: without the deleted one", () -> org.assertj.core.api.Assertions.assertThat(
                        project.management().users().list()).extracting(u -> u.username).doesNotContain(name)));
    }

    @Test
    void the_dialog_shows_why_a_user_can_not_be_deleted_and_keeps_the_user(TestProject project, Page page) {
        ManagementUsersPage users = new ManagementUsersPage(page);
        users.openAsSuper(project);
        String self = Env.SUPER_USER;
        users.search(self);

        users.openDelete(self);
        users.confirmName(self);
        users.delete();

        assertThat(users.dialog().getByText("You can't delete your own account.")).isVisible();
        users.closeDialog();

        assertThat(users.row(self)).isVisible();
    }

    @Test
    void adding_a_deleted_users_name_offers_to_restore_it(TestProject project, Page page) {
        String name = unique();
        ManagedUser user = project.management().users().create(new ManagedUser().username(name).enabled(true)
                .rolesIds(Set.of((short) Role.MEMBER.id)));
        project.management().users().delete(user.id);
        ManagementUsersPage users = new ManagementUsersPage(page);
        users.openAsSuper(project);

        users.add(name, "back again");
        assertThat(users.restoreDialog().getByText(name)).isVisible();
        users.cancelRestore();
        assertThat(users.editor()).isVisible();

        users.save();
        users.restore();

        users.search(name);
        ManagedUser restored = project.management().users().list().stream().filter(u -> u.username.equals(name))
                .findFirst().orElse(null);
        verifyAll(v -> v
                .check("the dialog is closed", () -> assertThat(users.restoreDialog()).isHidden())
                .check("the editor is closed", () -> assertThat(users.editor()).isHidden())
                .check("the row is shown", () -> assertThat(users.row(name)).isVisible())
                .check("users: the same account again", () -> org.assertj.core.api.Assertions.assertThat(restored)
                        .isNotNull().extracting(u -> u.id).isEqualTo(user.id))
                .check("description", () -> org.assertj.core.api.Assertions.assertThat(restored.description).isEqualTo("back again")));
        project.management().users().delete(user.id);
    }

    @Test
    void a_user_is_added_and_changed_in_the_tabs(TestProject project, Page page) {
        String name = unique();
        ManagementUsersPage users = new ManagementUsersPage(page);
        users.openAsSuper(project);
        MasterDetailPage panel = users.panel();

        panel.add("Users");
        panel.fill(Map.of("Name", name, "Email", "not an email"));
        panel.click("Save");
        assertThat(panel.details().getByText("Not a valid email address")).isVisible();
        panel.fill(Map.of("Email", name + "@example.com", "Expiration date", "2031-05-06T07:08"));
        panel.chooseOption("Role", "MEMBER");
        panel.openTab("Projects");
        panel.details().getByPlaceholder("Search").fill(project.name());
        panel.check(project.name(), true);
        panel.save();

        ManagedUser added = find(project, name);
        panel.openTab("Details");
        verifyAll(v -> v
                .check("the name can't be changed", () -> assertThat(panel.field("Name")).isHidden())
                .check("the email is read-only", () -> assertThat(panel.field("Email")).not().isEditable())
                .check("the project in the tab", () -> assertThat(panel.tab("Projects")).hasText("Projects (1)"))
                .that("role", added.rolesIds, Set.of((short) Role.MEMBER.id))
                .that("projects", added.projectsIds, Set.of((int) project.id()))
                .that("email", added.email, name + "@example.com")
                .that("enabled", added.enabled, true));

        panel.edit();
        panel.fill(Map.of("Description", "changed"));
        panel.chooseOption("Role", "ROBOT");
        panel.save();

        ManagedUser changed = find(project, name);
        verifyAll(v -> v
                .that("description", changed.description, "changed")
                .that("role", changed.rolesIds, Set.of((short) Role.ROBOT.id))
                .that("the projects stay", changed.projectsIds, Set.of((int) project.id())));
        project.management().users().delete(changed.id);
    }

    @Test
    void a_password_is_reset_with_or_without_a_forced_change(TestProject project, Page page) {
        String robot = unique();
        String member = unique();
        ManagedUser robotUser = createUser(project, robot, Role.ROBOT);
        ManagedUser memberUser = createUser(project, member, Role.MEMBER);
        ManagementUsersPage users = new ManagementUsersPage(page);
        users.openAsSuper(project);
        // the tab Password of the user, no dialog
        Locator tab = users.panel().details().getByRole(AriaRole.TABPANEL);
        Locator reset = tab.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Reset password"));
        Locator force = tab.getByRole(AriaRole.CHECKBOX);
        Locator password = tab.getByLabel("new password");
        Locator name = tab.getByLabel("user name", new Locator.GetByLabelOptions().setExact(true));

        users.search(robot);
        users.choose(robot);
        users.panel().openTab("Password");
        assertThat(force).not().isChecked();
        assertThat(reset).isDisabled();
        Screenshots.step("Type \"" + robot + "\" to confirm", () -> name.fill(robot));
        Screenshots.step("Click Reset password", () -> reset.click());
        assertThat(password).hasValue(Pattern.compile("^[A-Za-z2-9]{16}$"));
        String robotPassword = password.inputValue();

        users.search(member);
        users.choose(member);
        // the tab stays open; nothing is left of the user before
        assertThat(users.panel().tab("Password")).hasAttribute("aria-selected", "true");
        assertThat(force).isChecked();
        assertThat(reset).isDisabled();
        assertThat(password).isHidden();
        Screenshots.step("Type \"" + member + "\" to confirm", () -> name.fill(member));
        Screenshots.step("Click Reset password", () -> reset.click());
        assertThat(password).hasValue(Pattern.compile("^[A-Za-z2-9]{16}$"));
        String memberPassword = password.inputValue();

        verifyAll(v -> v
                .check("the robot signs in at once", () -> org.assertj.core.api.Assertions.assertThat(
                        isChangeForced(project, robot, robotPassword)).isFalse())
                .check("the member has to change it", () -> org.assertj.core.api.Assertions.assertThat(
                        isChangeForced(project, member, memberPassword)).isTrue()));
        project.management().users().delete(robotUser.id);
        project.management().users().delete(memberUser.id);
    }

    private static ManagedUser createUser(TestProject project, String name, Role role) {
        return project.management().users().create(new ManagedUser().username(name).enabled(true)
                .rolesIds(Set.of((short) role.id)).projectsIds(Set.of((int) project.id())));
    }

    private static boolean isChangeForced(TestProject project, String name, String password) {
        ApiResponse response = new Api("anonymous").post("/api/public/signin", call().body(new SignIn(name, password, project.id())));
        return Boolean.TRUE.equals(response.as(AuthResponse.class).changePassword());
    }

    @Test
    void unsaved_changes_are_asked_about_before_another_tab_of_management(TestProject project, Page page) {
        ManagementUsersPage users = new ManagementUsersPage(page);
        users.openAsSuper(project);
        MasterDetailPage panel = users.panel();
        panel.add("Users");
        panel.fill(Map.of("Name", "unsaved"));

        Screenshots.step("Go to Projects", () -> page.getByRole(AriaRole.TAB,
                new Page.GetByRoleOptions().setName("Projects").setExact(true)).click());
        panel.answer("Keep editing");
        assertThat(panel.field("Name")).hasValue("unsaved");

        Screenshots.step("Go to Projects", () -> page.getByRole(AriaRole.TAB,
                new Page.GetByRoleOptions().setName("Projects").setExact(true)).click());
        panel.answer("Discard");
        assertThat(panel.list("Projects")).isVisible();
    }

    private static ManagedUser find(TestProject project, String name) {
        return project.management().users().list().stream().filter(user -> user.username.equals(name)).findFirst().orElseThrow();
    }

    /** A second answer, coming after the user has added a row, took the row away from the table. */
    @Test
    void the_lists_are_loaded_once(TestProject project, Page page) {
        // the projects of the user menu come when the tab is open, so the page is drawn again before the lists are there
        page.addInitScript("""
                const original = window.fetch;
                const later = {'/api/session/projects': 1000, '/api/manage/users': 2000, '/api/manage/projects': 2000, '/api/roles': 2000};
                window.fetch = (url, options) => new Promise(resolve => setTimeout(resolve,
                    later[new URL(url, location.href).pathname] ?? 0)).then(() => original(url, options));
                """);
        List<String> requests = new ArrayList<>();
        page.onRequest(request -> {
            if (request.method().equals("GET") && request.url().matches(".*/api/(manage/users|manage/projects|roles)"))
                requests.add(request.url().replaceAll(".*/api/", ""));
        });

        new ManagementUsersPage(page).openAsSuper(project);
        page.waitForTimeout(2000);

        check("a request per list", () -> org.assertj.core.api.Assertions.assertThat(requests)
                .containsExactlyInAnyOrder("manage/users", "manage/projects", "roles"));
    }
}
