package pl.databucket.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.LoadState;
import pl.databucket.e2e.support.Screenshots;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** The pages of the project settings (Teams, Users, Classes...); what is on a page: {@link MasterDetailPage}. */
public final class SettingsPage {

    private final Page page;

    public SettingsPage(Page page) {
        this.page = page;
    }

    public Locator tab(String tab) {
        return page.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName(tab).setExact(true)).first();
    }

    /** Clicks the tab; with unsaved changes the page asks first. */
    public void click(String tab) {
        Screenshots.step("Settings > " + tab, () -> tab(tab).click());
    }

    /** Waits until the tab is shown and the lists it reads (e.g. Groups: groups, buckets, users, teams) are loaded. */
    public void waitUntilLoaded(String tab) {
        assertThat(tab(tab)).hasAttribute("aria-selected", "true");
        page.waitForLoadState(LoadState.NETWORKIDLE);
    }
}
