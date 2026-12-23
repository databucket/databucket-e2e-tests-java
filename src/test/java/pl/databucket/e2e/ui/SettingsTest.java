package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.client.Settings;
import pl.databucket.e2e.model.Bucket;
import pl.databucket.e2e.model.ColumnProperty;
import pl.databucket.e2e.model.DataClass;
import pl.databucket.e2e.model.DataEnum;
import pl.databucket.e2e.model.Filter;
import pl.databucket.e2e.model.FilterConfig;
import pl.databucket.e2e.model.Group;
import pl.databucket.e2e.model.ProjectUser;
import pl.databucket.e2e.model.Svg;
import pl.databucket.e2e.model.Tag;
import pl.databucket.e2e.pages.MasterDetailPage;
import pl.databucket.e2e.pages.ProjectPage;
import pl.databucket.e2e.pages.SettingsPage;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.ApiResponse;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.DatabucketIcons;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;
import pl.databucket.e2e.support.UserKey;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.Json.obj;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.UserKey.MEMBER;
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verify;
import static pl.databucket.e2e.support.Verify.verifyAll;

/** The project settings in the GUI (as ADMIN), each change read back through the API. */
@UiSuite
@Area(Area.SETTINGS)
@DisplayName("Settings")
class SettingsTest {

    private static final String BUCKET = "orders";

    private long bucketId;

    @BeforeEach
    void bucket(TestProject project) {
        bucketId = project.createBucket(BUCKET);
        project.createView(bucketId, "all orders", obj("number", "Number", "status", "Status"));
    }

    private static Settings settings(TestProject project) {
        return project.as(ADMIN).settings();
    }

    private static MasterDetailPage open(TestProject project, Page page, String tab) {
        new ProjectPage(page).openAs(project, ADMIN, "/settings/" + tab.toLowerCase());
        new SettingsPage(page).waitUntilLoaded(tab);
        return new MasterDetailPage(page);
    }

    @Test
    void adds_changes_and_deletes_a_tag_of_a_bucket(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Tags");

        ui.add("Tags");
        ui.fill(obj("Name", "urgent", "Description", "to do first"));
        ui.openTab("Buckets");
        ui.check(BUCKET, true);
        ui.save();

        check("urgent is in the list", () -> assertThat(ui.list("Tags")).containsText("urgent"));
        Tag tag = settings(project).tags().list().get(0);
        verifyAll(v -> v
                .that("name", tag.name, "urgent")
                .that("description", tag.description, "to do first")
                .that("bucketsIds", tag.bucketsIds, Set.of(bucketId)));

        ui.edit();
        ui.openTab("Details");
        ui.fill(obj("Description", "today"));
        ui.save();
        verify("description", settings(project).tags().list().get(0).description, "today");

        ui.delete("urgent");
        verify("tags", settings(project).tags().list().size(), 0);
    }

    @Test
    void the_right_button_opens_the_actions_of_an_item(TestProject project, Page page) {
        project.quietly(ADMIN).post("/api/tags", call().body(obj("name", "urgent", "description", "to do first",
                "bucketsIds", List.of(bucketId))).expect(201));
        MasterDetailPage ui = open(project, page, "Tags");

        verify("items", ui.menuOf("Tags", "urgent"), List.of("Edit", "Delete", "Copy Name"));
        ui.chooseInMenu("Edit");
        // the first field has the focus, not the menu
        check("Name has the focus", () -> assertThat(ui.field("Name")).isFocused());
        page.keyboard().press("End");
        page.keyboard().type("-2");
        ui.save();
        verify("name", settings(project).tags().list().get(0).name, "urgent-2");

        page.context().grantPermissions(List.of("clipboard-read", "clipboard-write"));
        ui.menuOf("Tags", "urgent-2");
        ui.chooseInMenu("Copy Name");
        check("the message says it is copied", () -> assertThat(ui.message()).containsText("Name copied"));
        verify("the clipboard", page.evaluate("navigator.clipboard.readText()"), "urgent-2");

        ui.menuOf("Tags", "urgent-2");
        ui.chooseInMenu("Delete");
        check("the question", () -> assertThat(ui.details()).containsText("Delete the tag \"urgent-2\"?"));
    }

