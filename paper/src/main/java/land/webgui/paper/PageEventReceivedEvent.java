package land.webgui.paper;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * A page sent something to the server: {@code webgui.postToGame({ channel, ... })} in the page,
 * the counterpart of the mod's {@code WebviewApi.onPageEvent}.
 *
 * <p>Fired on the main thread, after the per-player rate limit ({@code pageEventsPerSecond}).
 * The data is the page's JSON as it arrived; parse it yourself and treat it as untrusted input,
 * since any page the player opens can send anything.
 */
public final class PageEventReceivedEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final String channel;
    private final String json;

    PageEventReceivedEvent(Player player, String channel, String json) {
        this.player = player;
        this.channel = channel;
        this.json = json;
    }

    /** Whose page sent it. */
    public Player getPlayer() {
        return player;
    }

    /** The page's channel name, e.g. {@code shop:buy}. */
    public String getChannel() {
        return channel;
    }

    /** The data, as JSON text. */
    public String getJson() {
        return json;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
