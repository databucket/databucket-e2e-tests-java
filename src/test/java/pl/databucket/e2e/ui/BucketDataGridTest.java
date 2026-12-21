package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.pages.ProjectPage;
import pl.databucket.e2e.support.Api;
import pl.databucket.e2e.support.ApiResponse;
import pl.databucket.e2e.support.Role;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.UiSuite;

import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;
import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.Json.arr;
import static pl.databucket.e2e.support.Json.obj;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.UserKey.MEMBER;
import static pl.databucket.e2e.support.UserKey.ROBOT;
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verify;
import static pl.databucket.e2e.support.Verify.verifyAll;

@UiSuite
@Area(Area.DATA)
@DisplayName("Bucket data grid")
class BucketDataGridTest {

    private static final String BUCKET = "orders";

    @BeforeEach
    void data(TestProject project) {
        long bucketId = project.createBucket(BUCKET);
        project.createView(bucketId, "all orders", obj("customer", "Customer", "status", "Status"));
        project.quietly(ROBOT).post("/api/bucket/" + BUCKET + "/multi", call().body(arr(
                obj("properties", obj("customer", "Alice", "status", "NEW")),
                obj("properties", obj("customer", "Bob", "status", "PAID")),
                obj("properties", obj("customer", "Carol", "status", "NEW"))
        )).expect(201));
    }

    @Test
    @DisplayName("The address: the active bucket and the open row; a link to a row opens the table with its details")
    void the_bucket_and_the_open_row_are_in_the_address(TestProject project, Page page) {
        project.createView(project.createBucket("parcels"), "all parcels", obj("customer", "Customer"));
        String bucket = "/project/" + project.id() + "/bucket/" + BUCKET;
        ProjectPage ui = new ProjectPage(page);

        // the rows of a new bucket table are numbered from 1: Bob = 2
        ui.openAs(project, MEMBER, "/bucket/" + BUCKET + "/data/2");
        Locator dialog = page.getByRole(AriaRole.DIALOG);
        verifyAll(v -> v
                .check("the details of Bob", () -> assertThat(dialog).containsText("Bob"))
                .check("the address of the row", () -> assertThat(page).hasURL(java.util.regex.Pattern.compile(bucket + "/data/2$"))));

        Screenshots.step("Close the details", () -> page.keyboard().press("Escape"));
        // after the dialog: while it is open, the page behind it is hidden from the roles (aria-hidden)
        verifyAll(v -> v
                .check("the bucket is the active tab", () -> assertThat(page.getByRole(AriaRole.TAB,
                        new Page.GetByRoleOptions().setName(BUCKET).setSelected(true))).isVisible())
                .check("the address of the bucket", () -> assertThat(page).hasURL(java.util.regex.Pattern.compile(bucket + "$")))
                .check("only Bob in the table", () -> assertThat(ui.row("Alice")).isHidden())
                .check("the chip of the row", () -> assertThat(page.locator(".MuiChip-root")
                        .filter(new Locator.FilterOptions().setHasText("Row 2"))).isVisible()));

        ui.openBucket("parcels");
        check("the address of the other bucket", () -> assertThat(page).hasURL(
                java.util.regex.Pattern.compile("/project/" + project.id() + "/bucket/parcels$")));
    }

    @Test
    void shows_the_rows_inserted_through_the_API(TestProject project, Page page) {
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);

        ui.openBucket(BUCKET);