    @Test
    void asks_before_another_page_when_there_are_changes(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Groups");
        SettingsPage pages = new SettingsPage(page);

        ui.add("Groups");
        ui.fill(obj("Short name", "SHOP"));
        pages.click("Buckets");
        check("the question", () -> assertThat(ui.question()).containsText("Discard the changes?"));
        ui.answer("Keep editing");
        check("what was typed is kept", () -> assertThat(ui.field("Short name")).hasValue("SHOP"));

        pages.click("Buckets");
        ui.answer("Discard");
        check("the buckets are shown", () -> assertThat(ui.list("Buckets")).containsText(BUCKET));
    }

    @Test
    void adds_a_bucket_with_history_and_the_filled_icon_of_Databucket(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Buckets");

        ui.add("Buckets");
        ui.fill(obj("Name", "customers", "Description", "our customers"));
        ui.chooseIcon(DatabucketIcons.FILLED_NAME);
        ui.checkField("History");
        ui.save();

        verifyAll(v -> v
                .check("customers is shown", () -> assertThat(ui.field("Description")).hasValue("our customers"))
                .check("read-only until Edit", () -> assertThat(ui.field("Description")).not().isEditable()));
        Bucket customers = bucket(project, "customers");
        verifyAll(v -> v
                .that("description", customers.description, "our customers")
                .that("history", customers.history, true)
                .that("icon.name", customers.icon.name, DatabucketIcons.FILLED_NAME)
                .that("icon.svg", customers.icon.svg, DatabucketIcons.FILLED));
    }

    @Test
    @DisplayName("The icon and its color: Escape and Cancel leave them, Save takes them")
    void chooses_the_color_of_an_icon(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Buckets");
        ui.edit();
        Locator dialog = page.getByRole(AriaRole.DIALOG);
        Screenshots.step("Escape", () -> {
            page.getByLabel("Change icon").click();
            iconButton(dialog, "home").click();
            page.keyboard().press("Escape");
            assertThat(dialog).isHidden();
        });
        Screenshots.step("Cancel; then the first icon is still chosen", () -> {
            page.getByLabel("Change icon").click();
            assertThat(iconButton(dialog, "home")).hasAttribute("aria-pressed", "false");
            iconButton(dialog, "home").click();
            iconButton(dialog, "Cancel").click();
            assertThat(dialog).isHidden();
        });
        Screenshots.step("home, red, then another color", () -> {
            page.getByLabel("Change icon").click();
            assertThat(iconButton(dialog, "home")).hasAttribute("aria-pressed", "false");
            iconButton(dialog, "home").click();
            iconButton(dialog, "Red").click();
            assertThat(dialog.getByLabel("Icon preview in light mode").locator(".material-icons")).hasCSS("color", "rgb(229, 57, 53)");
            Screenshots.screenshot("red");
            iconButton(dialog, "Other color").click();
            Screenshots.screenshot("the picker");
            page.keyboard().press("Escape");
            dialog.getByLabel("Color code").fill("#12345");
            assertThat(iconButton(dialog, "Save")).isDisabled();
            dialog.getByLabel("Color code").blur();
            assertThat(dialog.getByLabel("Color code")).hasValue("#e53935");
            dialog.getByLabel("Color code").fill("#123456");
            Screenshots.screenshot("another color");
            iconButton(dialog, "Save").click();
            assertThat(dialog).isHidden();
        });
        ui.save();
        Bucket saved = bucket(project, BUCKET);
        verifyAll(v -> v
                .that("icon.name", saved.icon.name, "home")
                .that("icon.color", saved.icon.color, "#123456"));
    }

