package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.model.ManagedUser;
import pl.databucket.e2e.pages.ManagementUsersPage;
import pl.databucket.e2e.pages.ProjectPage;
import pl.databucket.e2e.pages.SettingsPage;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.Role;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;

import java.util.Set;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.Json.arr;
import static pl.databucket.e2e.support.Json.obj;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.UserKey.MEMBER;
import static pl.databucket.e2e.support.UserKey.ROBOT;
import static pl.databucket.e2e.support.Verify.check;
import static pl.databucket.e2e.support.Verify.verifyAll;

@UiSuite
@Area(Area.DATA)
@DisplayName("Search (Ctrl+K)")
class QuickSearchTest {

    private long ordersId;
    private long orderRow;
    private long parcelRow;

    @BeforeEach
    void buckets(TestProject project) {
        ordersId = project.createBucket("orders");
        project.createView(ordersId, "all orders", obj("customer", "Customer"));
        project.createView(ordersId, "to ship", obj("status", "Status"));
        project.createView(project.createBucket("parcels"), "all parcels", obj("customer", "Customer"));
        orderRow = addRow(project, "orders", "Anna");
        addRow(project, "orders", "Carl");
        parcelRow = addRow(project, "parcels", "Bruno");
    }

    private static long addRow(TestProject project, String bucket, String customer) {
        return project.quietly(ROBOT).post("/api/bucket/" + bucket, call().body(obj("properties", obj("customer", customer))).expect(201))
                .<Number>path("id").longValue();
    }

    private static Locator rowChip(Page page, long id) {
        return page.locator(".MuiChip-root").filter(new Locator.FilterOptions().setHasText("Row " + id));
    }

    private static Locator details(Page page) {
        return page.getByRole(AriaRole.DIALOG).filter(new Locator.FilterOptions().setHasText("Data details"));
    }

    private static Locator dialog(Page page) {
        return page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Search"));
    }

    private static Locator options(Page page) {
        return dialog(page).getByRole(AriaRole.OPTION);
    }

    private static Locator option(Page page, String... texts) {
        Locator found = options(page);
        for (String text : texts)
            found = found.filter(new Locator.FilterOptions().setHasText(text));
        return found;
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

    @Test
    @DisplayName("A row by its id: in the buckets last opened, or \"bucket id\" in another bucket; Enter opens its details")
    void opens_a_row_by_its_id(TestProject project, Page page) {
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);
        ui.openBucket("orders");
        String base = "/project/" + project.id();

        Screenshots.step("Press Ctrl+K", () -> page.keyboard().press("Control+k"));
        search(page, String.valueOf(orderRow));
        verifyAll(v -> v
                .check("the row of orders first, with its properties", () -> assertThat(options(page).first())
                        .containsText("orders › " + orderRow + "customer: Anna"))
                .check("not the row of parcels (not opened)", () -> assertThat(options(page)
                        .filter(new Locator.FilterOptions().setHasText("parcels › "))).hasCount(0)));
        Screenshots.step("Enter", () -> page.keyboard().press("Enter"));
        verifyAll(v -> v
                .check("the details of the row", () -> assertThat(details(page)).isVisible())
                .check("the address of the row", () -> assertThat(page).hasURL(Pattern.compile(base + "/bucket/orders/data/" + orderRow + "$"))));
        Screenshots.step("Close the details", () -> page.keyboard().press("Escape"));
        verifyAll(v -> v
                .check("only the row in the table", () -> assertThat(ui.row("Carl")).isHidden())
                .check("the row", () -> assertThat(ui.row("Anna")).isVisible())
                .check("its chip", () -> assertThat(rowChip(page, orderRow)).isVisible()));
        Screenshots.step("Remove the chip", () -> rowChip(page, orderRow).locator(".MuiChip-deleteIcon").click());
        verifyAll(v -> v
                .check("all rows again", () -> assertThat(ui.row("Carl")).isVisible())
                .check("no chip", () -> assertThat(rowChip(page, orderRow)).isHidden()));

        Screenshots.step("Press Ctrl+K", () -> page.keyboard().press("Control+k"));
        search(page, "parc " + parcelRow);
        // Enter at once: the row is opened once it is read
        Screenshots.step("Enter", () -> page.keyboard().press("Enter"));
        verifyAll(v -> v
                .check("the details of the row", () -> assertThat(details(page)).containsText("Bruno"))
                .check("the address of the row", () -> assertThat(page).hasURL(Pattern.compile(base + "/bucket/parcels/data/" + parcelRow + "$"))));
        Screenshots.step("Close the details", () -> page.keyboard().press("Escape"));
        // the tabs are hidden from the accessibility tree while the dialog is open
        check("parcels is the active tab", () -> assertThat(page.getByRole(AriaRole.TAB,
                new Page.GetByRoleOptions().setName("parcels").setSelected(true))).isVisible());

        Screenshots.step("Press Ctrl+K", () -> page.keyboard().press("Control+k"));
        search(page, "orders 987654");
        check("no row of an id that isn't there", () -> assertThat(dialog(page)).containsText("Nothing found."));
    }