        verifyAll(v -> v
                .check("Alice: NEW", () -> assertThat(ui.row("Alice")).containsText("NEW"))
                .check("Bob: PAID", () -> assertThat(ui.row("Bob")).containsText("PAID"))
                .check("pagination: 1-3 of 3", () -> assertThat(ui.pagination()).hasText("1–3 of 3")));
    }

    @Test
    void searches_the_properties(TestProject project, Page page) {
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);
        ui.openBucket(BUCKET);

        ui.search("Bob");

        verifyAll(v -> v
                .check("pagination: 1-1 of 1", () -> assertThat(ui.pagination()).hasText("1–1 of 1"))
                .check("Bob is shown", () -> assertThat(ui.row("Bob")).isVisible())
                .check("Alice is hidden", () -> assertThat(ui.row("Alice")).isHidden()));
    }

    @Test
    void adds_a_row_that_the_API_then_finds(TestProject project, Page page) {
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);
        ui.openBucket(BUCKET);

        ui.addRow(obj("Customer", "Dave", "Status", "NEW"));

        verifyAll(v -> v
                .check("Dave is shown", () -> assertThat(ui.row("Dave")).isVisible())
                .check("pagination: 1-4 of 4", () -> assertThat(ui.pagination()).hasText("1–4 of 4")));
        Api member = project.as(MEMBER);
        ApiResponse found = member.post("/api/bucket/" + BUCKET + "/get?limit=10", call()
                .body(obj("logic", obj("==", arr(obj("var", "$.customer"), "Dave"))))
                .expect(200));
        verifyAll(v -> v
                .that("rows: size", found.<List<?>>path("data").size(), 1)
                .that("data[0].properties.customer", found.<String>path("data[0].properties.customer"), "Dave")
                .that("data[0].properties.status", found.<String>path("data[0].properties.status"), "NEW")
                .that("data[0].createdBy", found.<String>path("data[0].createdBy"), project.user(MEMBER).username()));
    }

    @Test
    void a_view_is_chosen_with_its_name_in_the_toolbar(TestProject project, Page page) {
        long bucketId = project.createBucket("parcels");
        project.createView(bucketId, "all parcels", obj("customer", "Customer"));
        long toShip = project.createView(bucketId, "to ship", obj("status", "Status"));
        Api admin = project.quietly(ADMIN);
        Map<String, Object> view = admin.get("/api/views", call().expect(200)).<List<Map<String, Object>>>path("")
                .stream().filter(item -> ((Number) item.get("id")).longValue() == toShip).findFirst().orElseThrow();
        view.put("description", "Paid, not sent yet");
        // 15: a feature removed with the old table, still stored in views
        view.put("featuresIds", List.of(1, 2, 15));
        admin.put("/api/views", call().body(view).expect(200));
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);
        ui.openBucket("parcels");
        Locator button = ui.main().locator("button[aria-haspopup=menu]").filter(new Locator.FilterOptions().setHasText("all parcels"));

        Screenshots.step("Open the menu of the views", () -> {
            button.click();
            assertThat(page.getByRole(AriaRole.MENUITEM)).hasText(new String[]{"all parcels", "to ship"});
            page.getByRole(AriaRole.MENUITEM).last().hover();
            assertThat(page.getByRole(AriaRole.TOOLTIP)).hasText("Paid, not sent yet");
            Screenshots.screenshot("views");
        });
        Screenshots.step("Choose to ship", () ->
                page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName("to ship")).click());

        verifyAll(v -> v
                .check("the name of the view", () -> assertThat(ui.main().locator("button[aria-haspopup=menu]")
                        .filter(new Locator.FilterOptions().setHasText("to ship"))).isVisible())
                .check("the toolbar is as high as in Settings", () -> assertThat(ui.main().locator("button[aria-haspopup=menu]")
                        .locator("xpath=../../..")).hasCSS("height", "52px"))
                .check("its column", () -> assertThat(page.getByRole(AriaRole.COLUMNHEADER, new Page.GetByRoleOptions()
                        .setName("Status"))).isVisible()));
    }

    @Test
    @DisplayName("An admin goes from the menu of the views to the view in Settings, also with one view")
    void an_admin_edits_the_view_from_its_menu(TestProject project, Page page) {
        long viewId = project.quietly(ADMIN).get("/api/views", call().expect(200)).<List<Map<String, Object>>>path("")
                .stream().filter(item -> "all orders".equals(item.get("name"))).findFirst()
                .map(item -> ((Number) item.get("id")).longValue()).orElseThrow();
        String settings = "/project/" + project.id() + "/settings/";
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, ADMIN);
        ui.openBucket(BUCKET);

        Screenshots.step("Open the menu of the only view", () -> {
            // away from the bucket in the side panel: its name in a tooltip would cover the button
            ui.row("Alice").hover();
            ui.main().locator("button[aria-haspopup=menu]").filter(new Locator.FilterOptions().setHasText("all orders")).click();
            assertThat(page.getByRole(AriaRole.MENUITEM)).hasText(new String[]{"all orders", "Edit view"});
            Screenshots.screenshot("menu of an admin");
        });
        Screenshots.step("Click Edit view", () -> page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName("Edit view")).click());
        verifyAll(v -> v
                .check("Settings > Views > all orders", () -> assertThat(page).hasURL(java.util.regex.Pattern.compile(settings + "views/" + viewId + "$")))
                .check("the view is shown", () -> assertThat(page.locator("h6").filter(new Locator.FilterOptions().setHasText("all orders")).first()).isVisible()));
    }

    @Test
    @DisplayName("A member with one view sees its name without a menu")
    void a_member_has_no_menu_of_one_view(TestProject project, Page page) {
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);
        ui.openBucket(BUCKET);
        verifyAll(v -> v
                .check("the name", () -> assertThat(ui.main().getByText("all orders", new Locator.GetByTextOptions().setExact(true))).isVisible())
                .check("no menu", () -> assertThat(ui.main().locator("button[aria-haspopup=menu]").filter(new Locator.FilterOptions().setHasText("all orders"))).hasCount(0)));
    }

    @Test
    void the_line_under_the_group_meets_the_top_of_the_table(TestProject project, Page page) {
        long bucketId = project.createBucket("parcels");
        project.createView(bucketId, "all parcels", obj("customer", "Customer"));
        project.quietly(ADMIN).post("/api/groups", call().body(obj("name", "Shipping", "shortName", "SHP",
                "bucketsIds", List.of(bucketId), "roleId", Role.AGENT.id)).expect(201));
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);
        ui.openBucket("parcels");

        for (String panel : new String[]{"closed", "open"}) {
            if (panel.equals("open"))
                Screenshots.step("Open the left panel", () -> page.getByLabel("open drawer").click());
            Locator line = page.locator("div:has(> ul > [aria-controls=groups-menu]) > hr");
            assertThat(line).isVisible();
            verify(panel + " panel: from the line to the top of the table (px)",
                    Math.round(bottom(line) - page.locator(".MuiDataGrid-root").boundingBox().y), 0L);
        }
    }

    private static double bottom(Locator locator) {
        var box = locator.boundingBox();
        return box.y + box.height;
    }

    @Test
    void few_columns_fill_the_table(TestProject project, Page page) {
        long bucketId = project.createBucket("parcels");
        project.createView(bucketId, "all parcels", obj("customer", "Customer"));
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);
        ui.openBucket("parcels");
        Locator last = page.getByRole(AriaRole.COLUMNHEADER).last();
        assertThat(last).hasText("Modified at");
        Locator grid = page.getByRole(AriaRole.GRID);

        check("the last column ends at the edge of the table", () -> page.waitForCondition(() -> {
            double gap = right(grid) - right(last);
            return gap >= 0 && gap < 10;
        }));
        verify("the id stays narrow", page.locator("[role=columnheader][data-field=Id]")
                .boundingBox().width < 120, true);
        page.setViewportSize(1000, 700);
        check("also in a narrower window", () -> page.waitForCondition(() -> {
            double gap = right(grid) - right(last);
            return gap >= 0 && gap < 10;
        }));
        Screenshots.step("In a window too narrow the columns keep their widths and the table scrolls", () -> {
            page.setViewportSize(500, 700);
            page.waitForCondition(() -> right(last) > right(grid));
        });
    }

    @Test
    void columns_are_moved_by_dragging_and_with_the_keyboard(TestProject project, Page page) {
        long bucketId = project.createBucket("parcels");
        project.createView(bucketId, "all parcels", obj("customer", "Customer"));
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);
        ui.openBucket("parcels");
        page.getByLabel("Show columns").click();

        Screenshots.step("Drag Customer onto Reserved", () -> {
            Locator customer = page.getByRole(AriaRole.MENUITEM).filter(new Locator.FilterOptions().setHasText("Customer"));
            customer.hover();
            page.mouse().down();
            page.getByRole(AriaRole.MENUITEM).filter(new Locator.FilterOptions().setHasText("Owner")).hover();
            page.getByRole(AriaRole.MENUITEM).filter(new Locator.FilterOptions().setHasText("Reserved")).hover();
            Screenshots.screenshot("dragging");
            page.mouse().up();
        });
        check("Customer is before Reserved", () -> assertThat(headers(page))
                .hasText(new String[]{"Id", "Customer", "Reserved", "Owner", "Modified at"}));

        Screenshots.step("Alt + arrow down on Customer", () -> page.getByRole(AriaRole.MENUITEM)
                .filter(new Locator.FilterOptions().setHasText("Customer")).press("Alt+ArrowDown"));
        check("Customer is after Reserved", () -> assertThat(headers(page))
                .hasText(new String[]{"Id", "Reserved", "Customer", "Owner", "Modified at"}));

        Screenshots.step("Hide Owner with a click", () -> page.getByRole(AriaRole.MENUITEM)
                .filter(new Locator.FilterOptions().setHasText("Owner")).click());
        check("without Owner", () -> assertThat(headers(page))
                .hasText(new String[]{"Id", "Reserved", "Customer", "Modified at"}));

        Screenshots.step("Reset columns", () -> page.getByText("Reset columns").click());
        check("the columns of the view", () -> assertThat(headers(page))
                .hasText(new String[]{"Id", "Reserved", "Owner", "Customer", "Modified at"}));
    }

    // the titles of the data columns (not of the checkboxes), also under an open menu
    private static Locator headers(Page page) {
        return page.locator("[role=columnheader]:not([data-field=__check__])");
    }

    private static double right(Locator locator) {
        // a column far out of view isn't on the page at all
        var box = locator.boundingBox();
        return box == null ? Double.MAX_VALUE : box.x + box.width;
    }
}