    private static Locator iconButton(Locator dialog, String name) {
        return dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name).setExact(true));
    }

    private static Bucket bucket(TestProject project, String name) {
        return settings(project).buckets().list().stream().filter(bucket -> bucket.name.equals(name)).findFirst().orElseThrow();
    }

    @Test
    void gives_access_to_a_bucket_by_a_role_and_a_user(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Buckets");

        ui.edit();
        ui.openTab("Access");
        ui.chooseOption("Role", "ADMIN or higher");
        ui.check(project.user(MEMBER).username(), true);
        ui.save();

        verifyAll(v -> v
                .check("one user", () -> assertThat(ui.details()).containsText("Users (1)"))
                .check("the role", () -> assertThat(ui.combobox("Role")).hasValue("ADMIN or higher")));
        ApiResponse saved = project.as(ADMIN).get("/api/buckets", call().expect(200));
        verifyAll(v -> v
                .that("one user", saved.<List<List<Object>>>path("usersIds").get(0).size(), 1)
                .that("a role", saved.<List<Object>>path("roleId").get(0) != null, true));
    }

    @Test
    void indexes_a_property_defined_in_the_bucket(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Buckets");

        ui.edit();
        ui.openTab("Indexes");
        ui.click("Properties to choose from");
        ui.addRow(obj("Title", "Number", "Path", "$.number"));
        ui.chooseInRow("Type", "Numeric");
        ui.confirmRow();
        ui.details().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Indexes (0 of 5)")).click();
        ui.addRow(obj());
        ui.chooseInRow("Property", "Number");
        ui.confirmRow();
        ui.save();

        check("the tab says one index", () -> assertThat(ui.tab("Indexes")).hasText("Indexes (1)"));
        verify("indexedProperties", project.as(ADMIN).get("/api/buckets", call().expect(200)).<List<Object>>path("indexedProperties"),
                List.of(List.of(Map.of("path", "$.number", "type", "number"))));
    }

    @Test
    void deletes_a_bucket_after_typing_its_name(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Buckets");

        ui.deleteBucket(BUCKET);

        check("the bucket is gone", () -> assertThat(ui.list("Buckets")).not().containsText(BUCKET));
        verify("buckets", settings(project).buckets().list().size(), 0);
    }

    @Test
    void chooses_the_icon_of_an_enum_item(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Enums");
        ui.add("Enums");
        ui.fill(obj("Name", "places"));
        ui.checkField("Icons enabled");
        ui.addRow(obj("Value", "h", "Text", "Home"));
        ui.chooseIcon("home");
        Screenshots.screenshot("the edited row");
        ui.confirmRow();
        ui.save();

        verify("the icon", settings(project).enums().list().get(0).items.get(0).icon.name, "home");
    }

    @Test
    void adds_an_enum_with_its_items(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Enums");

        ui.add("Enums");
        ui.fill(obj("Name", "status", "Description", "order status"));
        ui.saveItem().click();
        check("an enum without items isn't saved", () -> assertThat(ui.message()).containsText("An enum needs at least one item."));

        ui.addRow(obj("Value", "NEW", "Text", "New order"));
        verifyAll(v -> v
                .check("while a row is edited the enum can't be saved", () -> assertThat(ui.saveItem()).isDisabled()));
        ui.confirmRow();
        ui.addRow(obj("Value", "PAID", "Text", "Paid"));
        ui.confirmRow();
        check("2 items", () -> assertThat(ui.tab("Items")).hasText("Items (2)"));
        ui.save();

        DataEnum saved = settings(project).enums().list().get(0);
        verifyAll(v -> v
                .that("name", saved.name, "status")
                .that("items", saved.items, List.of(Map.of("value", "NEW", "text", "New order"),
                        Map.of("value", "PAID", "text", "Paid"))));
    }

    @Test
    void adds_a_class_with_properties(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Classes");

        ui.add("Classes");
        ui.fill(obj("Name", "order", "Description", "an order"));
        ui.openTab("Properties");
        ui.addRow(obj("Title", "Status", "Path", "$.status"));
        ui.confirmRow();
        ui.addRow(obj("Title", "Number", "Path", "$.number"));
        ui.chooseInRow("Type", "Numeric");
        ui.confirmRow();
        ui.save();

        DataClass saved = settings(project).classes().list().get(0);
        verifyAll(v -> v
                .that("name", saved.name, "order")
                .that("configuration", saved.configuration, List.of(
                        Map.of("title", "Status", "path", "$.status", "type", "string"),
                        Map.of("title", "Number", "path", "$.number", "type", "numeric"))));
    }

    @Test
    @DisplayName("a property with a wrong path is refused with a message, the row stays edited")
    void a_property_path_is_checked(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Classes");

        ui.add("Classes");
        ui.fill(obj("Name", "order"));
        ui.openTab("Properties");
        ui.addRow(obj("Title", "Status", "Path", "status"));
        Screenshots.step("Save the row", () -> ui.editedRow().getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Save")).click());

        verifyAll(v -> v
                .check("the message says how a path looks", () -> assertThat(ui.message()).containsText("The path must be like $.a.b"))
                .check("the row is still edited", () -> assertThat(ui.editedRow()).isVisible()));

        Screenshots.step("Path: $.status", () -> ui.editedRow().getByRole(AriaRole.TEXTBOX,
                new Locator.GetByRoleOptions().setName("Path").setExact(true)).fill("$.status"));
        ui.confirmRow();
        ui.save();

        DataClass saved = settings(project).classes().list().get(0);
        verify("configuration", saved.configuration, List.of(Map.of("title", "Status", "path", "$.status", "type", "string")));
    }

    @Test
    void adds_a_group_with_the_bucket(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Groups");

        // the name: 5 to 30 characters
        ui.add("Groups");
        ui.fill(obj("Short name", "SHOP", "Name", "Online shop", "Description", "the shop buckets"));
        ui.openTab("Buckets");
        ui.check(BUCKET, true);
        ui.save();

        Group group = settings(project).groups().list().get(0);
        verifyAll(v -> v
                .that("shortName", group.shortName, "SHOP")
                .that("name", group.name, "Online shop")
                .that("bucketsIds", group.bucketsIds, Set.of(bucketId)));
    }

    @Test
    void a_refused_group_keeps_what_was_typed(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Groups");

        ui.add("Groups");
        ui.fill(obj("Short name", "SHOP", "Name", "Shop", "Description", "the shop buckets"));
        ui.openTab("Buckets");
        ui.check(BUCKET, true);
        ui.click("Save");

        verifyAll(v -> v
                .check("the field says the rule", () -> assertThat(ui.details()).containsText("At least 5 characters"))
                .check("Short name kept", () -> assertThat(ui.field("Short name")).hasValue("SHOP"))
                .check("Name kept", () -> assertThat(ui.field("Name")).hasValue("Shop"))
                .check("Description kept", () -> assertThat(ui.field("Description")).hasValue("the shop buckets"))
                .check("the bucket kept", () -> assertThat(ui.tab("Buckets")).hasText("Buckets (1)"))
                .that("nothing saved", settings(project).groups().list().size(), 0));

        ui.fill(obj("Name", "Online shop"));
        ui.save();

        Group group = settings(project).groups().list().get(0);
        verifyAll(v -> v
                .that("name", group.name, "Online shop")
                .that("bucketsIds", group.bucketsIds, Set.of(bucketId)));
    }

    @Test
    void changes_the_columns_and_duplicates_them(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Columns");
        int before = project.as(ADMIN).get("/api/columns", call().expect(200)).<List<Object>>path("id").size();

        ui.list("Columns").getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Duplicate")).click();
        check("the copy is in the list", () -> assertThat(ui.list("Columns").locator(".MuiDataGrid-row")).hasCount(before + 1));
        ui.edit();
        ui.fill(obj("Name", "short"));
        ui.openTab("Columns");
        int columns = ui.rows().count();
        ui.rows().last().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Delete")).click();
        ui.confirmRow();
        ui.save();

        check("the tab says one column less", () -> assertThat(ui.tab("Columns")).hasText("Columns (" + (columns - 1) + ")"));
        List<Map<String, Object>> saved = project.as(ADMIN).get("/api/columns", call().expect(200)).path("configuration");
        verify("columns of the two", saved.stream().map(configuration -> ((List<?>) configuration.get("columns")).size()).sorted().toList(),
                List.of(columns - 1, columns));
    }

    @Test
    void adds_a_view_and_changes_its_features(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Views");

        ui.add("Views");
        ui.fill(obj("Name", "short"));
        ui.click("Save");
        check("the columns are required", () -> assertThat(ui.details()).containsText("Required"));
        String columns = project.as(ADMIN).get("/api/columns", call().expect(200)).<List<String>>path("name").get(0);
        ui.chooseOption("Columns", columns);
        ui.openTab("Features");
        ui.check("History", true);
        ui.openTab("Buckets");
        ui.check(BUCKET, true);
        ui.save();

        verifyAll(v -> v
                .check("one bucket", () -> assertThat(ui.tab("Buckets")).hasText("Buckets (1)"))
                .that("the view is saved", project.as(ADMIN).get("/api/views", call().expect(200)).<List<String>>path("name").contains("short"), true));
    }

    @Test
    void adds_a_rule_to_a_filter(TestProject project, Page page) {
        project.quietly(ADMIN).settings().filters().create(new Filter().name("status used")
                .configuration(new FilterConfig().properties(List.of(new ColumnProperty().path("$.status").title("Status").type("string").uuid("u-status")))
                        .logic(Map.of("==", List.of(Map.of("var", "prop.$*status"), "used")))));
        MasterDetailPage ui = open(project, page, "Filters");

        ui.edit();
        ui.openTab("Rules");
        check("the rule is shown", () -> assertThat(ui.details()).containsText("$.status = 'used'"));
        check("nothing to save yet", () -> assertThat(ui.saveItem()).isDisabled());
        ui.details().locator(".rule--value input").fill("paid");
        ui.save();

        check("the new rule is shown", () -> assertThat(ui.details()).containsText("$.status = 'paid'"));
        verify("the logic has the new value", project.as(ADMIN).get("/api/filters", call().expect(200))
                .<List<Map<String, Object>>>path("configuration").get(0).get("logic").toString().contains("paid"), true);
    }

    @Test
    void adds_a_task_that_modifies_a_property(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Tasks");

        ui.add("Tasks");
        ui.fill(obj("Name", "mark used"));
        ui.openTab("Properties");
        ui.addRow(obj("Title", "Status", "Path", "$.status"));
        ui.confirmRow();
        ui.openTab("Action");
        ui.details().getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName("Modify data")).check();
        ui.addRow(obj());
        ui.chooseInRow("Property", "Status");
        ui.editedRow().getByRole(AriaRole.TEXTBOX).last().fill("used");
        ui.confirmRow();
        ui.save();

        verifyAll(v -> v
                .check("the action is shown", () -> assertThat(ui.details()).containsText("Modify data"))
                .check("the value is shown", () -> assertThat(ui.rows()).containsText("used")));
        Object actions = project.as(ADMIN).get("/api/tasks", call().expect(200))
                .<List<Map<String, Object>>>path("configuration").get(0).get("actions");
        verifyAll(v -> v
                .that("type", ((Map<?, ?>) actions).get("type"), "modify")
                .that("one property", ((List<?>) ((Map<?, ?>) actions).get("properties")).size(), 1));
    }

    @Test
    @DisplayName("a task that reserves data: the same controls without editing, greyed out")
    void adds_a_task_that_reserves_data(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Tasks");

        ui.add("Tasks");
        ui.fill(obj("Name", "take three"));
        ui.openTab("Action");
        ui.details().getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName("Reserve data")).check();
        Screenshots.step("Number of data rows: 3", () -> ui.details().getByRole(AriaRole.SPINBUTTON,
                new Locator.GetByRoleOptions().setName("Number of data rows")).fill("3"));
        ui.details().getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("Random data rows")).check();
        ui.save();

        Locator remove = ui.details().getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName("Remove data"));
        verifyAll(v -> v
                .check("Reserve data still chosen", () -> assertThat(ui.details().getByRole(AriaRole.RADIO,
                        new Locator.GetByRoleOptions().setName("Reserve data"))).isChecked())
                .check("the owner: the user who runs it", () -> assertThat(ui.details()).containsText("The user who runs the task"))
                .check("the controls are greyed out", () -> assertThat(remove).isDisabled())
                .check("the number too", () -> assertThat(ui.details().getByRole(AriaRole.SPINBUTTON,
                        new Locator.GetByRoleOptions().setName("Number of data rows"))).isDisabled()));
        Screenshots.step("Click Remove data without editing", () -> remove.click(new Locator.ClickOptions().setForce(true)));
        check("still Reserve data", () -> assertThat(remove).not().isChecked());

        Map<?, ?> actions = (Map<?, ?>) project.as(ADMIN).get("/api/tasks", call().expect(200))
                .<List<Map<String, Object>>>path("configuration").get(0).get("actions");
        verifyAll(v -> v
                .that("type", actions.get("type"), "reserve")
                .that("number", actions.get("number"), 3)
                .that("random", actions.get("random"), true)
                .that("username: who runs it", actions.get("username"), null));
    }

    @Test
    @DisplayName("The chosen item is in the address: a link opens it, choosing another changes it, a gone id shows the first")
    void the_chosen_item_is_in_the_address(TestProject project, Page page) {
        long other = project.createBucket("invoices");
        String buckets = "/project/" + project.id() + "/settings/buckets/";
        new ProjectPage(page).openAs(project, ADMIN, "/settings/buckets/" + bucketId);
        new SettingsPage(page).waitUntilLoaded("Buckets");
        MasterDetailPage ui = new MasterDetailPage(page);
        check("the bucket of the link is shown", () -> assertThat(ui.details().locator("h6").first()).hasText(BUCKET));

        ui.choose("Buckets", "invoices");
        check("the address has the chosen bucket", () -> assertThat(page).hasURL(java.util.regex.Pattern.compile(buckets + other + "$")));

        Screenshots.step("Open a bucket that is gone", () -> page.navigate(buckets + 999999999));
        check("the first bucket instead", () -> assertThat(page).hasURL(java.util.regex.Pattern.compile(buckets + other + "$")));
        check("its name is shown", () -> assertThat(ui.details().locator("h6").first()).hasText("invoices"));
    }

    @Test
    @DisplayName("Open data of a bucket: its table in the data")
    void opens_the_data_of_a_bucket(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Buckets");
        ui.choose("Buckets", BUCKET);
        Screenshots.step("Open data", () -> ui.details().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Open data")).click());
        verifyAll(v -> v
                .check("the address of the bucket", () -> assertThat(page).hasURL(java.util.regex.Pattern.compile(
                        "/project/" + project.id() + "/bucket/" + BUCKET + "$")))
                .check("its tab is active", () -> assertThat(page.getByRole(AriaRole.TAB,
                        new Page.GetByRoleOptions().setName(BUCKET).setSelected(true))).isVisible()));
    }

    // the view shown in these buckets only
    private static void viewInBuckets(TestProject project, long viewId, List<Long> bucketsIds) {
        Map<String, Object> view = project.quietly(ADMIN).get("/api/views", call().expect(200)).<List<Map<String, Object>>>path("")
                .stream().filter(item -> ((Number) item.get("id")).longValue() == viewId).findFirst().orElseThrow();
        view.put("bucketsIds", bucketsIds);
        project.quietly(ADMIN).put("/api/views", call().body(view).expect(200));
    }

    @Test
    @DisplayName("Open data of a view in one bucket: the table of the bucket with the view")
    void opens_the_data_of_a_view_in_one_bucket(TestProject project, Page page) {
        // not the first view of the bucket by name: the table would show all orders by itself
        project.createView(bucketId, "to ship", obj("number", "Number"));
        MasterDetailPage ui = open(project, page, "Views");
        ui.choose("Views", "to ship");
        Screenshots.step("Open data", () -> ui.details().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Open data")).click());
        verifyAll(v -> v
                .check("the address of the bucket", () -> assertThat(page).hasURL(java.util.regex.Pattern.compile(
                        "/project/" + project.id() + "/bucket/" + BUCKET + "$")))
                .check("the view to ship", () -> assertThat(page.getByRole(AriaRole.MAIN).locator("button[aria-haspopup=menu]")
                        .filter(new Locator.FilterOptions().setHasText("to ship"))).isVisible()));
    }

    @Test
    @DisplayName("Open data of a view in more buckets: a menu of the buckets; none: a note")
    void opens_the_data_of_a_view_in_a_chosen_bucket(TestProject project, Page page) {
        long parcels = project.createBucket("parcels");
        viewInBuckets(project, project.createView(bucketId, "shipping", obj("number", "Number")), List.of(bucketId, parcels));
        viewInBuckets(project, project.createView(bucketId, "nowhere", obj("number", "Number")), List.of());
        MasterDetailPage ui = open(project, page, "Views");

        ui.choose("Views", "nowhere");
        Screenshots.step("Open data of a view without buckets", () -> {
            ui.details().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Open data")).click();
            assertThat(page.getByRole(AriaRole.MENUITEM)).hasText(new String[]{"Not shown in any bucket: choose buckets or classes"});
            page.keyboard().press("Escape");
        });

        ui.choose("Views", "shipping");
        Screenshots.step("Open data: the buckets of the view", () -> {
            ui.details().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Open data")).click();
            assertThat(page.getByRole(AriaRole.MENUITEM)).hasText(new String[]{BUCKET, "parcels"});
            Screenshots.screenshot("buckets of the view");
        });
        Screenshots.step("Choose parcels", () -> page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName("parcels")).click());
        verifyAll(v -> v
                .check("the address of parcels", () -> assertThat(page).hasURL(java.util.regex.Pattern.compile(
                        "/project/" + project.id() + "/bucket/parcels$")))
                .check("the view shipping", () -> assertThat(page.getByRole(AriaRole.MAIN).locator("button[aria-haspopup=menu]")
                        .filter(new Locator.FilterOptions().setHasText("shipping"))).isVisible()));
    }

    @Test
    @DisplayName("Duplicate of a bucket: a new bucket with its settings, named -copy, without the data")
    void duplicates_a_bucket(TestProject project, Page page) {
        Group group = settings(project).groups().create(new Group().name("Online shop").shortName("SHOP").bucketsIds(Set.of(bucketId)));
        MasterDetailPage ui = open(project, page, "Buckets");

        ui.choose("Buckets", BUCKET);
        ui.list("Buckets").getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Duplicate")).click();
        check("the copy is in the list", () -> assertThat(ui.list("Buckets").getByRole(AriaRole.GRIDCELL,
                new Locator.GetByRoleOptions().setName(MasterDetailPage.listName(BUCKET + "-copy")))).isVisible());

        Bucket original = settings(project).buckets().list().stream().filter(b -> b.name.equals(BUCKET)).findFirst().orElseThrow();
        Bucket copy = settings(project).buckets().list().stream().filter(b -> b.name.equals(BUCKET + "-copy")).findFirst().orElseThrow();
        verifyAll(v -> v
                .that("class", copy.classId, original.classId)
                .that("groups", copy.groupsIds, Set.of(group.id))
                .that("history", copy.history, original.history)
                .that("no data", project.as(ADMIN).post("/api/bucket/" + copy.name + "/get", call().body(obj()).expect(200))
                        .<List<Object>>path("data").size(), 0));
    }

    @Test
    @DisplayName("Duplicate of a group: the same short name and buckets, the name with copy")
    void duplicates_a_group(TestProject project, Page page) {
        settings(project).groups().create(new Group().name("Online shop").shortName("SHOP").bucketsIds(Set.of(bucketId)));
        MasterDetailPage ui = open(project, page, "Groups");

        ui.choose("Groups", "Online shop");
        ui.list("Groups").getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Duplicate")).click();
        check("the copy is in the list", () -> assertThat(ui.list("Groups").getByRole(AriaRole.GRIDCELL,
                new Locator.GetByRoleOptions().setName(MasterDetailPage.listName("Online shop copy")))).isVisible());

        Group copy = settings(project).groups().list().stream().filter(g -> "Online shop copy".equals(g.name)).findFirst().orElseThrow();
        verifyAll(v -> v
                .that("shortName", copy.shortName, "SHOP")
                .that("bucketsIds", copy.bucketsIds, Set.of(bucketId)));
    }

    @Test
    void shows_the_icons_of_the_project_and_deletes_one(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Icons");
        verifyAll(v -> v
                .check("databucket-outlined", () -> assertThat(ui.list("Icons")).containsText(DatabucketIcons.OUTLINED_NAME))
                .check("databucket-filled", () -> assertThat(ui.list("Icons")).containsText(DatabucketIcons.FILLED_NAME)));

        ui.choose("Icons", DatabucketIcons.FILLED_NAME);
        ui.delete(DatabucketIcons.FILLED_NAME);

        verify("icons", settings(project).icons().list().stream().map((Svg icon) -> icon.name).toList(),
                List.of(DatabucketIcons.OUTLINED_NAME));
    }

    @Test
    @DisplayName("The icon is previewed in both themes and in the bar, the same in each theme")
    void previews_an_icon_in_both_themes(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Icons");
        ui.choose("Icons", DatabucketIcons.OUTLINED_NAME);
        previews(ui, "light theme");
        Screenshots.step("Dark mode", () -> {
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("User profile")).click();
            page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName("Dark mode")).click();
            page.keyboard().press("Escape");
        });
        previews(ui, "dark theme");
    }

    private static void previews(MasterDetailPage ui, String theme) {
        verifyAll(v -> v
                .check(theme + ": light list", () -> assertThat(preview(ui, "in light mode")).hasCSS("color", "rgb(78, 78, 78)"))
                .check(theme + ": dark list", () -> assertThat(preview(ui, "in dark mode")).hasCSS("color", "rgb(214, 215, 210)"))
                .check(theme + ": bar", () -> assertThat(preview(ui, "in the bar")).hasCSS("color", "rgb(214, 215, 210)")));
    }

    private static Locator preview(MasterDetailPage ui, String where) {
        return ui.details().getByRole(AriaRole.IMG, new Locator.GetByRoleOptions().setName("Icon preview " + where).setExact(true)).locator("svg");
    }

    @Test
    void lists_the_users_of_the_project_with_their_roles(TestProject project, Page page) {
        MasterDetailPage ui = open(project, page, "Users");

        for (UserKey key : UserKey.values()) {
            ui.choose("Users", project.user(key).username());
            check(key.key() + ": " + project.user(key).role().name(), () -> assertThat(ui.details())
                    .containsText(project.user(key).role().name()));
        }
        List<ProjectUser> users = settings(project).users().list();
        verify("users", users.size(), UserKey.values().length);
    }
}
