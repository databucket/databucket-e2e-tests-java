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

    private static Locator openProject(Page page, TestProject project) {
        return page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(project.name()))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Open project"));
    }

    @Test
    void a_project_is_opened_from_management_only_by_its_user(TestProject project, Page page) {
        String bucket = "orders";
        project.createBucket(bucket);
        Management management = project.management();
        // signed in without a project
        new ManagementUsersPage(page).openAsSuper(project);

        Screenshots.step("Find the project in Management > Projects", () -> {
            page.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName("Projects")).click();
            page.getByPlaceholder("Search").fill(project.name());
            // SUPER isn't a user of the project yet
            assertThat(openProject(page, project)).isDisabled();
        });

        long self = management.users().list().stream().filter(user -> user.username.equals(Env.SUPER_USER))
                .findFirst().orElseThrow().id;
        ManagedProject managed = management.projects().list().stream().filter(item -> item.id == project.id())
                .findFirst().orElseThrow();
        Set<Long> users = new HashSet<>(managed.usersIds);
        users.add(self);
        management.projects().update(managed.usersIds(users));

        Screenshots.step("Refresh the list and open the project", () -> {
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Refresh")).click();
            assertThat(openProject(page, project)).isEnabled();
            openProject(page, project).click();
            page.waitForURL("**/project/" + project.id());
            assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("User profile"))).isVisible();
        });

        Screenshots.step("The user menu shows the project", () -> {
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("User profile")).click();
            assertThat(page.locator("#user-menu").getByText(project.name())).isVisible();
        });
    }
}
