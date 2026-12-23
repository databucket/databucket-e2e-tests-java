package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.MouseButton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.client.Management;
import pl.databucket.e2e.model.ManagedProject;
import pl.databucket.e2e.pages.ManagementUsersPage;
import pl.databucket.e2e.pages.MasterDetailPage;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.Env;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Verify.verifyAll;

/** Management > Projects: adding, changing and deleting them, and going from Management to a project without signing in again. */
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
        return page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName(MasterDetailPage.listName(project.name())));
    }

    private static MasterDetailPage openProjects(Page page, TestProject project) {
        new ManagementUsersPage(page).openAsSuper(project);
        MasterDetailPage panel = new MasterDetailPage(page);
        Screenshots.step("Tab Projects of Management", () -> {
            // the page in the side panel, not the projects of the chosen user
            page.locator("nav[aria-label='Management'] a[aria-label='Projects']").click();
            assertThat(panel.list("Projects")).isVisible();
            // the chosen project: Details and Users side by side, no tabs
            assertThat(panel.details().locator("h3").first()).isVisible();
        });
        return panel;
    }

    @Test
    void a_project_is_added_with_a_user_changed_and_deleted(TestProject project, Page page) {
        String name = project.name() + "-n";
        MasterDetailPage panel = openProjects(page, project);

        panel.add("Projects");
        panel.fill(Map.of("Name", name, "Description", "of the e2e tests"));
        panel.openTab("Users");
        panel.details().getByPlaceholder("Search").fill(Env.SUPER_USER);
        Screenshots.step("Check " + Env.SUPER_USER, () -> panel.rows()
                .filter(new Locator.FilterOptions().setHas(page.getByRole(AriaRole.GRIDCELL,
                        new Page.GetByRoleOptions().setName(Env.SUPER_USER).setExact(true))))
                .getByRole(AriaRole.CHECKBOX).check());
        panel.save();
        ManagedProject added = find(project, name);
        assertThat(panel.tab("Users")).hasText("Users (1)");

        panel.edit();
        panel.openTab("Details");
        panel.checkField("Public");
        panel.save();
        ManagedProject changed = find(project, name);

        Screenshots.step("Delete the empty project " + name, () -> {
            panel.button("Delete").click();
            panel.question().getByRole(AriaRole.TEXTBOX).fill(name);
            Screenshots.screenshot("name typed");
            panel.question().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Delete")).click();
            assertThat(panel.question().getByRole(AriaRole.TEXTBOX)).isHidden();
        });

        verifyAll(v -> v
                .that("a user", added.usersIds.size(), 1)
                .that("enabled", added.enabled, true)
                .that("public", changed.publicVisible, true)
                .that("the users stay", changed.usersIds, added.usersIds)
                .that("deleted", project.management().projects().list().stream().anyMatch(item -> item.name.equals(name)), false));
    }

    @Test
    void a_project_with_content_can_not_be_deleted(TestProject project, Page page) {
        project.createBucket("orders");
        MasterDetailPage panel = openProjects(page, project);
        panel.list("Projects").getByPlaceholder("Search").fill(project.name());
        panel.choose("Projects", project.name());

        assertThat(panel.button("Clear project")).isEnabled();
        assertThat(panel.button("Delete")).isDisabled();
    }

    private static ManagedProject find(TestProject project, String name) {
        return project.management().projects().list().stream().filter(item -> item.name.equals(name)).findFirst().orElseThrow();
    }

    @Test
    void the_dataset_menu_opens_from_the_menu_of_a_project(TestProject project, Page page) {
        Locator list = openProjects(page, project).list("Projects");
        list.getByPlaceholder("Search").fill(project.name());
        Locator cell = list.getByRole(AriaRole.GRIDCELL, new Locator.GetByRoleOptions().setName(MasterDetailPage.listName(project.name())));

        assertThat(cell).isVisible();
        // filtered already: the row has moved to its place
        assertThat(list.getByRole(AriaRole.GRIDCELL)).hasCount(1);
        // now: with a menu open the rest of the page is hidden from the roles
        var place = cell.boundingBox();
        Screenshots.step("Right click the project", () -> {
            cell.click(new Locator.ClickOptions().setButton(MouseButton.RIGHT));
            assertThat(page.getByRole(AriaRole.MENUITEM).filter(new Locator.FilterOptions().setHasText("Clear project"))).isVisible();
        });
        Screenshots.step("Choose Import / Export dataset", () -> {
            page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName("Import / Export dataset")).click();
            assertThat(page.getByRole(AriaRole.MENUITEM)).hasCount(2);
        });
        var menu = page.getByRole(AriaRole.MENU).boundingBox();
        verifyAll(v -> v
                .that("the next menu opens at the cell", menu.y >= place.y && menu.y <= place.y + place.height
                        && menu.x >= place.x && menu.x <= place.x + place.width, true));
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
