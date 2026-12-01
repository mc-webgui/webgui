package land.webgui.paper;

import java.util.Optional;
import land.webgui.protocol.Protocol;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * WebGUI for other plugins: open pages, talk to them, and hear back through
 * {@link PageEventReceivedEvent}. The counterpart of the mod's {@code WebviewApi}, with the same
 * behaviour: every page URL gets the player's signed token, and nothing is sent to a client that
 * cannot receive it.
 *
 * <p>Depend on the WebGUI plugin ({@code depend: [WebGUI]} in your {@code plugin.yml}) and call
 * these from the main thread.
 */
public final class WebGUI {

    private WebGUI() {
    }

    private static WebGUIPaper plugin() {
        WebGUIPaper p = WebGUIPaper.instance();
        if (p == null) {
            throw new IllegalStateException("WebGUI is not enabled");
        }
        return p;
    }

    /**
     * Opens a full-screen page.
     *
     * @return false when the player's client has no WebGUI, or one too old to receive it
     * @throws IllegalArgumentException when the URL is longer than a client accepts
     */
    public static boolean openGui(Player player, String url) {
        return plugin().pages().open(player, Protocol.MODE_GUI, url);
    }

    /** Opens a page as a transparent overlay. Same results as {@link #openGui}. */
    public static boolean openHud(Player player, String url) {
        return plugin().pages().open(player, Protocol.MODE_HUD, url);
    }

    /**
     * Sends an event to the player's open page, where {@code webgui.on(eventName, ...)} receives it.
     *
     * @param json the event's data, as JSON text
     * @return false when the client cannot receive it
     */
    public static boolean emitToPage(Player player, String eventName, String json) {
        return plugin().pages().emit(player, eventName, json);
    }

    /**
     * Shows a toast in the corner of the player's screen, drawn like an advancement, with no page
     * open. It stays up after any page closes.
     *
     * @param description the second line, or null
     * @param icon        an item id such as {@code minecraft:diamond}, or null
     * @return false when the client cannot receive it
     */
    public static boolean showToast(Player player, String title, String description, String icon) {
        return plugin().pages().toast(player, title, description, icon);
    }

    /** Sets the page the player's main-menu key opens; empty clears it. */
    public static boolean sendMainMenuUrl(Player player, String url) {
        return plugin().pages().mainMenu(player, url);
    }

    /**
     * Binds a page to an entity: right-clicking it opens {@code urlTemplate} as a GUI, with the
     * entity's details as {@code webgui.entity}. {@code {entity_id}}, {@code {entity_type}},
     * {@code {player_name}}, {@code {player_uuid}} and {@code {player_language}} in the URL are
     * filled in at the click. Stored on the entity, so it lasts as long as the entity does.
     *
     * @param cancelInteraction whether to stop the vanilla interaction, a villager's trades say
     */
    public static void bindEntity(Entity entity, String urlTemplate, boolean cancelInteraction) {
        plugin().bindings().bind(entity, new EntityBindings.Binding(urlTemplate, cancelInteraction));
    }

    /** Removes an entity's binding; false when it had none. */
    public static boolean unbindEntity(Entity entity) {
        return plugin().bindings().unbind(entity);
    }

    /** The URL template an entity is bound to, if any. */
    public static Optional<String> getEntityBinding(Entity entity) {
        return plugin().bindings().get(entity).map(EntityBindings.Binding::urlTemplate);
    }

    /** Whether the player's client speaks this server's WebGUI protocol. */
    public static boolean hasWebGUI(Player player) {
        return Clients.kind(player) == Clients.Kind.CURRENT;
    }

    /** The protocol version this plugin speaks. */
    public static int protocolVersion() {
        return Protocol.VERSION;
    }

    /** The longest URL a client accepts, token included. */
    public static int maxUrlLength() {
        return Protocol.MAX_URL_LENGTH;
    }
}
