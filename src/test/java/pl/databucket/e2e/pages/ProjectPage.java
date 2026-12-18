package pl.databucket.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.MouseButton;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.Json;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.TestUser;
import pl.databucket.e2e.support.UserKey;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.Json.obj;

/** The project frontend: the bucket list in the drawer and the data grid of the open bucket. */
public final class ProjectPage {

    private final Page page;

    public ProjectPage(Page page) {
        this.page = page;
    }

    public Locator main() {
        return page.getByRole(AriaRole.MAIN);
    }

    public Locator searchBox() {
        return main().getByRole(AriaRole.TEXTBOX, new Locator.GetByRoleOptions().setName("Search"));
    }

    public Locator addButton() {
        return main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Add"));
    }

    public Locator pagination() {
        return main().getByText(Pattern.compile("^\\d+[-–]\\d+ of \\d+$"));
    }

    /**
     * Opens the project as the user without going through the login form: the token is put where the login page
     * puts it. Tests of the login page itself use {@link LoginPage}.
     */
    public void openAs(TestProject project, UserKey key) {
        openAs(project, key, "");
    }

    /** As {@link #openAs(TestProject, UserKey)}, at a page of the project, e.g. "/settings/jobs". */
    public void openAs(TestProject project, UserKey key, String path) {
        TestUser user = project.user(key);
        Screenshots.step("Open the project" + path + " as " + key.key() + " (" + user.username() + ")", () -> {
            Map<String, Object> session = obj(
                    "user-name", user.username(),
                    "token", project.token(key),
                    "project-id", String.valueOf(project.id()),
                    "roles", rolesOf(user.role().name()));
            // only once, so a sign-out in the test isn't undone by a reload
            page.addInitScript("""
                    (values => {
                      if (sessionStorage.getItem('e2e-session')) return;
                      sessionStorage.setItem('e2e-session', '1');
                      for (const [name, value] of Object.entries(values)) localStorage.setItem(name, value);
                    })(%s);
                    """.formatted(Json.write(session)));
            page.navigate("/project/" + project.id() + path);
        });
    }

    public Locator bucket(String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    public void openBucket(String name) {
        Screenshots.step("Open bucket " + name, () -> {
            bucket(name).click();
            assertThat(page.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName(name).setSelected(true))).isVisible();
        });
    }

