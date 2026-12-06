package land.webgui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The key names a page may register, and the game's names they stand for. */
class PageHotkeysTest {

    @Test
    void lettersAndDigitsInEitherSpelling() {
        assertEquals("key.keyboard.j", PageHotkeys.keyName("J"));
        assertEquals("key.keyboard.j", PageHotkeys.keyName("j"));
        assertEquals("key.keyboard.j", PageHotkeys.keyName("KeyJ"));
        assertEquals("key.keyboard.7", PageHotkeys.keyName("7"));
        assertEquals("key.keyboard.7", PageHotkeys.keyName("Digit7"));
        assertEquals("key.keyboard.keypad.7", PageHotkeys.keyName("Numpad7"));
    }

    @Test
    void functionAndEditingKeys() {
        assertEquals("key.keyboard.f1", PageHotkeys.keyName("F1"));
        assertEquals("key.keyboard.f25", PageHotkeys.keyName("f25"));
        assertEquals("key.keyboard.tab", PageHotkeys.keyName("Tab"));
        assertEquals("key.keyboard.space", PageHotkeys.keyName(" Space "));
        assertEquals("key.keyboard.page.up", PageHotkeys.keyName("PageUp"));
        assertEquals("key.keyboard.left", PageHotkeys.keyName("ArrowLeft"));
    }

    @Test
    void refusesWhatItDoesNotKnow() {
        assertNull(PageHotkeys.keyName(null));
        assertNull(PageHotkeys.keyName(""));
        assertNull(PageHotkeys.keyName("F26"));
        assertNull(PageHotkeys.keyName("F0"));
        assertNull(PageHotkeys.keyName("Escape"));
        assertNull(PageHotkeys.keyName("Shift"));
        assertNull(PageHotkeys.keyName("Ж"));
        assertNull(PageHotkeys.keyName("key.keyboard.j"));
    }
}
