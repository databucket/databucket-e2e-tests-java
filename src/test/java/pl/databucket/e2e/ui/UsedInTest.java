package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.pages.MasterDetailPage;
import pl.databucket.e2e.pages.ProjectPage;
import pl.databucket.e2e.pages.SettingsPage;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.Json.obj;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.Verify.verifyAll;

/** The tab "Used in" and the items not used anywhere: grey, in italics in the list. */
@UiSuite
@Area(Area.SETTINGS)
@DisplayName("Used in")
class UsedInTest {

    private static Number create(TestProject project, String path, Map<String, Object> body) {
        return project.quietly(ADMIN).post(path, call().body(body).expect(201)).path("id");
    }

    private static MasterDetailPage open(TestProject project, Page page, String tab) {
        new ProjectPage(page).openAs(project, ADMIN, "/settings/" + tab.toLowerCase());
        new SettingsPage(page).waitUntilLoaded(tab);
        return new MasterDetailPage(page);
    }

    // the name of an item not used anywhere is in an element of its own, in italics
    private static void marked(MasterDetailPage ui, String title, String item, boolean unused) {
        Locator cell = ui.list(title).getByRole(AriaRole.GRIDCELL, new Locator.GetByRoleOptions().setName(MasterDetailPage.listName(item)));
        assertThat(cell).isVisible();
        Locator name = cell.getByText(item, new Locator.GetByTextOptions().setExact(true));
        if (unused)
            assertThat(name).hasCSS("font-style", "italic");
        else
            assertThat(name).hasCount(0);
    }

    @Test
    @DisplayName("Columns: the views that use them, opened from the row; the unused ones are marked")
    void columns_of_views(TestProject project, Page page) {
        long bucket = project.createBucket("orders");
        long view = project.createView(bucket, "all orders", obj("number", "Number"));
        create(project, "/api/columns", obj("name", "spare", "configuration", obj("columns", List.of(), "properties", List.of())));
        MasterDetailPage ui = open(project, page, "Columns");

        verifyAll(v -> v
                .check("the unused ones", () -> marked(ui, "Columns", "spare", true))
                .check("the used ones", () -> marked(ui, "Columns", "all orders columns", false)));
        ui.choose("Columns", "spare");
        verifyAll(v -> v.check("used in nothing", () -> assertThat(ui.tab("Used in")).hasText("Used in (0)")));
        ui.choose("Columns", "all orders columns");
        ui.openTab("Used in");
        verifyAll(v -> v
                .check("used in one", () -> assertThat(ui.tab("Used in")).hasText("Used in (1)"))
                .check("the view", () -> assertThat(ui.row("all orders")).containsText("View"))
                .check("only to read", () -> assertThat(ui.details().getByRole(AriaRole.CHECKBOX)).hasCount(0)));
        Screenshots.step("Open the view", () -> {
            ui.row("all orders").hover();
            ui.details().getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Open \"all orders\"")).click();
        });
        verifyAll(v -> v.check("the address of the view", () -> assertThat(page)
                .hasURL(Pattern.compile("/project/" + project.id() + "/settings/views/" + view + "$"))));
    }

    @Test
    @DisplayName("Classes and enums: every type of item that uses them")
    void classes_and_enums(TestProject project, Page page) {
        Number status = create(project, "/api/enums", obj("name", "status", "iconsEnabled", false, "items", List.of(obj("value", "NEW", "text", "New"))));
        create(project, "/api/enums", obj("name", "spare", "iconsEnabled", false, "items", List.of(obj("value", "A", "text", "A"))));
        Map<String, Object> property = obj("uuid", "u-status", "title", "Status", "path", "$.status", "type", "select", "enumId", status);
        Number order = create(project, "/api/classes", obj("name", "order", "configuration", List.of(property)));
        create(project, "/api/filters", obj("name", "new orders", "classId", order, "configuration", obj("properties", List.of(property))));
        create(project, "/api/tags", obj("name", "used", "classesIds", List.of(order)));
        create(project, "/api/tasks", obj("name", "clean", "classesIds", List.of(order),
                "configuration", obj("properties", List.of(), "actions", obj("type", "remove", "properties", List.of()))));

        MasterDetailPage enums = open(project, page, "Enums");
        enums.choose("Enums", "status");
        enums.openTab("Used in");
        verifyAll(v -> v
                .check("the enum: the class and the filter", () -> assertThat(enums.rows()).hasCount(2))
                .check("the class", () -> assertThat(enums.row("order").first()).isVisible())
                .check("the unused enum", () -> marked(enums, "Enums", "spare", true)));

        new SettingsPage(page).click("Classes");
        new SettingsPage(page).waitUntilLoaded("Classes");
        enums.openTab("Used in");
        verifyAll(v -> v
                .check("the class: the filter, the tag and the task", () -> assertThat(enums.rows()).hasCount(3))
                .check("the class is used", () -> marked(enums, "Classes", "order", false)));
    }

    @Test
    @DisplayName("Views, tags and groups without buckets are marked")
    void without_buckets(TestProject project, Page page) {
        long bucket = project.createBucket("orders");
        create(project, "/api/tags", obj("name", "used", "bucketsIds", List.of(bucket)));
        create(project, "/api/tags", obj("name", "spare"));
        create(project, "/api/groups", obj("name", "empty group", "shortName", "EMP"));
        MasterDetailPage ui = open(project, page, "Tags");
        verifyAll(v -> v
                .check("a tag without a bucket", () -> marked(ui, "Tags", "spare", true))
                .check("a tag of a bucket", () -> marked(ui, "Tags", "used", false)));
        new SettingsPage(page).click("Groups");
        new SettingsPage(page).waitUntilLoaded("Groups");
        verifyAll(v -> v.check("a group without buckets",
                () -> marked(ui, "Groups", "empty group", true)));
    }

    @Test
    @DisplayName("Tags: the filter and the task that use a tag; it can not be deleted")
    void tags(TestProject project, Page page) {
        Number tag = create(project, "/api/tags", obj("name", "used"));
        create(project, "/api/filters", obj("name", "by tag", "configuration", obj("properties", List.of(),
                "logic", obj("and", List.of(obj("==", List.of(obj("var", "tagId"), tag)))))));
        create(project, "/api/tasks", obj("name", "mark", "configuration",
                obj("properties", List.of(), "actions", obj("type", "modify", "setTag", true, "tagId", tag, "properties", List.of()))));
        MasterDetailPage ui = open(project, page, "Tags");
        ui.openTab("Used in");
        verifyAll(v -> v
                .check("the filter and the task", () -> assertThat(ui.rows()).hasCount(2))
                .check("the filter", () -> assertThat(ui.row("by tag")).containsText("Filter"))
                .check("the task", () -> assertThat(ui.row("mark")).containsText("Task"))
                .check("used, though in no bucket", () -> marked(ui, "Tags", "used", false)));
        ui.click("Delete");
        ui.click("Delete");
        verifyAll(v -> v.check("why it can not be deleted", () -> assertThat(page.getByText("already used by items")).isVisible()));
    }
}
