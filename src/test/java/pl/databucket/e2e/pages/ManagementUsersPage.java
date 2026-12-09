package pl.databucket.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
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
            page.waitForLoadState(LoadState.NETWORKIDLE);
        });
    }

    public void search(String text) {
        Screenshots.step("Search \"" + text + "\"", () -> page.getByPlaceholder("Search").fill(text));
    }

    /** The row of the user: its text starts with the id and the name (other cells, e.g. Created by, may hold names too).
     * The name is escaped by hand: Pattern.quote (\Q...\E) doesn't work in the JavaScript regex of Playwright. */
    public Locator row(String username) {
        return page.getByRole(AriaRole.ROW, new Page.GetByRoleOptions()
                .setName(Pattern.compile("^\\d+ " + username.replaceAll("[\\W]", "\\\\$0") + "(\\s|$)")));
    }

    public Locator dialog() {
        return page.getByRole(AriaRole.DIALOG);
    }

    public Locator deleteButton() {
        return dialog().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Delete").setExact(true));
    }

    public void openDelete(String username) {
        Screenshots.step("Delete user " + username, () -> {
            row(username).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Delete").setExact(true)).click();
            assertThat(dialog().getByRole(AriaRole.HEADING, new Locator.GetByRoleOptions().setName("Delete user"))).isVisible();
        });
    }

    public void confirmName(String text) {
        Screenshots.step("Type \"" + text + "\" to confirm", () -> dialog().getByRole(AriaRole.TEXTBOX).fill(text));
    }

    public void delete() {
        Screenshots.step("Click Delete", () -> deleteButton().click());
    }

    public void closeDialog() {
        Screenshots.step("Close the dialog", () -> {
            dialog().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Close").setExact(true)).click();
            assertThat(dialog()).isHidden();
        });
    }
}
