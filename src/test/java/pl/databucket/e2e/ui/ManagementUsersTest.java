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
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Verify.verifyAll;

/** Management > Users: deleting a user (3.29.0) is confirmed by typing the user name. */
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
}
