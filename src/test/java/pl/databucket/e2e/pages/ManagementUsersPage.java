package pl.databucket.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.LoadState;
import pl.databucket.e2e.support.Env;
import pl.databucket.e2e.support.Json;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.TestProject;

import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Json.obj;

/** Management > Users (SUPER): the list of the names and the chosen user in tabs (MasterDetailPage). */
public final class ManagementUsersPage {

    private static final String TITLE = "Users";

    private final Page page;
    private final MasterDetailPage panel;

    public ManagementUsersPage(Page page) {
        this.page = page;
        this.panel = new MasterDetailPage(page);
    }

    /** The list and the chosen user, with what every such page has. */
    public MasterDetailPage panel() {
        return panel;
    }

    /** Opens the page as the SUPER user of the project, without the login form (as ProjectPage.openAs). */
    public void openAsSuper(TestProject project) {
        Screenshots.step("Open Management > Users as " + Env.SUPER_USER, () -> {
            Map<String, Object> session = obj(
                    "user-name", Env.SUPER_USER,
                    "token", project.superToken(),
                    "roles", "SUPER,ADMIN,MEMBER,ROBOT");
            page.addInitScript("""
                    (values => {
                      if (sessionStorage.getItem('e2e-session')) return;
                      sessionStorage.setItem('e2e-session', '1');
                      for (const [name, value] of Object.entries(values)) localStorage.setItem(name, value);
                    })(%s);
                    """.formatted(Json.write(session)));
            page.navigate("/management/users");
            assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Users"))).isVisible();
            // the list of the users is there (it takes long with many accounts): the page isn't ready for a new user before
            assertThat(panel.list(TITLE).locator(".MuiDataGrid-row").first())
                    .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(60_000));
            page.waitForLoadState(LoadState.NETWORKIDLE);
        });
    }

    public void search(String text) {
        Screenshots.step("Search \"" + text + "\"", () -> panel.list(TITLE).getByPlaceholder("Search").fill(text));
    }

    /** The name of the user in the list. */
    public Locator row(String username) {
        return panel.list(TITLE).getByRole(AriaRole.GRIDCELL, new Locator.GetByRoleOptions().setName(MasterDetailPage.listName(username)));
    }

    public void choose(String username) {
        panel.choose(TITLE, username);
    }

    public Locator dialog() {
        return page.getByRole(AriaRole.DIALOG);
    }

    public Locator deleteButton() {
        return dialog().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Delete").setExact(true));
    }

    public void openDelete(String username) {
        Screenshots.step("Delete user " + username, () -> {
            choose(username);
            panel.button("Delete").click();
            assertThat(dialog().getByRole(AriaRole.HEADING, new Locator.GetByRoleOptions().setName("Delete user"))).isVisible();
        });
    }

    public void confirmName(String text) {
        Screenshots.step("Type \"" + text + "\" to confirm", () -> dialog().getByRole(AriaRole.TEXTBOX).fill(text));
    }

    public void delete() {
        Screenshots.step("Click Delete", () -> deleteButton().click());
    }

    /** Save of the added or edited user: shown as long as it is edited. */
    public Locator editor() {
        return panel.saveItem();
    }

    /** Adds a user (name and description) and clicks Save; the user stays edited if it is refused. */
    public void add(String username, String description) {
        Screenshots.step("Add the user " + username, () -> {
            panel.add(TITLE);
            panel.fill(Map.of("Name", username, "Description", description));
            Screenshots.screenshot("filled");
            save();
        });
    }

    /** Clicks Save of a new user and waits for the server's answer (accepted or refused). */
    public void save() {
        Screenshots.step("Click Save", () -> waitForPost(() -> editor().click()));
    }

    // a busy server may answer later than an assertion waits, and what the test reads next depends on the answer
    private void waitForPost(Runnable click) {
        page.waitForResponse(response -> response.request().method().equals("POST")
                && response.url().contains("/api/manage/users"), click);
    }

    /** The dialog offering to restore a deleted user (3.29.3). */
    public Locator restoreDialog() {
        return page.getByRole(AriaRole.DIALOG).filter(new Locator.FilterOptions()
                .setHas(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Restore user"))));
    }

    /** Clicks Restore and waits until the server has restored the user. */
    public void restore() {
        Screenshots.step("Click Restore", () -> {
            waitForPost(() -> restoreDialog().getByRole(AriaRole.BUTTON,
                    new Locator.GetByRoleOptions().setName("Restore").setExact(true)).click());
            assertThat(restoreDialog()).isHidden();
        });
    }

    public void cancelRestore() {
        Screenshots.step("Click Cancel", () -> {
            restoreDialog().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel").setExact(true)).click();
            assertThat(restoreDialog()).isHidden();
        });
    }

    public void closeDialog() {
        Screenshots.step("Close the dialog", () -> {
            dialog().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Close").setExact(true)).click();
            assertThat(dialog()).isHidden();
        });
    }
}
