package land.webgui.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MainMenuUrlsTest {

    private static final UUID ALEX = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Test
    void renewsHalfwayThroughTheTokenLifetime() {
        MainMenuUrls urls = new MainMenuUrls();
        urls.sent(ALEX, "https://example.com/menu", 1000);
        assertTrue(urls.due(1449, 900).isEmpty());
        assertEquals(Map.of(ALEX, "https://example.com/menu"), urls.due(1450, 900));
    }

    @Test
    void sendingAgainRestartsTheClock() {
        MainMenuUrls urls = new MainMenuUrls();
        urls.sent(ALEX, "https://example.com/menu", 1000);
        urls.sent(ALEX, "https://example.com/menu", 1450);
        assertTrue(urls.due(1450, 900).isEmpty());
        assertEquals(1, urls.due(1900, 900).size());
    }

    @Test
    void keepsTheUrlAsSetSoEachRenewalSignsItAnew() {
        MainMenuUrls urls = new MainMenuUrls();
        urls.sent(ALEX, "  webgui://index.html?p={player_name}  ", 0);
        assertEquals("webgui://index.html?p={player_name}", urls.due(10_000, 900).get(ALEX));
    }

    @Test
    void neverRenewsMoreOftenThanEveryHalfMinute() {
        assertEquals(30, MainMenuUrls.interval(60));
        assertEquals(30, MainMenuUrls.interval(10));
        assertEquals(450, MainMenuUrls.interval(900));
    }

    @Test
    void anEmptyUrlOrAQuitLeavesNothingToRenew() {
        MainMenuUrls urls = new MainMenuUrls();
        urls.sent(ALEX, "https://example.com/menu", 0);
        urls.sent(STEVE, "https://example.com/menu", 0);
        urls.sent(ALEX, "", 0);
        urls.forget(STEVE);
        assertTrue(urls.due(10_000, 900).isEmpty());
    }
}