    /** A data row of the grid containing the text. */
    public Locator row(String text) {
        return main().getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(text));
    }

    public void search(String text) {
        Screenshots.step("Search \"" + text + "\"", () -> searchBox().fill(text));
    }

    /** Adds a row: its fields are written in the cells (by the column titles) of the new row, then saved. */
    public void addRow(Map<String, ?> values) {
        Screenshots.step("Add a row " + Json.write(values), () -> {
            addButton().click();
            writeCells(main().locator(".row-new"), values);
            save();
        });
    }

    // the cell of the column: the header and the cells have the same aria-colindex
    private Locator cell(Locator row, String column) {
        String index = columnHeader(column).getAttribute("aria-colindex");
        return row.locator("[role=gridcell][aria-colindex='" + index + "']");
    }

    private Locator columnHeader(String column) {
        return main().getByRole(AriaRole.COLUMNHEADER).filter(new Locator.FilterOptions()
                .setHasText(Pattern.compile("^" + column + "$")));
    }

    // a double click opens the cell, Enter closes it; nothing is sent until Save
    private void writeCells(Locator row, Map<String, ?> values) {
        values.forEach((column, value) -> {
            Locator cell = cell(row, column);
            cell.dblclick();
            Locator input = cell.getByRole(AriaRole.TEXTBOX);
            input.fill(String.valueOf(value));
            input.press("Enter");
            assertThat(cell).hasText(String.valueOf(value));
        });
    }

    // saves the changed cells; the button is there only with unsaved changes
    private void save() {
        Screenshots.screenshot("edited");
        Locator save = main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save").setExact(true));
        save.click();
        assertThat(save).isHidden();
    }

    // an action of a row: a click selects the row, its actions are next to the view selector
    private void rowAction(String row, String action) {
        row(row).getByRole(AriaRole.GRIDCELL).last().click();
        Screenshots.screenshot("selected row");
        selectionButton(action).click();
    }

    /** Opens the menu of the right mouse button on a cell of the row containing the text; gives its items. */
    public List<String> rowMenu(String row, String column) {
        return Screenshots.step("Right click " + column + " of the row " + row, () -> {
            cell(row(row), column).click(new Locator.ClickOptions().setButton(MouseButton.RIGHT));
            Locator items = page.getByRole(AriaRole.MENUITEM);
            assertThat(items.first()).isVisible();
            Screenshots.screenshot("menu");
            return items.allInnerTexts().stream().map(String::trim).toList();
        });
    }

    /** Chooses an item of the open menu of a row. */
    public void chooseInRowMenu(String item) {
        Screenshots.step("Choose " + item, () -> {
            page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName(item).setExact(true)).click();
            assertThat(page.getByRole(AriaRole.MENU)).isHidden();
        });
    }

    /** Edits the row containing the text: the fields by their column titles. */
    public void editRow(String row, Map<String, ?> values) {
        Screenshots.step("Edit the row " + row + ": " + Json.write(values), () -> {
            // by the id: the text of the row may be the edited one
            writeCells(main().locator("[role=row][data-id='" + row(row).getAttribute("data-id") + "']"), values);
            save();
        });
    }

    /** Deletes the row containing the text, confirming the dialog "Delete 1 row?". */
    public void deleteRow(String row) {
        Screenshots.step("Delete the row " + row, () -> {
            rowAction(row, "Delete");
            confirmDelete();
        });
    }

    private void confirmDelete() {
        Locator dialog = page.getByRole(AriaRole.DIALOG).filter(new Locator.FilterOptions()
                .setHasText(Pattern.compile("^Delete \\d+ rows?\\?")));
        assertThat(dialog).isVisible();
        Screenshots.screenshot("question");
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Delete")).click();
        assertThat(dialog).isHidden();
    }

    /** Opens the history of the row containing the text. */
    public DataHistoryDialog openHistory(String row) {
        DataHistoryDialog dialog = new DataHistoryDialog(page);
        Screenshots.step("Open the history of the row " + row, () -> {
            rowAction(row, "Data history");
            assertThat(dialog.dialog()).isVisible();
        });
        return dialog;
    }

    /** Opens the details of the row containing the text. */
    public Locator openDetails(String row) {
        Locator dialog = page.getByRole(AriaRole.DIALOG).filter(new Locator.FilterOptions().setHasText("Data details"));
        Screenshots.step("Open the details of the row " + row, () -> {
            rowAction(row, "Data details");
            assertThat(dialog).isVisible();
        });
        return dialog;
    }

    /** Selects the rows containing the texts with their checkboxes. */
    public void select(String... rows) {
        Screenshots.step("Select the rows " + String.join(", ", rows), () -> {
            for (String row : rows) row(row).getByRole(AriaRole.CHECKBOX).check();
            assertThat(main().getByText(Pattern.compile("^" + rows.length + " rows? selected$"))).isVisible();
        });
    }

    /** A button of the toolbar shown for the selected rows (Reserve, Release, Delete, Set tag...). */
    public Locator selectionButton(String name) {
        return main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name).setExact(true));
    }

    /** The message shown after an action (e.g. "Reserved 2 data row(s)"). */
    public Locator message() {
        return main().getByRole(AriaRole.ALERT);
    }

    /** Reserves (or releases) the row containing the text with its action and waits for the message. */
    public void reserveRow(String row, boolean reserve) {
        String action = reserve ? "Reserve" : "Release";
        Screenshots.step(action + " the row " + row, () -> {
            rowAction(row, action);
            assertThat(message()).containsText(reserve ? "reserved" : "released");
        });
    }

    /** Reserves (or releases) the selected rows and waits for the message. */
    public void reserveSelected(boolean reserve) {
        String action = reserve ? "Reserve" : "Release";
        Screenshots.step(action + " the selected rows", () -> {
            selectionButton(action).click();
            assertThat(message()).isVisible();
        });
    }

    /** Deletes the selected rows, confirming the dialog "Delete N rows?". */
    public void deleteSelected() {
        Screenshots.step("Delete the selected rows", () -> {
            selectionButton("Delete").click();
            confirmDelete();
            assertThat(message()).isVisible();
        });
    }

    /** Sorts by the column (a click on its title: ascending, the next one descending). */
    public void sortBy(String column) {
        Screenshots.step("Sort by " + column, () -> columnHeader(column).click());
    }

    /** The texts of a column of the shown rows, from the top. */
    public List<String> column(String title) {
        return main().locator("[role=row][data-id]").all().stream()
                .map(row -> cell(row, title).innerText().strip()).toList();
    }

    /** Opens the dialog "Task execution" of the toolbar. */
    public TaskExecutionDialog openTaskExecution() {
        TaskExecutionDialog dialog = new TaskExecutionDialog(page);
        Screenshots.step("Open Task execution", () -> {
            main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Task execution")).click();
            assertThat(dialog.dialog()).isVisible();
        });
        return dialog;
    }

    /** Opens the rich filter dialog. */
    public RichFilterDialog openRichFilter() {
        RichFilterDialog dialog = new RichFilterDialog(page);
        Screenshots.step("Open the rich filter", () -> {
            main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Rich filter")).click();
            assertThat(dialog.dialog()).isVisible();
        });
        return dialog;
    }

    /** The Import/Export button of the toolbar; its name lists the enabled features, e.g. "Import / Export / Generate". */
    public Locator importExportButton() {
        return main().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions()
                .setName(Pattern.compile("^(Import|Export|Generate)( |$)")));
    }

    /** The items of the Import/Export menu (empty when the view has none of these features). */
    public List<String> importExportMenu() {
        return Screenshots.step("Read the Import/Export menu", () -> {
            if (importExportButton().count() == 0)
                return List.of();
            importExportButton().click();
            Locator items = page.getByRole(AriaRole.MENUITEM);
            assertThat(items.first()).isVisible();
            List<String> texts = items.allTextContents();
            Screenshots.screenshot("menu");
            page.keyboard().press("Escape");
            assertThat(items.first()).isHidden();
            return texts;
        });
    }

    /** Opens the dialog "Generate data" from the Import/Export menu. */
    public GenerateDataDialog openGenerateData() {
        GenerateDataDialog dialog = new GenerateDataDialog(page);
        Screenshots.step("Open Generate data", () -> {
            importExportButton().click();
            page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName("Generate data…")).click();
            assertThat(dialog.dialog()).isVisible();
        });
        return dialog;
    }

    private static String rolesOf(String role) {
        List<String> order = List.of("ROBOT", "MEMBER", "ADMIN", "SUPER");
        List<String> roles = new java.util.ArrayList<>(order.subList(0, order.indexOf(role) + 1));
        java.util.Collections.reverse(roles);
        return String.join(",", roles);
    }
}