    @Test
    @DisplayName("An admin finds users, teams and jobs of Settings by name")
    void an_admin_finds_users_teams_and_jobs(TestProject project, Page page) {
        project.quietly(ADMIN).post("/api/teams", call().body(obj("name", "night shift")).expect(201));
        long taskId = project.quietly(ADMIN).post("/api/tasks", call().body(obj("name", "ship it", "bucketsIds", arr(ordersId),
                "configuration", obj("properties", arr(), "actions", obj("type", "modify", "setReserved", true, "reserved", false))))
                .expect(201)).<Number>path("id").longValue();
        long jobId = project.quietly(ADMIN).post("/api/task-schedules", call().body(obj("name", "nightly shipping",
                "taskId", taskId, "bucketId", ordersId, "cron", "", "keyword", "ship", "timeZone", "UTC", "enabled", true,
                "rules", arr(arr("id", ">", 0)))).expect(201)).<Number>path("id").longValue();
        String member = project.user(MEMBER).username();
        String base = "/project/" + project.id();
        new ProjectPage(page).openAs(project, ADMIN, "/settings/views");
        new SettingsPage(page).waitUntilLoaded("Views");

        Screenshots.step("Press Ctrl+K", () -> page.keyboard().press("Control+k"));
        search(page, "night");
        verifyAll(v -> v
                .check("the team", () -> assertThat(option(page, "night shift", "Settings › Teams")).hasCount(1))
                .check("the job", () -> assertThat(option(page, "nightly shipping", "Settings › Jobs")).hasCount(1)));
        Screenshots.step("Choose the job", () -> options(page).filter(new Locator.FilterOptions().setHasText("Settings › Jobs")).click());
        check("Settings > Jobs > nightly shipping", () -> assertThat(page).hasURL(Pattern.compile(base + "/settings/jobs/" + jobId + "$")));

        Screenshots.step("Press Ctrl+K", () -> page.keyboard().press("Control+k"));
        search(page, member);
        check("not the users of Management (super only)", () -> assertThat(option(page, "Management › Users")).hasCount(0));
        Screenshots.step("Choose the member", () -> options(page).filter(new Locator.FilterOptions().setHasText("Settings › Users")).first().click());
        check("Settings > Users > the member", () -> assertThat(page).hasURL(Pattern.compile(base + "/settings/users/\\d+$")));
    }

    @Test
    @DisplayName("Protected data: a member finds only the rows reserved by them, other rows as if they weren't there")
    void a_member_finds_only_own_rows_of_protected_data(TestProject project, Page page) {
        long vaultId = project.createBucket("vault", true, true);
        project.createView(vaultId, "all secrets", obj("customer", "Customer"));
        long othersRow = project.quietly(ROBOT).post("/api/bucket/vault", call().body(obj("reserved", true,
                "properties", obj("customer", "Bruno"))).expect(201)).<Number>path("id").longValue();
        long freeRow = project.quietly(ROBOT).post("/api/bucket/vault", call().body(obj("reserved", false,
                "properties", obj("customer", "Free"))).expect(201)).<Number>path("id").longValue();
        long ownRow = project.quietly(MEMBER).post("/api/bucket/vault", call().body(obj("reserved", true,
                "properties", obj("customer", "Anna"))).expect(201)).<Number>path("id").longValue();
        ProjectPage ui = new ProjectPage(page);
        ui.openAs(project, MEMBER);
        ui.openBucket("vault");

        Screenshots.step("Press Ctrl+K", () -> page.keyboard().press("Control+k"));
        search(page, "vault " + othersRow);
        check("not the row reserved by another user", () -> assertThat(dialog(page)).containsText("Nothing found."));
        search(page, String.valueOf(freeRow));
        check("not a free row", () -> assertThat(dialog(page)).containsText("Nothing found."));
        search(page, "vault " + ownRow);
        check("the own row", () -> assertThat(options(page).first()).containsText("vault › " + ownRow + "customer: Anna"));
        check("nothing of the others in the page", () -> assertThat(dialog(page)).not().containsText("Bruno"));
    }

    @Test
    @DisplayName("A super admin finds the users of Management by a part of the name or the email, not the deleted ones")
    void a_super_admin_finds_users_of_management(TestProject project, Page page) {
        String name = "e2e-qs-" + Long.toString(System.currentTimeMillis(), 36);
        ManagedUser user = project.management().users().create(new ManagedUser().username(name + "-on").email(name + "@mail.test")
                .enabled(true).rolesIds(Set.of((short) Role.MEMBER.id)).projectsIds(Set.of((int) project.id())));
        ManagedUser gone = project.management().users().create(new ManagedUser().username(name + "-gone").enabled(true)
                .rolesIds(Set.of((short) Role.MEMBER.id)).projectsIds(Set.of((int) project.id())));
        project.management().users().delete(gone.id);
        new ManagementUsersPage(page).openAsSuper(project);

        Screenshots.step("Press Ctrl+K", () -> page.keyboard().press("Control+k"));
        search(page, name);
        verifyAll(v -> v
                .check("the user, with the email", () -> assertThat(option(page, name + "-on", "Management › Users", name + "@mail.test")).hasCount(1))
                .check("not the deleted user", () -> assertThat(option(page, name + "-gone")).hasCount(0)));
        search(page, name + "@mail");
        check("by the email", () -> assertThat(option(page, name + "-on", "Management › Users")).hasCount(1));
        Screenshots.step("Enter", () -> page.keyboard().press("Enter"));
        verifyAll(v -> v
                .check("Management > Users > the user", () -> assertThat(page).hasURL(Pattern.compile("/management/users/" + user.id + "$")))
                .check("the user is chosen", () -> assertThat(page.getByRole(AriaRole.HEADING,
                        new Page.GetByRoleOptions().setName(name + "-on"))).isVisible()));
    }
}
