package land.webgui.server;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import land.webgui.protocol.SignedToken;
import net.minecraft.server.level.ServerPlayer;

/** The mod's entry point to {@link SignedToken}, keyed and timed by the server config. */
public final class WebviewSignedToken {

    public record VerifiedToken(UUID playerId, long expiresAtEpochSeconds) {}

    private WebviewSignedToken() {}

    public static String create(ServerPlayer player) {
        return SignedToken.create(WebviewServerConfig.tokenSecretBytes(), player.getUUID(),
                Instant.now().getEpochSecond(), WebviewServerConfig.tokenTtlSeconds());
    }

    public static Optional<VerifiedToken> verify(String token) {
        return SignedToken.verify(WebviewServerConfig.tokenSecretBytes(), token, Instant.now().getEpochSecond())
                .map(v -> new VerifiedToken(v.playerId(), v.expiresAtEpochSeconds()));
    }
}
