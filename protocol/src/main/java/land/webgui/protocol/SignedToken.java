package land.webgui.protocol;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The token every page URL carries, so a page's backend knows which player is asking without a
 * login screen.
 *
 * <p>{@code base64url("1|<uuid>|<expiresAtEpochSeconds>") + "." + base64url(HMAC-SHA256)}, keyed
 * with the server's secret. The format is public — backends verify it themselves — so it must
 * not change between the mod and the plugin, or between releases.
 */
public final class SignedToken {

    private static final String HMAC_SHA256 = "HmacSHA256";

    /** A token that checked out. */
    public record Verified(UUID playerId, long expiresAtEpochSeconds) {
    }

    private SignedToken() {
    }

    /** A token for {@code playerId}, valid until {@code nowEpochSeconds + ttlSeconds}; empty without a secret. */
    public static String create(byte[] secret, UUID playerId, long nowEpochSeconds, long ttlSeconds) {
        if (secret == null || secret.length == 0) {
            return "";
        }
        String payload = "1|" + playerId + "|" + (nowEpochSeconds + ttlSeconds);
        byte[] sig = hmac(secret, payload.getBytes(StandardCharsets.UTF_8));
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        return enc.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + enc.encodeToString(sig);
    }

    /** The player a token names, if it is signed with {@code secret} and has not expired by {@code nowEpochSeconds}. */
    public static Optional<Verified> verify(byte[] secret, String token, long nowEpochSeconds) {
        if (token == null || token.isBlank() || secret == null || secret.length == 0) {
            return Optional.empty();
        }
        int dot = token.indexOf('.');
        if (dot <= 0 || dot >= token.length() - 1) {
            return Optional.empty();
        }
        byte[] payloadBytes;
        byte[] sigBytes;
        try {
            Base64.Decoder dec = Base64.getUrlDecoder();
            payloadBytes = dec.decode(token.substring(0, dot));
            sigBytes = dec.decode(token.substring(dot + 1));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        if (!MessageDigest.isEqual(hmac(secret, payloadBytes), sigBytes)) {
            return Optional.empty();
        }
        String[] parts = new String(payloadBytes, StandardCharsets.UTF_8).split("\\|", 3);
        if (parts.length != 3 || !"1".equals(parts[0])) {
            return Optional.empty();
        }
        try {
            UUID uuid = UUID.fromString(parts[1]);
            long exp = Long.parseLong(parts[2]);
            return nowEpochSeconds > exp ? Optional.empty() : Optional.of(new Verified(uuid, exp));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static byte[] hmac(byte[] secret, byte[] message) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(secret, HMAC_SHA256));
            return mac.doFinal(message);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
