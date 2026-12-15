package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.client.Management;
import pl.databucket.e2e.model.ManagedProject;
import pl.databucket.e2e.pages.ManagementUsersPage;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.Env;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;

import java.util.HashSet;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** Management > Projects: going from Management to a project without signing in again. */
@UiSuite
@Area(Area.MANAGEMENT)
@DisplayName("Management projects")
class ManagementProjectsTest {

    private static void openMenu(Page page) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("User profile")).click();
        assertThat(menu(page).getByText("Logout")).isVisible();
    }

    private static Locator menu(Page page) {
        return page.locator("#user-menu");
    }

    private static Locator menuItem(Page page, TestProject project) {
        return page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName(project.name()).setExact(true));
    }

    @Test
    void a_project_is_opened_from_management_only_by_its_user(TestProject project, Page page) {
        String bucket = "orders";
        project.createBucket(bucket);
        Management management = project.management();
        // signed in without a project
        new ManagementUsersPage(page).openAsSuper(project);

        Screenshots.step("The user menu is without the project: SUPER isn't a user of it yet", () -> {
            page.waitForResponse("**/api/session/projects", () -> openMenu(page));
            assertThat(menu(page).getByText("Current project")).isHidden();
            assertThat(menuItem(page, project)).isHidden();
            page.keyboard().press("Escape");
            assertThat(menu(page)).isHidden();
        });

        long self = management.users().list().stream().filter(user -> user.username.equals(Env.SUPER_USER))
                .findFirst().orElseThrow().id;
        ManagedProject managed = management.projects().list().stream().filter(item -> item.id == project.id())
                .findFirst().orElseThrow();
        Set<Long> users = new HashSet<>(managed.usersIds);
        users.add(self);
        management.projects().update(managed.usersIds(users));

        Screenshots.step("Choose the project in the user menu", () -> {
            openMenu(page);
            menuItem(page, project).click();
            page.waitForURL("**/project/" + project.id());
        });

        Screenshots.step("It is the current project", () -> {
            openMenu(page);
            assertThat(menu(page).getByText("Current project")).isVisible();
            assertThat(menu(page).getByText(project.name(), new Locator.GetByTextOptions().setExact(true))).isVisible();
            assertThat(menuItem(page, project)).isHidden();
        });
    }
}
