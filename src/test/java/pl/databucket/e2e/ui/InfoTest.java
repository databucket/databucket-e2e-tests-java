package pl.databucket.e2e.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pl.databucket.e2e.pages.ProjectPage;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.Screenshots;
import pl.databucket.e2e.support.TestProject;
import pl.databucket.e2e.support.UiSuite;

import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.Verify.verifyAll;

/** Info about the application, at the bottom of the side panel in the data and in Settings (Management has the same panel). */
@UiSuite
@Area(Area.SETTINGS)
@DisplayName("Info")
class InfoTest {

    @ParameterizedTest(name = "Info at \"{0}\"")
    @ValueSource(strings = {"", "/settings/views"})
    void shows_the_version(String path, TestProject project, Page page) {
        // low: the pages of Settings scroll, Info stays in sight
        page.setViewportSize(1280, 500);
        new ProjectPage(page).openAs(project, ADMIN, path);
        Locator info = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Info").setExact(true));
        Screenshots.step("Info", () -> {
            assertThat(info).isInViewport();
            Screenshots.screenshot("side panel");
            info.click();
        });
        verifyAll(v -> v
                .check("the version", () -> assertThat(page.getByRole(AriaRole.DIALOG)).containsText(Pattern.compile("Version: \\d+\\.\\d+\\.\\d+")))
                .check("the wiki", () -> assertThat(page.getByRole(AriaRole.DIALOG).getByRole(AriaRole.LINK,
                        new Locator.GetByRoleOptions().setName("Wiki"))).isVisible()));
    }
}
