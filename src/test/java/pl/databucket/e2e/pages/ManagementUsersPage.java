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
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Json.obj;

/** Management > Users (SUPER). */
public final class ManagementUsersPage {

    private final Page page;

    public ManagementUsersPage(Page page) {
        this.page = page;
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
            assertThat(page.getByRole(AriaRole.ROW, new Page.GetByRoleOptions().setName(Pattern.compile("^\\d+ "))).first())
                    .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(60_000));
            page.waitForLoadState(LoadState.NETWORKIDLE);
        });
    }

    public void search(String text) {
        Screenshots.step("Search \"" + text + "\"", () -> page.getByPlaceholder("Search").fill(text));
    }

    /** Sorts the list by the id, the oldest accounts first (it starts sorted by the name). */
    public void sortById() {
        Screenshots.step("Sort by Id", () -> {
            // by its text: the name gets "Sort" of the button shown under the mouse
            Locator header = page.getByRole(AriaRole.COLUMNHEADER)
                    .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^Id$")));
            header.click();
            assertThat(header).hasAttribute("aria-sort", "ascending");
        });
    }

    /** The row of the user: its text starts with the id, Enabled (Yes / No, not in every version) and the name (other cells, e.g. Created by, may hold names too).
     * The name is escaped by hand: Pattern.quote (\Q...\E) doesn't work in the JavaScript regex of Playwright. */
    public Locator row(String username) {
        return page.getByRole(AriaRole.ROW, new Page.GetByRoleOptions()
                .setName(Pattern.compile("^\\d+ (?:(?:Yes|No) )?" + username.replaceAll("[\\W]", "\\\\$0") + "(\\s|$)")));
    }

    public Locator dialog() {
        return page.getByRole(AriaRole.DIALOG);
    }

    public Locator deleteButton() {
        return dialog().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Delete").setExact(true));
    }

    public void openDelete(String username) {
        Screenshots.step("Delete user " + username, () -> {
            // the actions of the selected row are in the toolbar of the table
            row(username).getByRole(AriaRole.GRIDCELL).first().click();
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Delete").setExact(true)).click();
            assertThat(dialog().getByRole(AriaRole.HEADING, new Locator.GetByRoleOptions().setName("Delete user"))).isVisible();
        });
    }

    public void confirmName(String text) {
        Screenshots.step("Type \"" + text + "\" to confirm", () -> dialog().getByRole(AriaRole.TEXTBOX).fill(text));
    }

    public void delete() {
        Screenshots.step("Click Delete", () -> deleteButton().click());
    }

    /** The row being added or edited (the one with Save and Cancel). */
    public Locator editor() {
        return page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions()
                .setHas(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save"))));
    }

    /** Adds a user in the row editor (name and description) and clicks Save; the row stays open if it is refused. */
    public void add(String username, String description) {
        Screenshots.step("Add the user " + username, () -> {
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Add").setExact(true)).click();
            Locator row = editor();
            row.getByRole(AriaRole.TEXTBOX, new Locator.GetByRoleOptions().setName("Name")).fill(username);
            row.getByRole(AriaRole.TEXTBOX, new Locator.GetByRoleOptions().setName("Description")).fill(description);
            Screenshots.screenshot("filled");
            save();
        });
    }

    /** Clicks Save of a new user and waits for the server's answer (accepted or refused). */
    public void save() {
        Screenshots.step("Click Save", () -> waitForPost(() ->
                editor().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save")).click()));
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
