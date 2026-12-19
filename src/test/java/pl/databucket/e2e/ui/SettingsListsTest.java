package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.pages.MasterDetailPage;
import pl.databucket.e2e.pages.ProjectPage;
import pl.databucket.e2e.pages.SettingsPage;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.Role;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;

import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.Json.obj;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verify;
import static pl.databucket.e2e.support.Verify.verifyAll;

/**
 * The lists in the tabs of Settings (columns, properties, enum items, task actions, indexes) as ADMIN: a click in a cell
 * edits it, the value goes into the edited item at once (no Edit of a row), one Save of the item saves all. Each change
 * read back through the API.
 */
@UiSuite
@Area(Area.SETTINGS)
@DisplayName("Settings lists")
class SettingsListsTest {

    private static final String BUCKET = "orders";
    private static final Map<String, Object> STATUS = obj("uuid", "u-status", "title", "Status", "path", "$.status", "type", "string");
    private static final Map<String, Object> NUMBER = obj("uuid", "u-number", "title", "Number", "path", "$.number", "type", "numeric");

    private long bucketId;

    @BeforeEach
    void bucket(TestProject project) {
        bucketId = project.createBucket(BUCKET);
        project.createView(bucketId, "all orders", obj("number", "Number", "status", "Status"));
    }

    private static MasterDetailPage open(TestProject project, Page page, String tab) {
        new ProjectPage(page).openAs(project, ADMIN, "/settings/" + tab.toLowerCase());
        new SettingsPage(page).waitUntilLoaded(tab);
        return new MasterDetailPage(page);
    }

    private static Map<String, Object> first(TestProject project, String url) {
        return project.as(ADMIN).get(url, call().expect(200)).<List<Map<String, Object>>>path("").get(0);
    }

    @SuppressWarnings("unchecked")
    private static <T> T at(Object json, Object... keys) {
        Object value = json;
        for (Object key : keys)
            value = key instanceof Integer index ? ((List<Object>) value).get(index) : ((Map<String, Object>) value).get(key);
        return (T) value;
    }

