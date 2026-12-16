package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.client.BucketApi;
import pl.databucket.e2e.client.Change;
import pl.databucket.e2e.client.Search;
import pl.databucket.e2e.model.DataRow;
import pl.databucket.e2e.pages.DataHistoryDialog;
import pl.databucket.e2e.pages.ProjectPage;
import pl.databucket.e2e.pages.RichFilterDialog;
import pl.databucket.e2e.pages.TaskExecutionDialog;
import pl.databucket.e2e.support.Api;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;
import static pl.databucket.e2e.client.Rules.rule;
import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.Json.obj;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.UserKey.MEMBER;
import static pl.databucket.e2e.support.UserKey.ROBOT;
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verify;
import static pl.databucket.e2e.support.Verify.verifyAll;

/** The actions of the data grid on its rows: edit, delete, reserve, history, details, sort, rich filter. */
@UiSuite
@Area(Area.DATA)
@DisplayName("Data grid actions")
@SuppressWarnings({"rawtypes", "unchecked"})
class DataGridActionsTest {

    private static final String BUCKET = "orders";
    // inserted in an order other than by name, so that sorting by Customer differs from sorting by id
    @BeforeEach
    void data(TestProject project) {
        long bucketId = project.createBucket(BUCKET);
        project.createView(bucketId, "all orders", obj("customer", "Customer", "status", "Status"));
        orders(project).insertAll(
                Map.of("customer", "Bob", "status", "PAID"),
                Map.of("customer", "Carol", "status", "NEW"),
                Map.of("customer", "Alice", "status", "NEW"));
    }

    private static BucketApi<Map> orders(TestProject project) {
        return project.as(ROBOT).bucket(BUCKET, Map.class);
    }

    private static DataRow<Map> rowOf(TestProject project, String customer) {
        List<DataRow<Map>> rows = orders(project).find(Search.where(rule("$.customer", "==", customer))).data();
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static ProjectPage open(TestProject project, Page page) {
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);
        ui.openBucket(BUCKET);
        return ui;
    }

    @Test
    void edits_a_row_in_the_grid(TestProject project, Page page) {
        ProjectPage ui = open(project, page);

        ui.editRow("Bob", obj("Status", "SHIPPED"));

        check("Bob: SHIPPED", () -> assertThat(ui.row("Bob")).containsText("SHIPPED"));
        DataRow<Map> bob = rowOf(project, "Bob");
        verifyAll(v -> v
                .that("properties", bob.properties(), Map.of("customer", "Bob", "status", "SHIPPED"))
                .that("modifiedBy", bob.modifiedBy(), project.user(MEMBER).username()));
    }

    @Test
    void deletes_a_row_after_the_question(TestProject project, Page page) {
        ProjectPage ui = open(project, page);

        ui.deleteRow("Bob");

        verifyAll(v -> v
                .check("Bob is gone", () -> assertThat(ui.row("Bob")).isHidden())
                .check("pagination: 1-2 of 2", () -> assertThat(ui.pagination()).hasText("1–2 of 2")));
        verifyAll(v -> v
                .that("count", orders(project).count(Search.all()), 2)
                .check("no row of Bob", () -> assertThat(rowOf(project, "Bob")).isNull()));
    }

    @Test
    void reserves_and_releases_the_selected_rows(TestProject project, Page page) {
        ProjectPage ui = open(project, page);
        String member = project.user(MEMBER).username();

        ui.select("Alice", "Carol");
        ui.reserveSelected(true);

        verifyAll(v -> v
                .check("the message says 2 rows reserved", () -> assertThat(ui.message()).containsText("Reserved 2 data row(s)"))
                .check("Alice: owner is the member", () -> assertThat(ui.row("Alice")).containsText(member))
                .check("Carol: owner is the member", () -> assertThat(ui.row("Carol")).containsText(member))
                .check("Bob: no owner", () -> assertThat(ui.row("Bob")).not().containsText(member)));
        DataRow<Map> alice = rowOf(project, "Alice");
        DataRow<Map> bob = rowOf(project, "Bob");
        verifyAll(v -> v
                .that("Alice reserved", alice.reserved(), true)
                .that("Alice owner", alice.owner(), member)
                .that("Bob reserved", bob.reserved(), false));

        ui.select("Alice");
        ui.reserveSelected(false);

        check("Alice: no owner", () -> assertThat(ui.row("Alice")).not().containsText(member));
        verifyAll(v -> v
                .that("Alice reserved", rowOf(project, "Alice").reserved(), false)
                .that("Carol reserved", rowOf(project, "Carol").reserved(), true));
    }

