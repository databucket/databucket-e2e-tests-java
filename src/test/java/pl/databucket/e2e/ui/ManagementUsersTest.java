package pl.databucket.e2e.ui;

import com.microsoft.playwright.Page;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.model.ManagedUser;
import pl.databucket.e2e.pages.ManagementUsersPage;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.Env;
import pl.databucket.e2e.support.Role;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verifyAll;

/** Management > Users: deleting a user (3.29.0) is confirmed by typing the user name; a deleted user is restored
 * from the row editor (3.29.3). */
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
        // the search finds also all the users created by this one, and by the name many of them come before it
        users.sortById();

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
