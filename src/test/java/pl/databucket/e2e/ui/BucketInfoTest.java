package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.pages.ProjectPage;
import pl.databucket.e2e.support.Api;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.DatabucketIcons;
import pl.databucket.e2e.support.Role;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.Json.arr;
import static pl.databucket.e2e.support.Json.obj;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.UserKey.MEMBER;
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verify;
import static pl.databucket.e2e.support.Verify.verifyAll;

@UiSuite
@Area(Area.DATA)
@DisplayName("Bucket info")
class BucketInfoTest {

    private static final int AVAILABLE_TAGS = 14;

    private static Locator open(Page page) {
        Locator dialog = page.getByRole(AriaRole.DIALOG);
        Screenshots.step("Open Bucket info", () -> {
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Bucket info")).click();
            assertThat(dialog).isVisible();
        });
        return dialog;
    }

    private static void tab(Locator dialog, String name) {
        Screenshots.step("Tab " + name, () -> dialog.getByRole(AriaRole.TAB, new Locator.GetByRoleOptions().setName(name)).click());
    }

    private static Locator row(Locator dialog, String text) {
        return dialog.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(text));
    }

    private static ProjectPage openBucket(TestProject project, Page page, String bucket) {
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);
        ui.openBucket(bucket);
        return ui;
    }

    @Test
    @DisplayName("Bucket info of a member: the names without links to Settings")
    void a_member_sees_the_names_without_links(TestProject project, Page page) {
        project.createView(project.createBucket("parcels"), "all parcels", Map.of("customer", "Customer"));
        openBucket(project, page, "parcels");
        Locator dialog = open(page);
        check("no links", () -> assertThat(dialog.getByRole(AriaRole.LINK)).hasCount(0));
    }

    @Test
    @DisplayName("An admin goes from Bucket info to the bucket, its class and the view in Settings")
    void the_names_link_to_settings_for_an_admin(TestProject project, Page page) {
        Api admin = project.quietly(ADMIN);
        long classId = admin.post("/api/classes", call().body(obj("name", "parcel", "configuration", arr(
                obj("uuid", "p-1", "title", "Customer", "path", "$.customer", "type", "string")))).expect(201)).<Number>path("id").longValue();
        long bucketId = admin.post("/api/buckets", call().body(obj("name", "parcels", "icon", DatabucketIcons.outlinedJson(),
                "history", false, "protectedData", false, "roleId", Role.AGENT.id, "classId", classId)).expect(201)).<Number>path("id").longValue();
        project.createView(bucketId, "all parcels", Map.of("customer", "Customer"));
        String settings = "/project/" + project.id() + "/settings/";

        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, ADMIN);
        ui.openBucket("parcels");
        Locator adminDialog = open(page);
        verifyAll(v -> v
                .check("the bucket", () -> assertThat(adminDialog.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("parcels").setExact(true)))
                        .hasAttribute("href", java.util.regex.Pattern.compile(settings + "buckets/" + bucketId + "$")))
                .check("the class", () -> assertThat(adminDialog.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("parcel").setExact(true)))
                        .hasAttribute("href", java.util.regex.Pattern.compile(settings + "classes/" + classId + "$")))
                .check("the view", () -> assertThat(adminDialog.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("all parcels").setExact(true)))
                        .hasAttribute("href", java.util.regex.Pattern.compile(settings + "views/\\d+$"))));

        Screenshots.step("Click the class", () -> adminDialog.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("parcel").setExact(true)).click());
        verifyAll(v -> v
                .check("Settings > Classes > parcel", () -> assertThat(page).hasURL(java.util.regex.Pattern.compile(settings + "classes/" + classId + "$")))
                .check("the class is shown", () -> assertThat(page.locator("h6").filter(new Locator.FilterOptions().setHasText("parcel")).first()).isVisible()));
    }

    @Test
    void shows_the_bucket_its_tags_and_the_properties_of_its_class(TestProject project, Page page) {
        Api admin = project.quietly(ADMIN);
        long enumId = admin.post("/api/enums", call().body(obj("name", "status", "iconsEnabled", false, "items",
                arr(obj("value", "NEW", "text", "New order"), obj("value", "PAID", "text", "PAID")))).expect(201)).<Number>path("id").longValue();
        long classId = admin.post("/api/classes", call().body(obj("name", "order", "description", "an order", "configuration", arr(
                obj("uuid", "p-1", "title", "Customer", "path", "$.customer", "type", "string"),
                obj("uuid", "p-2", "title", "Status", "path", "$.status", "type", "select", "enumId", enumId)))).expect(201)).<Number>path("id").longValue();
        long bucketId = admin.post("/api/buckets", call().body(obj("name", "orders", "description", "orders of the shop",
                "icon", DatabucketIcons.outlinedJson(), "history", true, "protectedData", false,
                "roleId", Role.AGENT.id, "classId", classId,
                "indexedProperties", arr(obj("path", "$.customer", "type", "text")))).expect(201)).<Number>path("id").longValue();
        long tagId = admin.post("/api/tags", call().body(obj("name", "urgent", "description", "to do first",
                "bucketsIds", arr(bucketId))).expect(201)).<Number>path("id").longValue();
        project.createView(bucketId, "all orders", Map.of("customer", "Customer"));

        openBucket(project, page, "orders");
        Locator dialog = open(page);

        verifyAll(v -> v
                .check("the id", () -> assertThat(row(dialog, "Id").first()).containsText(String.valueOf(bucketId)))
                .check("the description", () -> assertThat(dialog).containsText("orders of the shop"))
                .check("the class", () -> assertThat(dialog).containsText("order – an order")));

        tab(dialog, "Properties");
        verifyAll(v -> v
                .check("Customer: path", () -> assertThat(row(dialog, "$.customer")).containsText("Customer"))
                .check("Customer: indexed", () -> assertThat(row(dialog, "$.customer").locator("svg:has(title:text-is('Yes'))")).isVisible())
                .check("Status: values", () -> assertThat(row(dialog, "$.status")).containsText("NEW (New order), PAID"))
                .check("Status: not indexed", () -> assertThat(row(dialog, "$.status").locator("svg:has(title:text-is('No'))")).isVisible()));

        tab(dialog, "Tags");
        verifyAll(v -> v
                .check("the tag: id", () -> assertThat(row(dialog, "urgent")).containsText(String.valueOf(tagId)))
                .check("the tag: description", () -> assertThat(row(dialog, "urgent")).containsText("to do first")));

        page.context().grantPermissions(List.of("clipboard-read", "clipboard-write"));
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Copy the id " + tagId)).click();
        check("the button says it is copied", () -> assertThat(page.getByRole(AriaRole.TOOLTIP)).hasText("Copied"));
        verify("the clipboard", page.evaluate("navigator.clipboard.readText()"), String.valueOf(tagId));
        check("no frame around the clicked cell", () -> assertThat(row(dialog, "urgent").getByRole(AriaRole.GRIDCELL).first())
                .hasCSS("outline-style", "none"));
        Screenshots.screenshot("copied");
    }

    @Test
    void the_header_of_the_properties_stays_while_scrolling(TestProject project, Page page) {
        Api admin = project.quietly(ADMIN);
        List<Map<String, Object>> properties = IntStream.rangeClosed(1, 40).mapToObj(i ->
                Map.<String, Object>of("uuid", "p-" + i, "title", "Field " + i, "path", "$.field" + i, "type", "string")).toList();
        long classId = admin.post("/api/classes", call().body(obj("name", "wide", "configuration", properties)).expect(201))
                .<Number>path("id").longValue();
        long bucketId = admin.post("/api/buckets", call().body(obj("name", "wide", "icon", DatabucketIcons.outlinedJson(),
                "history", false, "protectedData", false, "roleId", Role.AGENT.id, "classId", classId)).expect(201)).<Number>path("id").longValue();
        project.createView(bucketId, "all", Map.of("field1", "Field 1"));

        openBucket(project, page, "wide");
        Locator dialog = open(page);
        tab(dialog, "Properties");
        Locator header = dialog.getByRole(AriaRole.COLUMNHEADER).filter(new Locator.FilterOptions().setHasText("Path"));
        double top = header.boundingBox().y;
        Screenshots.step("Scroll to the last property", () -> {
            row(dialog, "$.field1").first().hover();
            page.mouse().wheel(0, 5000);
            assertThat(row(dialog, "$.field40")).isInViewport();
            Screenshots.screenshot("scrolled");
        });

        check("the header is in view", () -> assertThat(header).isInViewport());
        verify("the header is where it was", Math.abs(header.boundingBox().y - top) < 1, true);
    }

    @Test
    void is_without_the_tags_when_the_view_does_not_show_them(TestProject project, Page page) {
        long bucketId = project.createBucket("orders");
        project.createView(bucketId, "all orders", Map.of("customer", "Customer"),
                IntStream.rangeClosed(1, 17).filter(id -> id != AVAILABLE_TAGS).boxed().toList());

        openBucket(project, page, "orders");
        Locator dialog = open(page);

        check("no tab of the tags", () -> assertThat(dialog.getByRole(AriaRole.TAB)).hasText(new String[]{"Bucket", "Properties"}));
        tab(dialog, "Properties");
        check("no class", () -> assertThat(dialog).containsText("The bucket has no class"));
    }
}
