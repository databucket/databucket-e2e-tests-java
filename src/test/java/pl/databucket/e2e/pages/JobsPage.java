package pl.databucket.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import pl.databucket.e2e.support.Screenshots;

/** Settings &gt; Jobs: what it has besides {@link MasterDetailPage} - the dialog Run keyword. */
public final class JobsPage {

    private final Page page;

    public JobsPage(Page page) {
        this.page = page;
    }

    /** The message shown after an action (e.g. "\"clean orders\" has run"). */
    public Locator message() {
        return page.getByRole(AriaRole.ALERT);
    }

    /** The dialog "Run the jobs of a keyword". */
    public Locator keywordDialog() {
        return page.getByRole(AriaRole.DIALOG).filter(new Locator.FilterOptions().setHasText("Run the jobs of a keyword"));
    }

    /** Opens Run keyword and chooses the keyword. */
    public void openRunKeyword(String keyword) {
        Screenshots.step("Run keyword: " + keyword, () -> {
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Run keyword")).click();
            Locator box = keywordDialog().getByRole(AriaRole.COMBOBOX, new Locator.GetByRoleOptions().setName("Keyword"));
            box.fill(keyword);
            box.press("Tab");
        });
    }

    /** A button of the keyword dialog (Preview, Run, Close). */
    public void keywordButton(String name) {
        Screenshots.step(name, () -> keywordDialog().getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName(name).setExact(true)).click());
    }
}
