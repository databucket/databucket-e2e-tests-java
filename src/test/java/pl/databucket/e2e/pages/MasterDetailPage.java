package pl.databucket.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import pl.databucket.e2e.support.Json;
import pl.databucket.e2e.support.Screenshots;

import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * A tab of the project settings with the list of the items on the left and the chosen one in tabs on the right
 * (Settings: Teams). The item is edited as a whole: Edit or Add, changes in any tab, one Save.
 */
public final class MasterDetailPage {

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

    /** A tab by its name; the number after it is a part of its text ("Users (2)"). */
    public Locator tab(String name) {
        return details().getByRole(AriaRole.TAB, new Locator.GetByRoleOptions().setName(name));
    }

    public Locator question() {
        return page.getByRole(AriaRole.DIALOG);
    }

    public void choose(String title, String item) {
        Screenshots.step("Choose " + item, () -> clickItem(title, item));
    }

    /** Clicks an item without waiting for it to be shown: a changed one that is being edited asks first. */
    private void clickItem(String title, String item) {
        list(title).getByRole(AriaRole.GRIDCELL, new Locator.GetByRoleOptions().setName(item).setExact(true)).click();
    }

    public void openTab(String name) {
        Screenshots.step("Tab " + name, () -> {
            tab(name).click();
            assertThat(tab(name)).hasAttribute("aria-selected", "true");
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
            button("Save").click();
            assertThat(button("Edit")).isVisible();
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
}
