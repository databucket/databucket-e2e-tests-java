package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.client.Settings;
import pl.databucket.e2e.model.Team;
import pl.databucket.e2e.pages.MasterDetailPage;
import pl.databucket.e2e.pages.ProjectPage;
import pl.databucket.e2e.pages.SettingsPage;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;
import pl.databucket.e2e.support.UserKey;

import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Json.obj;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.UserKey.MEMBER;
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verify;
import static pl.databucket.e2e.support.Verify.verifyAll;

/** Settings &gt; Teams: the list of the teams and the chosen one with its users (as ADMIN), read back through the API. */
@UiSuite
@Area(Area.SETTINGS)
@DisplayName("Settings: Teams")
class SettingsTeamsTest {

    private static final String TEAMS = "Teams";

    private static Settings settings(TestProject project) {
        return project.as(ADMIN).settings();
    }

    private static long userId(TestProject project, UserKey key) {
        return settings(project).users().list().stream()
                .filter(user -> user.username.equals(project.user(key).username())).map(user -> user.id).findFirst().orElseThrow();
    }

    private static MasterDetailPage open(TestProject project, Page page) {
        new ProjectPage(page).openAs(project, ADMIN, "/settings/teams");
        new SettingsPage(page).waitUntilLoaded(TEAMS);
        return new MasterDetailPage(page);
    }

    @Test
    void adds_a_team_with_the_member(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page);
        String member = project.user(MEMBER).username();

        ui.add(TEAMS);
        ui.fill(obj("Name", "QA", "Description", "testers"));
        ui.openTab("Users");
        ui.check(member, true);
        ui.save();

        verifyAll(v -> v
                .check("the new team is in the list", () -> assertThat(ui.list(TEAMS)).containsText("QA"))
                .check("the tab says one user", () -> assertThat(ui.tab("Users")).hasText("Users (1)"))
                .check("only the member is shown", () -> assertThat(ui.rows()).hasCount(1))
                .check("the member is shown", () -> assertThat(ui.row(member)).isVisible()));
        Team team = settings(project).teams().list().get(0);
        verifyAll(v -> v
                .that("name", team.name, "QA")
                .that("description", team.description, "testers")
                .that("usersIds", team.usersIds, Set.of(userId(project, MEMBER))));
    }

    @Test
    @DisplayName("the users of the chosen team are shown; one save changes its fields and users")
    void changes_the_fields_and_the_users_at_once(TestProject project, Page page) {
        settings(project).teams().create(new Team().name("Backend").usersIds(Set.of(userId(project, ADMIN))));
        settings(project).teams().create(new Team().name("QA").usersIds(Set.of(userId(project, MEMBER))));
        String admin = project.user(ADMIN).username();
        String member = project.user(MEMBER).username();
        MasterDetailPage ui = open(project, page);

        ui.openTab("Users");
        check("the first team is chosen: its user", () -> assertThat(ui.row(admin)).isVisible());
        ui.choose(TEAMS, "QA");
        verifyAll(v -> v
                .check("the user of QA", () -> assertThat(ui.row(member)).isVisible())
                .check("nobody else", () -> assertThat(ui.rows()).hasCount(1)));

        ui.edit();
        check("the users of the team are at the top", () -> assertThat(ui.rows().first()).containsText(member));
        ui.check(member, false);
        ui.check(admin, true);
        ui.openTab("Details");
        ui.fill(obj("Description", "testers"));
        ui.save();

        check("the description", () -> assertThat(ui.field("Description")).hasValue("testers"));
        Team team = settings(project).teams().list().stream().filter(t -> t.name.equals("QA")).findFirst().orElseThrow();
        verifyAll(v -> v
                .that("description", team.description, "testers")
                .that("usersIds", team.usersIds, Set.of(userId(project, ADMIN))));
    }

    @Test
    void the_question_mark_says_what_teams_are_for(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page);

        ui.list(TEAMS).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("About Teams")).hover();

        check("the description", () -> assertThat(page.getByRole(AriaRole.TOOLTIP)).containsText("Teams give access to many users at once"));
    }

    @Test
    void asks_before_the_changes_are_lost(TestProject project, Page page) {
        settings(project).teams().create(new Team().name("Backend"));
        settings(project).teams().create(new Team().name("QA"));
        MasterDetailPage ui = open(project, page);

        ui.edit();
        ui.fill(obj("Description", "unsaved"));
        ui.choose(TEAMS, "QA");
        check("the question", () -> assertThat(ui.question()).containsText("Discard the changes?"));
        ui.answer("Keep editing");
        check("what was typed is kept", () -> assertThat(ui.field("Description")).hasValue("unsaved"));

        ui.choose(TEAMS, "QA");
        ui.answer("Discard");
        verifyAll(v -> v
                .check("the edit is closed", () -> assertThat(ui.button("Save")).isHidden())
                .check("QA is shown", () -> assertThat(ui.details()).containsText("QA"))
                .that("nothing saved", settings(project).teams().list().stream().allMatch(t -> !"unsaved".equals(t.description)), true));
    }

    @Test
    void a_team_needs_a_name(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page);

        ui.add(TEAMS);
        ui.openTab("Users");
        ui.click("Save");

        verifyAll(v -> v
                .check("the tab with the mistake is opened", () -> assertThat(ui.tab("Details")).hasAttribute("aria-selected", "true"))
                .check("the field says what is wrong", () -> assertThat(ui.details()).containsText("Required"))
                .that("nothing saved", settings(project).teams().list().size(), 0));

        ui.fill(obj("Name", "QA"));
        ui.save();
        verify("the team is saved", settings(project).teams().list().get(0).name, "QA");
    }

    @Test
    void deletes_a_team_after_a_question(TestProject project, Page page) {
        settings(project).teams().create(new Team().name("Backend"));
        settings(project).teams().create(new Team().name("QA"));
        MasterDetailPage ui = open(project, page);

        ui.click("Delete");
        check("the question names the team", () -> assertThat(ui.details()).containsText("Delete the team \"Backend\"?"));
        ui.click("Delete");

        check("the other team is shown", () -> assertThat(ui.button("Edit")).isVisible());
        verifyAll(v -> v
                .check("Backend isn't in the list", () -> assertThat(ui.list(TEAMS)).not().containsText("Backend"))
                .that("one team left", settings(project).teams().list().stream().map(t -> t.name).toList(), java.util.List.of("QA")));
    }
}