    @Test
    void reserves_and_releases_a_row(TestProject project, Page page) {
        ProjectPage ui = open(project, page);
        String member = project.user(MEMBER).username();

        ui.reserveRow("Alice", true);

        check("Alice: owner is the member", () -> assertThat(ui.row("Alice")).containsText(member));
        check("the action is Release at once", () -> assertThat(ui.selectionButton("Release"))
                .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(1_000)));
        verifyAll(v -> v
                .that("Alice owner", rowOf(project, "Alice").owner(), member)
                .that("Bob reserved", rowOf(project, "Bob").reserved(), false));

        ui.reserveRow("Alice", false);

        check("Alice: no owner", () -> assertThat(ui.row("Alice")).not().containsText(member));
        verify("Alice reserved", rowOf(project, "Alice").reserved(), false);
    }

    @Test
    void the_right_button_opens_the_actions_of_a_row(TestProject project, Page page) {
        ProjectPage ui = open(project, page);
        String member = project.user(MEMBER).username();

        List<String> items = ui.rowMenu("Alice", "Customer");
        verifyAll(v -> v
                .that("first", items.get(0), "Reserve")
                .that("has the details", items.contains("Data details"), true)
                .that("has the deletion", items.contains("Delete"), true)
                .that("last", items.get(items.size() - 1), "Copy Customer"));

        ui.chooseInRowMenu("Reserve");
        check("Alice: owner is the member", () -> assertThat(ui.row("Alice")).containsText(member));
        check("Bob: no owner", () -> assertThat(ui.row("Bob")).not().containsText(member));

        // the Chromium of the tests refuses the clipboard without it
        page.context().grantPermissions(List.of("clipboard-read", "clipboard-write"));
        ui.rowMenu("Bob", "Customer");
        ui.chooseInRowMenu("Copy Customer");
        check("the message says it is copied", () -> assertThat(ui.message()).containsText("Customer copied"));
        verify("the clipboard", page.evaluate("navigator.clipboard.readText()"), "Bob");
    }

    @Test
    void the_right_button_on_a_selected_row_is_for_all_the_selected_ones(TestProject project, Page page) {
        ProjectPage ui = open(project, page);

        ui.select("Alice", "Carol");
        verify("items", ui.rowMenu("Alice", "Customer").subList(0, 2), List.of("2 rows selected", "Copy as Markdown table"));
        ui.chooseInRowMenu("Reserve");

        check("the message says 2 rows reserved", () -> assertThat(ui.message()).containsText("Reserved 2 data row(s)"));

        // the page is loaded again, which clears the selection: not while the next row is being selected
        assertThat(ui.main().getByText("2 rows selected")).isHidden();
        // the row clicked isn't one of the selected
        ui.select("Alice");
        ui.rowMenu("Carol", "Customer");
        ui.chooseInRowMenu("Release");
        check("the message is of the row alone", () -> assertThat(ui.message()).containsText("released"));
        verifyAll(v -> v
                .that("Alice reserved", rowOf(project, "Alice").reserved(), true)
                .that("Carol reserved", rowOf(project, "Carol").reserved(), false));
    }

    @Test
    void deletes_the_selected_rows_after_the_question(TestProject project, Page page) {
        ProjectPage ui = open(project, page);

        ui.select("Alice", "Bob");
        ui.deleteSelected();

        verifyAll(v -> v
                .check("the message says 2 rows removed", () -> assertThat(ui.message()).containsText("Removed 2 data row(s)"))
                .check("pagination: 1-1 of 1", () -> assertThat(ui.pagination()).hasText("1–1 of 1"))
                .check("Carol is shown", () -> assertThat(ui.row("Carol")).isVisible()));
        verify("rows left", orders(project).properties(Search.all()), List.of(Map.of("customer", "Carol", "status", "NEW")));
    }

    @Test
    void shows_the_history_of_a_row(TestProject project, Page page) {
        long bobId = rowOf(project, "Bob").id();
        orders(project).update(Change.set("$.status", "SHIPPED"), bobId);
        ProjectPage ui = open(project, page);

        DataHistoryDialog history = ui.openHistory("Bob");

        String robot = project.user(ROBOT).username();
        verifyAll(v -> v
                .check("the title has the id", () -> assertThat(history.dialog()).containsText("Data history [Id: " + bobId + "]"))
                .check("2 changes: insert and update", () -> assertThat(history.changes()).hasCount(2))
                .check("both by the robot", () -> assertThat(history.changes().filter(
                        new Locator.FilterOptions().setHasText(robot))).hasCount(2)));
    }

    @Test
    void shows_the_details_of_a_row(TestProject project, Page page) {
        long aliceId = rowOf(project, "Alice").id();
        ProjectPage ui = open(project, page);

        Locator details = ui.openDetails("Alice");

        verifyAll(v -> v
                .check("the id", () -> assertThat(details.locator("td, [role=gridcell]")
                        .first()).hasText(String.valueOf(aliceId)))
                .check("created by the robot", () -> assertThat(details).containsText(project.user(ROBOT).username()))
                .check("the properties as JSON: customer", () -> assertThat(details).containsText("\"customer\": \"Alice\""))
                .check("the properties as JSON: status", () -> assertThat(details).containsText("\"status\": \"NEW\"")));
    }

    @Test
    void sorts_by_a_column(TestProject project, Page page) {
        ProjectPage ui = open(project, page);
        verify("by id descending (the view's sort)", customers(ui, page, List.of("Alice", "Carol", "Bob")),
                List.of("Alice", "Carol", "Bob"));

        ui.sortBy("Customer");
        verify("by Customer ascending", customers(ui, page, List.of("Alice", "Bob", "Carol")), List.of("Alice", "Bob", "Carol"));

        ui.sortBy("Customer");
        verify("by Customer descending", customers(ui, page, List.of("Carol", "Bob", "Alice")), List.of("Carol", "Bob", "Alice"));
    }

    // the customers of the grid once they are the expected ones (the grid reloads), or after 10 s as they are
    private static List<String> customers(ProjectPage ui, Page page, List<String> expected) {
        long until = System.currentTimeMillis() + 10_000;
        List<String> shown = ui.column("Customer");
        while (!shown.equals(expected) && System.currentTimeMillis() < until) {
            page.waitForTimeout(200);
            shown = ui.column("Customer");
        }
        return shown;
    }

    @Test
    void filters_with_a_rule_of_the_rich_filter(TestProject project, Page page) {
        long bobId = rowOf(project, "Bob").id();
        ProjectPage ui = open(project, page);

        RichFilterDialog filter = ui.openRichFilter();
        filter.addNumberRule("Id", bobId);
        check("1 data row matches", () -> assertThat(filter.matches()).hasText("1 data row matches the rules"));
        filter.showApiRequest();
        check("the API request has the rule", () -> assertThat(filter.apiBody())
                .containsText("\"id\", \"==\", " + bobId));
        filter.apply();
        filter.close();

        verifyAll(v -> v
                .check("pagination: 1-1 of 1", () -> assertThat(ui.pagination()).hasText("1–1 of 1"))
                .check("Bob is shown", () -> assertThat(ui.row("Bob")).isVisible())
                .check("Alice is hidden", () -> assertThat(ui.row("Alice")).isHidden()));
    }

    @Test
    void the_rich_filter_counts_the_rows_of_the_rules_as_they_are_now(TestProject project, Page page) {
        long bobId = rowOf(project, "Bob").id();
        ProjectPage ui = open(project, page);
        // the answer for the dialog just opened (no rules) comes after the one for the rule
        List<Route> held = new ArrayList<>();
        page.route("**/get?limit=0", route -> {
            if (held.isEmpty()) held.add(route);
            else route.resume();
        });

        RichFilterDialog filter = ui.openRichFilter();
        page.waitForCondition(() -> !held.isEmpty());
        filter.addNumberRule("Id", bobId);
        check("1 data row matches", () -> assertThat(filter.matches()).hasText("1 data row matches the rules"));
        Screenshots.step("The late answer: 3 rows without the rule", () -> {
            page.waitForResponse("**/get?limit=0", () -> held.get(0).resume());
            page.waitForTimeout(500);
        });

        check("still 1 data row", () -> assertThat(filter.matches()).hasText("1 data row matches the rules"));
    }

    @Test
    void the_search_finds_the_rows_by_their_users(TestProject project, Page page) {
        // all the rows are created by the robot
        long bobId = rowOf(project, "Bob").id();
        project.as(ADMIN).bucket(BUCKET, Map.class).update(Change.set("$.status", "SENT"), bobId);
        project.as(MEMBER).bucket(BUCKET, Map.class).reserve(Search.where(rule("$.customer", "==", "Carol")));
        ProjectPage ui = open(project, page);

        // a part of the name in capitals
        ui.search(project.user(ADMIN).username().substring(4).toUpperCase());
        verifyAll(v -> v
                .check("modified by the admin: 1 row", () -> assertThat(ui.pagination()).hasText("1–1 of 1"))
                .check("Bob", () -> assertThat(ui.row("Bob")).isVisible()));
        ui.search(project.user(MEMBER).username());
        verifyAll(v -> v
                .check("reserved by the member: Carol", () -> assertThat(ui.row("Carol")).isVisible())
                .check("1 row", () -> assertThat(ui.pagination()).hasText("1–1 of 1")));
        ui.search(project.user(ROBOT).username());
        check("created by the robot: 3 rows", () -> assertThat(ui.pagination()).hasText("1–3 of 3"));
    }

    @Test
    void the_number_of_matching_rows_is_shown_once_it_is_known(TestProject project, Page page) {
        long bobId = rowOf(project, "Bob").id();
        ProjectPage ui = open(project, page);
        List<Route> held = new ArrayList<>();
        page.route(url -> url.contains("limit=0"), held::add);

        RichFilterDialog filter = ui.openRichFilter();
        page.waitForCondition(() -> held.size() == 1);
        check("Data filter: no number before the answer", () -> assertThat(filter.matches()).hasCount(0));
        page.unrouteAll();
        held.get(0).resume();
        check("Data filter: 3 rows", () -> assertThat(filter.matches()).hasText("3 data rows match the rules"));
        filter.addNumberRule("Id", bobId + 1000);
        check("Data filter: 0 rows", () -> assertThat(filter.matches()).hasText("0 data rows match the rules"));
        page.keyboard().press("Escape");
        assertThat(page.getByRole(AriaRole.DIALOG)).hasCount(0);

        held.clear();
        page.route(url -> url.contains("limit=0"), held::add);
        TaskExecutionDialog tasks = ui.openTaskExecution();
        page.waitForCondition(() -> held.size() == 1);
        check("Task execution: no number before the answer", () -> assertThat(tasks.matches()).hasCount(0));
        tasks.chooseAction("Reserve data");
        page.waitForCondition(() -> held.size() == 2);
        Screenshots.step("The late answer: all rows, not the free ones", () -> {
            page.waitForResponse("**/get?limit=0", () -> held.get(0).resume());
            page.waitForTimeout(500);
        });
        check("Task execution: still no number", () -> assertThat(tasks.matches()).hasCount(0));
        held.get(1).resume();
        check("Task execution: 3 free rows", () -> assertThat(tasks.matches()).hasText("3 free data rows match the rules"));
    }

    @Test
    void the_line_of_the_active_tab_lies_on_the_bottom_of_the_title(TestProject project, Page page) {
        // a saved task with a saved filter: both dialogs have the button with their list in the title
        Api admin = project.quietly(ADMIN);
        long filterId = admin.post("/api/filters", call().body(obj("name", "new orders",
                "configuration", obj("properties", List.of()))).expect(201)).<Number>path("id").longValue();
        long bucketId = admin.get("/api/buckets", call().expect(200)).<List<Number>>path("id").get(0).longValue();
        admin.post("/api/tasks", call().body(obj("name", "pay", "filterId", filterId, "bucketsIds", List.of(bucketId),
                "configuration", obj("properties", List.of(), "actions", obj("type", "remove")))).expect(201));
        ProjectPage ui = open(project, page);

        ui.openRichFilter();
        lineOnTheBottom(page, "Data filter", "Select filter");
        page.keyboard().press("Escape");
        assertThat(page.getByRole(AriaRole.DIALOG)).hasCount(0);

        ui.openTaskExecution();
        lineOnTheBottom(page, "Task execution", "Select task");
    }

    private static void lineOnTheBottom(Page page, String dialog, String list) {
        Locator title = page.locator(".MuiDialogTitle-root").filter(new Locator.FilterOptions().setHasText(dialog));
        check(dialog + ": " + list, () -> assertThat(title.getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName(list))).isVisible());
        verify(dialog + ": from the line to the bottom (px)",
                Math.round(bottom(title) - bottom(title.locator(".MuiTabs-indicator"))), 0L);
    }

    private static double bottom(Locator locator) {
        var box = locator.boundingBox();
        return box.y + box.height;
    }
}
