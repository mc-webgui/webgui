package land.webgui.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

/**
 * The token format is public: backends verify it with their own code. These pin it against an
 * HMAC computed here independently, so a change to the format cannot pass unnoticed.
 */
class SignedTokenTest {

    private static final byte[] SECRET = new byte[32];
    private static final UUID PLAYER = UUID.fromString("5a8b675a-352f-385b-94f4-369e3f70aa83");

    static {
        for (int i = 0; i < SECRET.length; i++) {
            SECRET[i] = (byte) (i + 1);
        }
    }

    private static String expected(String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET, "HmacSHA256"));
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        return enc.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "."
                + enc.encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void formatIsTheDocumentedOne() throws Exception {
        assertEquals(expected("1|" + PLAYER + "|1900"), SignedToken.create(SECRET, PLAYER, 1000, 900));
    }

    @Test
    void verifiesItsOwnTokenUntilItExpires() {
        String token = SignedToken.create(SECRET, PLAYER, 1000, 900);
        assertEquals(PLAYER, SignedToken.verify(SECRET, token, 1900).orElseThrow().playerId());
        assertEquals(1900, SignedToken.verify(SECRET, token, 1000).orElseThrow().expiresAtEpochSeconds());
        assertTrue(SignedToken.verify(SECRET, token, 1901).isEmpty());
    }

    @Test
    void refusesTamperingAndOtherSecrets() {
        String token = SignedToken.create(SECRET, PLAYER, 1000, 900);
        byte[] other = SECRET.clone();
        other[0] ^= 1;
        assertTrue(SignedToken.verify(other, token, 1000).isEmpty());
        String forgedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(("1|" + UUID.randomUUID() + "|1900").getBytes(StandardCharsets.UTF_8));
        assertTrue(SignedToken.verify(SECRET, forgedPayload + token.substring(token.indexOf('.')), 1000).isEmpty());
        for (String bad : new String[] {"", " ", ".", "abc", "abc.", ".abc", "!!!.???", token + "x"}) {
            assertTrue(SignedToken.verify(SECRET, bad, 1000).isEmpty(), bad);
        }
    }

    @Test
    void noSecretMeansNoToken() {
        assertEquals("", SignedToken.create(new byte[0], PLAYER, 1000, 900));
        assertTrue(SignedToken.verify(new byte[0], SignedToken.create(SECRET, PLAYER, 1000, 900), 1000).isEmpty());
    }

    @Test
    void urlBuilderPutsTheTokenBeforeTheFragment() {
        assertEquals("https://a/?t=x", UrlBuilder.appendQueryParam("https://a/", "t", "x"));
        assertEquals("https://a/?q=1&t=x#top", UrlBuilder.appendQueryParam("https://a/?q=1#top", "t", "x"));
        assertEquals("?t=a%2Bb", UrlBuilder.appendQueryParam(null, "t", "a+b"));
    }
}
