package pl.databucket.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.MouseButton;
import pl.databucket.e2e.support.Json;
import pl.databucket.e2e.support.Screenshots;

import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * A page of Settings or Management with the list of the items on the left and the chosen one in tabs on the right. The item is edited as a whole: Edit or Add, changes in any tab, one Save.
 */
public final class MasterDetailPage {

    private static final java.util.regex.Pattern EDITING = java.util.regex.Pattern.compile("MuiDataGrid-cell--editing");

    private final Page page;

    public MasterDetailPage(Page page) {
        this.page = page;
    }

    /** The list, named after the page, e.g. "Teams". */
    public Locator list(String title) {
        return page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName(title).setExact(true));
    }

    /** The chosen item: its name with the actions, the tabs and what is in the open one. */
    public Locator details() {
        return page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Details of the"));
    }

    public Locator button(String name) {
        return details().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name).setExact(true));
    }

    /** A row of the table in the open tab (a user of the team). */
    public Locator row(String text) {
        return details().getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(text));
    }

    /** The rows of the table in the open tab, without its header. */
    public Locator rows() {
        return details().locator(".MuiDataGrid-row");
    }

    public Locator field(String name) {
        return details().getByRole(AriaRole.TEXTBOX, new Locator.GetByRoleOptions().setName(name).setExact(true));
    }

    /**
     * A tab by its name; the number after it is a part of its text ("Users (2)"). On a page with the tabs side by side
     * (Enums, Classes, Teams, Users of the project): the title of the panel.
     */
    public Locator tab(String name) {
        return details().getByRole(AriaRole.TAB, new Locator.GetByRoleOptions().setName(name))
                .or(panelTitle(name));
    }

    private Locator panelTitle(String name) {
        // the title of a panel: "Items (4)", h4 in a combined one (Available in); the name of the item over the panels is a heading too
        return details().locator("h3, h4").filter(new Locator.FilterOptions()
                .setHasText(java.util.regex.Pattern.compile("^" + name.replaceAll("[^\\w ]", "\\\\$0") + "( \\(\\d+\\))?$", java.util.regex.Pattern.CASE_INSENSITIVE)));
    }


    public Locator question() {
        return page.getByRole(AriaRole.DIALOG);
    }

    public void choose(String title, String item) {
        Screenshots.step("Choose " + item, () -> clickItem(title, item));
    }

    /** Clicks an item without waiting for it to be shown: a changed one that is being edited asks first. */
    private void clickItem(String title, String item) {
        list(title).getByRole(AriaRole.GRIDCELL, new Locator.GetByRoleOptions().setName(listName(item))).click();
    }

    /**
     * The name of an item in the list, with what may follow it in brackets: a count ("QA (4)") or a state ("(disabled)").
     * Playwright passes the pattern to JavaScript: no \\Q..\\E of Pattern.quote.
     */
    public static java.util.regex.Pattern listName(String name) {
        return java.util.regex.Pattern.compile("^" + name.replaceAll("[^\\w ]", "\\\\$0") + "( ?\\([^)]*\\))*$");
    }

    /**
     * Opens a tab. A panel (side by side with others, or one under the other in a tab like "Available in") may be open
     * already, or it is in another tab: the tabs are tried one by one.
     */
    public void openTab(String name) {
        Locator tabByName = details().getByRole(AriaRole.TAB, new Locator.GetByRoleOptions().setName(name));
        // a tab, a panel or (panels in the first tab) any tab: wait for it, then see which one
        tabByName.or(panelTitle(name)).or(details().getByRole(AriaRole.TAB)).first().waitFor();
        if (panelTitle(name).count() > 0)
            return;
        Screenshots.step("Tab " + name, () -> {
            if (tabByName.count() > 0) {
                tabByName.click();
                assertThat(tabByName).hasAttribute("aria-selected", "true");
            } else {
                Locator tabs = details().getByRole(AriaRole.TAB);
                for (int i = 0; i < tabs.count() && panelTitle(name).count() == 0; i++) {
                    tabs.nth(i).click();
                    assertThat(tabs.nth(i)).hasAttribute("aria-selected", "true");
                }
                assertThat(panelTitle(name)).isVisible();
            }
        });
    }

    public void add(String title) {
        Screenshots.step("Add", () -> {
            list(title).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Add").setExact(true)).click();
            assertThat(button("Save")).isVisible();
        });
    }

    public void edit() {
        Screenshots.step("Edit", () -> {
            button("Edit").click();
            assertThat(button("Save")).isVisible();
        });
    }

    public void fill(Map<String, ?> fields) {
        Screenshots.step("Fill " + Json.write(fields), () ->
                fields.forEach((name, value) -> field(name).fill(String.valueOf(value))));
    }

    public void check(String row, boolean checked) {
        Screenshots.step((checked ? "Check " : "Uncheck ") + row, () ->
                row(row).getByRole(AriaRole.CHECKBOX).setChecked(checked));
    }

    /** Saves and waits until the edit is closed. */
    public void save() {
        Screenshots.step("Save", () -> {
            saveItem().click();
            // not "Edit is visible": the rows of an edited list have it too
            assertThat(saveItem()).isHidden();
        });
    }

    public void click(String button) {
        Screenshots.step(button, () -> button(button).click());
    }

    /** Answers the question about the unsaved changes: "Keep editing" or "Discard". */
    public void answer(String button) {
        Screenshots.step(button, () -> {
            question().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(button)).click();
            assertThat(question()).isHidden();
        });
    }

    /** Chooses an option of a list among the fields ("Class", "Columns"). */
    public void chooseOption(String name, String option) {
        Screenshots.step(name + ": " + option, () -> {
            combobox(name).click();
            page.getByRole(AriaRole.OPTION, new Page.GetByRoleOptions().setName(option).setExact(true)).click();
        });
    }

    public Locator combobox(String name) {
        return details().getByRole(AriaRole.COMBOBOX, new Locator.GetByRoleOptions().setName(name).setExact(true));
    }

    /** Checks a field, e.g. "History". */
    public void checkField(String name) {
        Screenshots.step("Check " + name, () -> details().getByRole(AriaRole.CHECKBOX,
                new Locator.GetByRoleOptions().setName(name).setExact(true)).check());
    }

    /** Chooses an icon of the icon dialog (a built-in name or a project icon) and saves it there. */
    public void chooseIcon(String icon) {
        Screenshots.step("Icon " + icon, () -> {
            button("Change icon").click();
            Locator dialog = question();
            dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(icon).setExact(true)).click();
            Screenshots.screenshot("chosen");
            dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save")).click();
            assertThat(dialog).isHidden();
        });
    }

    /** Save of the whole item: an edited row of a list in the tab has its own. */
    public Locator saveItem() {
        return button("Save").and(page.locator(".MuiButton-root"));
    }

    /** The edited row of the list in the open tab (an item of an enum, a property of a class). */
    public Locator editedRow() {
        return details().getByRole(AriaRole.ROW).filter(new Locator.FilterOptions()
                .setHas(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save"))));
    }

    /** Adds a row to the list in the open tab and fills its text fields; it stays edited until confirmRow. */
    public void addRow(Map<String, ?> fields) {
        Screenshots.step("Add a row " + Json.write(fields), () -> {
            button("Add").click();
            fields.forEach((name, value) -> editedRow().getByRole(AriaRole.TEXTBOX,
                    new Locator.GetByRoleOptions().setName(name).setExact(true)).fill(String.valueOf(value)));
        });
    }

    /** Chooses an option in the edited row, e.g. "Type": "Numeric". */
    public void chooseInRow(String combobox, String option) {
        Screenshots.step(combobox + ": " + option, () -> {
            editedRow().getByRole(AriaRole.COMBOBOX, new Locator.GetByRoleOptions().setName(combobox)).click();
            page.getByRole(AriaRole.OPTION, new Page.GetByRoleOptions().setName(option).setExact(true)).click();
        });
    }

    /** Save of the edited row. */
    public void confirmRow() {
        Screenshots.step("Save the row", () -> {
            editedRow().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save")).click();
            assertThat(editedRow()).isHidden();
        });
    }

    /** A cell of the list in the open tab: the row (from 0) and the title of the column. */
    public Locator cell(int row, String column) {
        String index = details().getByRole(AriaRole.COLUMNHEADER, new Locator.GetByRoleOptions().setName(column).setExact(true))
                .getAttribute("aria-colindex");
        return rows().nth(row).locator("[aria-colindex=\"" + index + "\"]");
    }

    /** Edits a cell of the list in the open tab (a click edits it), types the text and leaves it with Tab. */
    public void editCell(int row, String column, String text) {
        Screenshots.step(column + " of row " + (row + 1) + ": " + text, () -> {
            cell(row, column).click();
            assertThat(cell(row, column)).hasClass(EDITING);
            page.keyboard().press("Control+A");
            page.keyboard().type(text);
            page.keyboard().press("Tab");
            assertThat(cell(row, column)).not().hasClass(EDITING);
        });
    }

    /** Types into a cell of the list in the open tab and leaves it with Escape: the value isn't taken. */
    public void typeAndEscape(int row, String column, String text) {
        Screenshots.step(column + " of row " + (row + 1) + ": " + text + ", Escape", () -> {
            cell(row, column).click();
            page.keyboard().press("Control+A");
            page.keyboard().type(text);
            page.keyboard().press("Escape");
            assertThat(cell(row, column)).not().hasClass(EDITING);
        });
    }

    /** A checkbox cell of the list in the open tab changes with one click. */
    public void toggleCell(int row, String column) {
        Screenshots.step("Toggle " + column + " of row " + (row + 1), () -> cell(row, column).click());
    }

    /** Chooses an option in a cell of the list in the open tab (its list opens with the click, or with its field). */
    public void chooseInCell(int row, String column, String option) {
        Screenshots.step(column + " of row " + (row + 1) + ": " + option, () -> {
            cell(row, column).click();
            Locator choice = page.getByRole(AriaRole.OPTION, new Page.GetByRoleOptions().setName(option).setExact(true));
            if (!page.getByRole(AriaRole.LISTBOX).isVisible())
                cell(row, column).getByRole(AriaRole.COMBOBOX).click();
            choice.click();
            assertThat(page.getByRole(AriaRole.LISTBOX)).isHidden();
            if (cell(row, column).getAttribute("class").contains("MuiDataGrid-cell--editing"))
                page.keyboard().press("Tab");
            assertThat(cell(row, column)).not().hasClass(EDITING);
        });
    }

    /** Deletes the chosen item, confirming the question in the place of its name. */
    public void delete(String item) {
        Screenshots.step("Delete " + item, () -> {
            button("Delete").click();
            assertThat(details()).containsText(item + "\"?");
            Screenshots.screenshot("question");
            button("Delete").click();
            assertThat(details().getByText(item + "\"?")).isHidden();
        });
    }

    /** Deletes the chosen bucket: its name is typed in the dialog, as its data goes too. */
    public void deleteBucket(String name) {
        Screenshots.step("Delete the bucket " + name, () -> {
            button("Delete").click();
            Locator confirm = question();
            assertThat(confirm).containsText(java.util.regex.Pattern.compile("Remove bucket:\\s*" + name));
            Locator remove = confirm.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Remove"));
            assertThat(remove).isDisabled();
            confirm.getByRole(AriaRole.TEXTBOX).fill(name);
            Screenshots.screenshot("name typed");
            remove.click();
            assertThat(confirm).isHidden();
        });
    }

    /** Opens the menu of the right mouse button on an item of the list; gives its items. */
    public List<String> menuOf(String title, String item) {
        return Screenshots.step("Right click " + item, () -> {
            list(title).getByRole(AriaRole.GRIDCELL, new Locator.GetByRoleOptions().setName(listName(item)))
                    .click(new Locator.ClickOptions().setButton(MouseButton.RIGHT));
            Locator items = page.getByRole(AriaRole.MENUITEM);
            assertThat(items.first()).isVisible();
            Screenshots.screenshot("menu");
            return items.allInnerTexts().stream().map(String::trim).toList();
        });
    }

    /** Chooses an item of the open menu. */
    public void chooseInMenu(String item) {
        Screenshots.step("Choose " + item, () ->
                page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName(item).setExact(true)).click());
    }

    /** A message shown after an action, or why a tab can't be saved. */
    public Locator message() {
        return page.getByRole(AriaRole.ALERT);
    }
}
