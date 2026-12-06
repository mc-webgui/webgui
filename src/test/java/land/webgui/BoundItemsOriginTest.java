package land.webgui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The origin an item's URL is checked by: read off the front, whatever follows. */
class BoundItemsOriginTest {

    @Test
    void readsTheFrontWhateverTheRest() {
        assertEquals("https://shop.example", BoundItems.origin("https://shop.example/u/{player_name}?x=%unfilled%"));
        assertEquals("https://shop.example", BoundItems.origin("HTTPS://Shop.Example:443/"));
        assertEquals("http://localhost:8080", BoundItems.origin("http://localhost:8080?q=1"));
        assertEquals("https://shop.example", BoundItems.origin("https://shop.example#top"));
    }

    @Test
    void refusesWhatHasNoPlainOrigin() {
        assertNull(BoundItems.origin("shop.example/page"));
        assertNull(BoundItems.origin("https:///page"));
        assertNull(BoundItems.origin("https://shop.example@evil.example/"));
        assertNull(BoundItems.origin("https://{player_name}.evil.example/"));
    }
}
