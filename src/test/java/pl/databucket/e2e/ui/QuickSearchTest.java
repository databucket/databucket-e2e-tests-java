package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.pages.ProjectPage;
import pl.databucket.e2e.pages.SettingsPage;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;

import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.Json.arr;
import static pl.databucket.e2e.support.Json.obj;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.UserKey.MEMBER;
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verifyAll;

@UiSuite
@Area(Area.DATA)
@DisplayName("Search (Ctrl+K)")
class QuickSearchTest {

    private long ordersId;

    @BeforeEach
    void buckets(TestProject project) {
        ordersId = project.createBucket("orders");
        project.createView(ordersId, "all orders", obj("customer", "Customer"));
        project.createView(ordersId, "to ship", obj("status", "Status"));
        project.createView(project.createBucket("parcels"), "all parcels", obj("customer", "Customer"));
    }

    private static Locator dialog(Page page) {
        return page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Search"));
    }

    private static Locator options(Page page) {
        return dialog(page).getByRole(AriaRole.OPTION);
    }

    private static void search(Page page, String text) {
        Screenshots.step("Search \"" + text + "\"", () -> {
            dialog(page).getByRole(AriaRole.COMBOBOX).fill(text);
            Screenshots.screenshot("found");
        });
    }

    @Test
    @DisplayName("Ctrl+K in the data: a bucket by a part of its name, Enter opens it")
    void opens_a_bucket(TestProject project, Page page) {
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);
        ui.openBucket("orders");

        Screenshots.step("Press Ctrl+K", () -> {
            page.keyboard().press("Control+k");
            assertThat(dialog(page)).isVisible();
            // nothing typed: the buckets last opened
            assertThat(options(page).first()).containsText("orders");
        });
        search(page, "parc");
        check("parcels first", () -> assertThat(options(page).first()).containsText("parcels"));
        Screenshots.step("Enter", () -> page.keyboard().press("Enter"));
        verifyAll(v -> v
                .check("the search is closed", () -> assertThat(dialog(page)).isHidden())
                .check("parcels is the active tab", () -> assertThat(page.getByRole(AriaRole.TAB,
                        new Page.GetByRoleOptions().setName("parcels").setSelected(true))).isVisible())
                .check("the address of parcels", () -> assertThat(page).hasURL(Pattern.compile("/bucket/parcels$"))));
    }

    @Test
    @DisplayName("A view of the open bucket: its table shows the view; a member finds no Settings")
    void opens_a_view_of_the_active_bucket(TestProject project, Page page) {
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);
        ui.openBucket("orders");

        Screenshots.step("Click Search", () -> page.getByRole(AriaRole.BANNER)
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Search")).click());
        search(page, "views");
        check("no pages of Settings", () -> assertThat(options(page).filter(new Locator.FilterOptions().setHasText("Settings"))).hasCount(0));
        search(page, "ship");
        Screenshots.step("Choose orders › to ship", () -> options(page)
                .filter(new Locator.FilterOptions().setHasText("orders › to ship")).click());
        check("the view to ship", () -> assertThat(ui.main().locator("button[aria-haspopup=menu]")
                .filter(new Locator.FilterOptions().setHasText("to ship"))).isVisible());
    }

    @Test
    @DisplayName("An admin in Settings: a bucket opens its table, an item of Settings its page")
    void an_admin_goes_from_settings(TestProject project, Page page) {
        long classId = project.quietly(ADMIN).post("/api/classes", call().body(obj("name", "parcel", "configuration", arr(
                obj("uuid", "p-1", "title", "Customer", "path", "$.customer", "type", "string")))).expect(201)).<Number>path("id").longValue();
        String base = "/project/" + project.id();
        new ProjectPage(page).openAs(project, ADMIN, "/settings/views");
        new SettingsPage(page).waitUntilLoaded("Views");

        Screenshots.step("Press Ctrl+K", () -> page.keyboard().press("Control+k"));
        search(page, "parcel");
        Screenshots.step("Choose the class parcel", () -> options(page)
                .filter(new Locator.FilterOptions().setHasText("Settings › Classes")).click());
        check("Settings > Classes > parcel", () -> assertThat(page).hasURL(Pattern.compile(base + "/settings/classes/" + classId + "$")));

        Screenshots.step("Press Ctrl+K", () -> page.keyboard().press("Control+k"));
        search(page, "orders");
        Screenshots.step("Enter", () -> page.keyboard().press("Enter"));
        verifyAll(v -> v
                .check("the address of orders", () -> assertThat(page).hasURL(Pattern.compile(base + "/bucket/orders$")))
                .check("orders is the active tab", () -> assertThat(page.getByRole(AriaRole.TAB,
                        new Page.GetByRoleOptions().setName("orders").setSelected(true))).isVisible()));
    }
}