    private static void noEditOfRows(MasterDetailPage ui) {
        check("no Edit in the rows", () -> assertThat(ui.rows().getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Edit").setExact(true))).hasCount(0));
    }

    @Test
    void edits_the_cells_of_columns(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Columns");

        ui.edit();
        ui.openTab("Columns");
        noEditOfRows(ui);
        ui.editCell(1, "Width", "120px");
        ui.toggleCell(1, "Hidden");
        ui.chooseInCell(1, "Editable", "On update");
        ui.typeAndEscape(2, "Width", "99px");
        verifyAll(v -> v
                .check("the width is shown", () -> assertThat(ui.cell(1, "Width")).hasText("120px"))
                .check("Escape left the other width", () -> assertThat(ui.cell(2, "Width")).hasText(""))
                .check("the item can be saved", () -> assertThat(ui.saveItem()).isEnabled()));
        ui.save();

        Map<String, Object> column = at(first(project, "/api/columns"), "configuration", "columns", 1);
        Map<String, Object> other = at(first(project, "/api/columns"), "configuration", "columns", 2);
        verifyAll(v -> v
                .that("width", column.get("width"), "120px")
                .that("hidden", column.get("hidden"), true)
                .that("editable", column.get("editable"), "onUpdate")
                .that("the width of the next one", other.get("width"), null));
    }

    @Test
    void edits_the_cells_of_class_properties(TestProject project, Page page) {
        project.quietly(ADMIN).post("/api/classes", call().body(obj("name", "order", "configuration", List.of(STATUS, NUMBER))).expect(201));
        MasterDetailPage ui = open(project, page, "Classes");

        ui.edit();
        ui.openTab("Properties");
        noEditOfRows(ui);
        ui.editCell(0, "Title", "Order status");
        ui.editCell(1, "Path", "$.total");
        ui.chooseInCell(1, "Type", "String");
        ui.save();

        List<Map<String, Object>> properties = at(first(project, "/api/classes"), "configuration");
        verifyAll(v -> v
                .that("title", properties.get(0).get("title"), "Order status")
                .that("path", properties.get(1).get("path"), "$.total")
                .that("type", properties.get(1).get("type"), "string"));
    }

    @Test
    void edits_the_cells_of_enum_items(TestProject project, Page page) {
        project.quietly(ADMIN).post("/api/enums", call().body(obj("name", "status", "iconsEnabled", false,
                "items", List.of(obj("value", "NEW", "text", "New"), obj("value", "PAID", "text", "Paid")))).expect(201));
        MasterDetailPage ui = open(project, page, "Enums");

        ui.edit();
        ui.openTab("Items");
        noEditOfRows(ui);
        ui.editCell(1, "Text", "Paid in full");
        ui.editCell(0, "Value", "OPEN");
        ui.save();

        verify("items", at(first(project, "/api/enums"), "items"),
                List.of(Map.of("value", "OPEN", "text", "New"), Map.of("value", "PAID", "text", "Paid in full")));
    }

    @Test
    void edits_the_cells_of_filter_properties(TestProject project, Page page) {
        project.quietly(ADMIN).post("/api/filters", call().body(obj("name", "status used", "configuration", obj(
                "properties", List.of(STATUS), "logic", obj("==", List.of(obj("var", "prop.$*status"), "used"))))).expect(201));
        MasterDetailPage ui = open(project, page, "Filters");

        ui.edit();
        ui.openTab("Properties");
        noEditOfRows(ui);
        ui.editCell(0, "Title", "Order status");
        ui.save();

        verify("title", at(first(project, "/api/filters"), "configuration", "properties", 0, "title"), "Order status");
    }

    @Test
    void edits_the_cells_of_task_actions_and_properties(TestProject project, Page page) {
        project.quietly(ADMIN).post("/api/tasks", call().body(obj("name", "mark used", "bucketsIds", List.of(bucketId),
                "configuration", obj("properties", List.of(STATUS),
                        "actions", obj("type", "modify", "properties", List.of(obj("uuid", "u-status", "action", "setValue", "value", "used")))))).expect(201));
        MasterDetailPage ui = open(project, page, "Tasks");

        ui.edit();
        ui.openTab("Action");
        noEditOfRows(ui);
        ui.editCell(0, "Value", "paid");
        ui.openTab("Properties");
        ui.editCell(0, "Title", "Order status");
        ui.save();

        Map<String, Object> configuration = at(first(project, "/api/tasks"), "configuration");
        verifyAll(v -> v
                .that("the value of the action", at(configuration, "actions", "properties", 0, "value"), "paid")
                .that("the title of the property", at(configuration, "properties", 0, "title"), "Order status"));
    }

    @Test
    void changes_the_property_of_an_index(TestProject project, Page page) {
        long classId = project.quietly(ADMIN).post("/api/classes", call().body(obj("name", "order",
                "configuration", List.of(STATUS, NUMBER))).expect(201)).<Number>path("id").longValue();
        project.quietly(ADMIN).post("/api/buckets", call().body(obj("name", "indexed", "classId", classId, "roleId", Role.AGENT.id,
                "indexedProperties", List.of(obj("path", "$.status", "type", "text")))).expect(201));
        MasterDetailPage ui = open(project, page, "Buckets");

        ui.choose("Buckets", "indexed");
        ui.edit();
        ui.openTab("Indexes");
        noEditOfRows(ui);
        ui.chooseInCell(0, "Property", "Number");
        check("the path and type follow the property", () -> assertThat(ui.rows().nth(0)).containsText("$.number"));
        ui.save();

        List<Map<String, Object>> buckets = project.as(ADMIN).get("/api/buckets", call().expect(200)).path("");
        Object indexes = buckets.stream().filter(bucket -> "indexed".equals(bucket.get("name"))).findFirst().orElseThrow()
                .get("indexedProperties");
        verify("indexedProperties", indexes, List.of(Map.of("path", "$.number", "type", "number")));
    }
}
