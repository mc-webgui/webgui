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
     * Opens {@code url} in a HUD layer, over the whole screen at z 0 (2.11.0+). A named layer is
     * a HUD page beside the main one, with a browser of its own; {@code "main"} is the main one.
     *
     * @param layer 1 to 32 of {@code a-z 0-9 _ . -}
     * @return false when the client cannot show it: no WebGUI, or one older than 2.11.0 for a
     *         named layer
     * @throws IllegalArgumentException when {@code layer} is not a layer name, or the URL is too long
     */
    public static boolean openHud(Player player, String url, String layer) {
        return openHud(player, url, layer, "", 0);
    }

    /**
     * Opens {@code url} in a HUD layer, in a region of the screen and at a z-order (2.11.0+).
     *
     * @param region {@code "x y width height"}, each in page pixels or with {@code %}, a negative
     *               x or y counted from the right or bottom edge; empty for the whole screen.
     *               {@code "-8 8 200 120"} is a 200 by 120 box near the top right corner.
     * @param z      layers with a higher z are drawn over those with a lower one
     * @return false when the client cannot show it
     * @throws IllegalArgumentException when {@code layer} or {@code region} cannot be read, or the URL is too long
     */
    public static boolean openHud(Player player, String url, String layer, String region, int z) {
        String name = land.webgui.protocol.HudPlacement.layer(layer);
        if (name == null) {
            throw new IllegalArgumentException("not a layer name: " + layer);
        }
        land.webgui.protocol.HudPlacement placement = land.webgui.protocol.HudPlacement.parse(region, false);
        if (placement == null) {
            throw new IllegalArgumentException("not a region: " + region);
        }
        return plugin().pages().openHud(player, name, url, placement.withZ(z));
    }

    /**
     * Closes a HUD layer (2.11.0+); {@code "main"} closes the main one. A client older than
     * 2.11.0 can only have its main layer emptied.
     *
     * @return false when the client cannot have that layer
     */
    public static boolean closeHud(Player player, String layer) {
        String name = land.webgui.protocol.HudPlacement.layer(layer);
        return name != null && plugin().pages().closeHud(player, name);
    }

    /** Whether the player's client can show named HUD layers: WebGUI 2.11.0 or newer. */
    public static boolean supportsHudLayers(Player player) {
        return Pages.supportsHudLayers(player);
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
        plugin().bindings().bind(entity, new Bindings.Binding(urlTemplate, cancelInteraction));
    }

    /** Removes an entity's binding; false when it had none. */
    public static boolean unbindEntity(Entity entity) {
        return plugin().bindings().unbind(entity);
    }

    /** The URL template an entity is bound to, if any. */
    public static Optional<String> getEntityBinding(Entity entity) {
        return plugin().bindings().get(entity).map(Bindings.Binding::urlTemplate);
    }

    /**
     * Binds a page to a block: right-clicking it with the main hand opens {@code urlTemplate} as a
     * GUI, with the block's details as {@code webgui.block}. {@code {block_pos}} ({@code 12,64,-3}),
     * {@code {block_id}}, {@code {block_dimension}} and the player variables of
     * {@link #bindEntity} in the URL are filled in at the click. The binding belongs to the
     * position, not to the block standing there, and is saved with the world.
     *
     * @param cancelInteraction whether to stop the vanilla interaction, a lectern's book say
     */
    public static void bindBlock(org.bukkit.block.Block block, String urlTemplate, boolean cancelInteraction) {
        plugin().bindings().bind(block, new Bindings.Binding(urlTemplate, cancelInteraction));
    }

    /** Removes a block's binding; false when it had none. */
    public static boolean unbindBlock(org.bukkit.block.Block block) {
        return plugin().bindings().unbind(block);
    }

    /** The URL template a block is bound to, if any. */
    public static Optional<String> getBlockBinding(org.bukkit.block.Block block) {
        return plugin().bindings().get(block).map(Bindings.Binding::urlTemplate);
    }

    /**
     * Binds a page to every block of a type, or of a tag, in every world: right-clicking any of
     * them opens {@code urlTemplate} as {@link #bindBlock} does. A block bound by its position
     * wins over this, and this wins over a bound item in the player's hand. Saved in
     * {@code plugins/WebGUI/block_type_bindings.json}.
     *
     * @param block {@code minecraft:lectern}, or {@code #minecraft:signs} for a tag
     * @throws IllegalArgumentException when {@code block} is not a block or tag id
     */
    public static void bindBlockType(String block, String urlTemplate, boolean cancelInteraction) {
        String key = land.webgui.protocol.BlockTypeRules.normalize(block);
        if (key == null) {
            throw new IllegalArgumentException("not a block or tag id: " + block);
        }
        RuleBindings rules = plugin().rules();
        rules.blockTypes().put(new land.webgui.protocol.BlockTypeRules.Rule(key, null, urlTemplate, cancelInteraction));
        rules.saveBlockTypes();
    }

    /** Removes the binding of a block type or tag made for every world; false when there was none. */
    public static boolean unbindBlockType(String block) {
        String key = land.webgui.protocol.BlockTypeRules.normalize(block);
        RuleBindings rules = plugin().rules();
        if (key == null || !rules.blockTypes().remove(key, null)) {
            return false;
        }
        rules.saveBlockTypes();
        return true;
    }

    /**
     * Binds a page to a Citizens NPC by its id: right-clicking the NPC opens {@code urlTemplate} as
     * a GUI, with the entity's details plus {@code npcId} and {@code npcName} as
     * {@code webgui.entity}. {@code {npc_id}}, {@code {npc_name}} and the variables of
     * {@link #bindEntity} are filled in at the click. Survives restarts and the NPC respawning;
     * saved in {@code plugins/WebGUI/npc_bindings.json}. Does nothing while Citizens is absent.
     */
    public static void bindNpc(int npcId, String urlTemplate, boolean cancelInteraction) {
        plugin().npcs().bind(npcId, new Bindings.Binding(urlTemplate, cancelInteraction));
    }

    /** Removes an NPC's binding; false when it had none. */
    public static boolean unbindNpc(int npcId) {
        return plugin().npcs().unbind(npcId);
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

    // --- screens in the world -------------------------------------------------------------

    /**
     * Puts a page on a screen in the world, or replaces the screen with the same id; every player
     * with WebGUI sees it, now and whenever they join. Saved in {@code plugins/WebGUI/screens.json}.
     *
     * <p>Events the page sends arrive as {@link PageEventReceivedEvent} with a {@code "screen"}
     * field holding the screen's id, set by the client: a page cannot pretend to be on another
     * screen.
     *
     * <p>A screen takes the crosshair and the player's clicks within reach; one made
     * {@link land.webgui.protocol.Screens.Screen#withInteractive withInteractive(false)} lets them
     * through to the world, for a banner or a sign that only shows something.
     *
     * @throws IllegalStateException when there are already {@link land.webgui.protocol.Screens#MAX_SCREENS}
     */
    public static void putScreen(land.webgui.protocol.Screens.Screen screen) {
        plugin().screens().put(screen);
    }

    /**
     * A screen facing one of the six directions, for {@link #putScreen}.
     *
     * @param facing north, south, east, west, up or down: the way its face points
     * @param url    the page; {@code webgui://} for one the server ships
     * @throws IllegalArgumentException for an id, size, facing or URL that does not make sense
     */
    public static land.webgui.protocol.Screens.Screen screen(String id, org.bukkit.Location centre, String facing,
                                                              double width, double height, String url) {
        float[] f = land.webgui.protocol.Screens.facing(facing);
        if (f == null) {
            throw new IllegalArgumentException("facing must be north, south, east, west, up or down");
        }
        return new land.webgui.protocol.Screens.Screen(id, centre.getWorld().getKey().toString(),
                centre.getX(), centre.getY(), centre.getZ(), f[0], f[1], width, height, url,
                land.webgui.protocol.Screens.DEFAULT_RESOLUTION, false);
    }

    /** @return whether there was such a screen */
    public static boolean removeScreen(String id) {
        return plugin().screens().remove(id);
    }

    public static Optional<land.webgui.protocol.Screens.Screen> getScreen(String id) {
        return plugin().screens().get(id);
    }

    public static java.util.List<land.webgui.protocol.Screens.Screen> screens() {
        return plugin().screens().all();
    }

    /**
     * An event for the page on one screen, for every player who has it loaded; it arrives as
     * {@code webgui.on(eventName, ...)} does for any page.
     *
     * @return whether there is such a screen
     */
    public static boolean emitToScreen(String id, String eventName, String json) {
        return plugin().screens().emit(id, eventName, json);
    }
}
