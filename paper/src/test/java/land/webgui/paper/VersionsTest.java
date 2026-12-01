package land.webgui.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VersionsTest {

    @Test
    void ordersReleases() {
        assertTrue(Versions.compare("2.3.0", "2.2.0") > 0);
        assertTrue(Versions.compare("2.10.0", "2.9.9") > 0);
        assertTrue(Versions.compare("3.0.0", "2.99.99") > 0);
        assertEquals(0, Versions.compare("2.3.0+paper", "v2.3.0"));
    }

    @Test
    void preReleaseIsBelowItsRelease() {
        assertTrue(Versions.compare("2.3.0-beta.1", "2.3.0") < 0);
        assertTrue(Versions.compare("2.3.0-beta.2", "2.3.0-beta.1") > 0);
        assertTrue(Versions.compare("2.3.0-beta.1", "2.2.0") > 0);
    }

    @Test
    void unparseableIsNeverNewer() {
        assertTrue(Versions.compare("unknown", "2.3.0") < 0);
        assertTrue(Versions.compare("2.3.0", "garbage") > 0);
    }
}
