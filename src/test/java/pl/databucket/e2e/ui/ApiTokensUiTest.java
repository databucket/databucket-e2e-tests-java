package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.client.Search;
import pl.databucket.e2e.pages.MasterDetailPage;
import pl.databucket.e2e.pages.ProjectPage;
import pl.databucket.e2e.pages.SettingsPage;
import pl.databucket.e2e.support.Api;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;

import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.UserKey.AGENT;
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verify;
import static pl.databucket.e2e.support.Verify.verifyAll;

/** Settings &gt; Users &gt; API tokens (as ADMIN): a token of the agent is created, shown once, used and revoked. */
@UiSuite
@Area(Area.SETTINGS)
@DisplayName("Settings: API tokens")
class ApiTokensUiTest {

    private static final String USERS = "Users";

    record Login(String login) {
    }

    @Test
    void an_admin_creates_a_token_of_the_agent_and_revokes_it(TestProject project, Page page) {
        project.createBucket("orders");
        String agent = project.user(AGENT).username();
        new ProjectPage(page).openAs(project, ADMIN, "/settings/users");
        new SettingsPage(page).waitUntilLoaded(USERS);
        MasterDetailPage ui = new MasterDetailPage(page);

        ui.choose(USERS, agent);
        ui.openTab("API tokens");
        Locator dialog = page.getByRole(AriaRole.DIALOG);
        String token = Screenshots.step("Create the token 'Claude Code' valid for 30 days", () -> {
            ui.button("Create token").click();
            dialog.getByLabel("Name").fill("Claude Code");
            dialog.getByRole(AriaRole.COMBOBOX, new Locator.GetByRoleOptions().setName("Valid for")).click();
            page.getByRole(AriaRole.OPTION, new Page.GetByRoleOptions().setName("30 days").setExact(true)).click();
            dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Create").setExact(true)).click();
            Locator shown = dialog.getByRole(AriaRole.TEXTBOX, new Locator.GetByRoleOptions().setName("API token"));
            assertThat(shown).hasValue(java.util.regex.Pattern.compile("^dbk_"));
            Screenshots.screenshot("the token shown once");
            String value = shown.inputValue();
            dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Done")).click();
            return value;
        });

        verifyAll(v -> v
                .check("the token is in the list", () -> assertThat(ui.row("Claude Code")).isVisible())
                .check("only its beginning is shown", () -> assertThat(ui.row("Claude Code")).containsText(token.substring(0, 10) + "…"))
                .check("the token itself is not on the page", () -> assertThat(page.locator("body")).not().containsText(token)));

        Api withToken = new Api("agent").withToken(token);
        verify("status of a call with the token", withToken.bucket("orders", Login.class).tryFind(Search.all()).status(), 200);

        Screenshots.step("Revoke the token", () -> {
            ui.button("Revoke Claude Code").click();
            // under the open dialog the table is hidden from getByRole, so "no such row" holds before the server has answered
            page.waitForResponse(response -> response.request().method().equals("DELETE") && response.url().contains("/api-tokens/"),
                    dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Revoke").setExact(true))::click);
            assertThat(ui.row("Claude Code")).hasCount(0);
        });

        long agentId = project.as(ADMIN).settings().users().list().stream()
                .filter(u -> u.username.equals(agent)).findFirst().orElseThrow().id;
        verifyAll(v -> v
                .that("status of a call with the revoked token", withToken.bucket("orders", Login.class).tryFind(Search.all()).status(), 401)
                .that("tokens of the agent", project.as(ADMIN).get("/api/users/" + agentId + "/api-tokens", call().expect(200))
                        .<List<String>>path("name"), List.of()));
        check("the list says no tokens", () -> assertThat(page.getByText("The user has no API tokens.")).isVisible());
    }
}
