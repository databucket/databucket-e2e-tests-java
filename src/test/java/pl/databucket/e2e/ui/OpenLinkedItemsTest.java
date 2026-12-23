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
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verifyAll;

/** The icons that open the page of a chosen (a field) or linked (a row) item of Settings; not shown while editing. */
@UiSuite
@Area(Area.SETTINGS)
@DisplayName("Open linked items")
class OpenLinkedItemsTest {

    private static final String BUCKET = "orders";
    private static final String VIEW = "all orders";

    private long viewId;
    private Map<String, Object> columns;
    private long bucketId;

    @BeforeEach
    void view(TestProject project) {
        bucketId = project.createBucket(BUCKET);
        viewId = project.createView(bucketId, VIEW, obj("number", "Number"));
        columns = project.quietly(ADMIN).get("/api/columns", call().expect(200)).<List<Map<String, Object>>>path("").get(0);
    }

    private static MasterDetailPage openViews(TestProject project, Page page) {
        new ProjectPage(page).openAs(project, ADMIN, "/settings/views");
        new SettingsPage(page).waitUntilLoaded("Views");
        return new MasterDetailPage(page);
    }

    private static Locator link(MasterDetailPage ui, String name) {
        return ui.details().getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Open \"" + name + "\"").setExact(true));
    }

    private static Pattern address(TestProject project, String item) {
        return Pattern.compile("/project/" + project.id() + "/settings/" + item + "$");
    }

    private static Locator title(MasterDetailPage ui, String name) {
        return ui.details().getByRole(AriaRole.HEADING, new Locator.GetByRoleOptions().setName(name).setExact(true)).first();
    }

    @Test
    @DisplayName("The columns of a view open from its field, Back returns to the view")
    void opens_the_columns_of_a_view(TestProject project, Page page) {
        String name = (String) columns.get("name");
        MasterDetailPage ui = openViews(project, page);
        check("no link without a filter", () -> assertThat(ui.details().locator("form")
                .getByRole(AriaRole.LINK)).hasCount(1));
        Screenshots.step("Open the columns", () -> link(ui, name).click());
        verifyAll(v -> v
                .check("the address of the columns", () -> assertThat(page).hasURL(address(project, "columns/" + columns.get("id"))))
                .check("the columns are chosen", () -> assertThat(title(ui, name)).isVisible()));
        Screenshots.step("Back", () -> page.goBack());
        verifyAll(v -> v
                .check("the address of the view", () -> assertThat(page).hasURL(address(project, "views/" + viewId)))
                .check("the view is chosen", () -> assertThat(title(ui, VIEW)).isVisible()));
    }

    @Test
    @DisplayName("A bucket of a view opens from its row")
    void opens_a_linked_bucket(TestProject project, Page page) {
        MasterDetailPage ui = openViews(project, page);
        ui.openTab("Buckets");
        Screenshots.step("Open the bucket", () -> {
            ui.row(BUCKET).hover();
            assertThat(link(ui, BUCKET)).hasCSS("opacity", "1");
            link(ui, BUCKET).click();
        });
        verifyAll(v -> v
                .check("the address of the bucket", () -> assertThat(page).hasURL(address(project, "buckets/" + bucketId)))
                .check("the bucket is chosen", () -> assertThat(title(ui, BUCKET)).isVisible()));
    }

    @Test
    @DisplayName("No links while the view is edited")
    void no_links_while_editing(TestProject project, Page page) {
        MasterDetailPage ui = openViews(project, page);
        check("a link before", () -> assertThat(link(ui, (String) columns.get("name"))).isVisible());
        ui.edit();
        check("no link in the fields", () -> assertThat(ui.details().getByRole(AriaRole.LINK)).hasCount(0));
        ui.openTab("Buckets");
        check("no link in the rows", () -> assertThat(ui.details().getByRole(AriaRole.LINK)).hasCount(0));
    }
}
