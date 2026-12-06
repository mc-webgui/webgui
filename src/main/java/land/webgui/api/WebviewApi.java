package land.webgui.api;

import land.webgui.BlockBindingStore;
import land.webgui.EntityBindingStore;
import land.webgui.WebviewNetworking;
import land.webgui.compat.Levels;
import land.webgui.server.BlockLocation;
import land.webgui.server.EntityBinding;
import land.webgui.server.WebviewServerEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Call from the server thread. */
public final class WebviewApi {
    private WebviewApi() {}

    public static void openGui(ServerPlayer player, String url) {
        WebviewNetworking.openGui(player, url);
    }
    public static void openHud(ServerPlayer player, String url) {
        WebviewNetworking.openHud(player, url);
    }

    /**
     * Opens {@code url} in a HUD layer, over the whole screen at z 0 (2.11.0+). A named layer is
     * a HUD page beside the main one, with a browser of its own; {@code "main"} is the main one.
     *
     * @param layer 1 to 32 of {@code a-z 0-9 _ . -}
     * @return false when the client cannot show it: no WebGUI, or one older than 2.11.0 for a
     *         named layer
     * @throws IllegalArgumentException when {@code layer} is not a layer name
     */
    public static boolean openHud(ServerPlayer player, String url, String layer) {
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
     * @throws IllegalArgumentException when {@code layer} or {@code region} cannot be read
     */
    public static boolean openHud(ServerPlayer player, String url, String layer, String region, int z) {
        String name = land.webgui.protocol.HudPlacement.layer(layer);
        if (name == null) throw new IllegalArgumentException("not a layer name: " + layer);
        land.webgui.protocol.HudPlacement placement = land.webgui.protocol.HudPlacement.parse(region, false);
        if (placement == null) throw new IllegalArgumentException("not a region: " + region);
        return WebviewNetworking.openHudLayer(player, name, url, placement.withZ(z));
    }

    /**
     * Closes a HUD layer (2.11.0+); {@code "main"} closes the main one. A client older than
     * 2.11.0 can only have its main layer emptied.
     *
     * @return false when the client cannot have that layer
     */
    public static boolean closeHud(ServerPlayer player, String layer) {
        String name = land.webgui.protocol.HudPlacement.layer(layer);
        return name != null && WebviewNetworking.closeHudLayer(player, name);
    }

    /** Whether the player's client can show named HUD layers: WebGUI 2.11.0 or newer. */
    public static boolean supportsHudLayers(ServerPlayer player) {
        return WebviewNetworking.supportsHudLayers(player);
    }
    public static void sendMainMenuUrl(ServerPlayer player, String url) {
        WebviewNetworking.sendMainMenuUrl(player, url);
    }

    /**
     * Shows a toast in the corner of the player's screen, like an advancement, whether or not
     * a page is open.
     *
     * <p>Sent as the reserved page event {@code webgui:toast}, so it needs no channel of its
     * own and a server can send it to any client: one older than 2.1.0 passes it to an open
     * page as an ordinary event instead of showing it.
     *
     * @param description the second line, or null
     * @param icon        an item id such as {@code minecraft:diamond}, or null
     */
    public static void showToast(ServerPlayer player, String title, String description, String icon) {
        com.google.gson.JsonObject spec = new com.google.gson.JsonObject();
        spec.addProperty("title", title);
        if (description != null && !description.isBlank()) {
            spec.addProperty("description", description);
        }
        if (icon != null && !icon.isBlank()) {
            spec.addProperty("icon", icon);
        }
        WebviewNetworking.emitToPage(player, "webgui:toast", spec.toString());
    }
    public static void emitToPage(ServerPlayer player, String eventName, String jsonPayload) {
        WebviewNetworking.emitToPage(player, eventName, jsonPayload);
    }
    public static void onPageEvent(String channel, BiConsumer<ServerPlayer, String> handler) {
        // The only thing that still differs here: Fabric has an event bus of its own, and
        // NeoForge is handed a plain list. Everything around it is now the same on both.
        //? if fabric {
        WebviewServerEvents.PAGE_EVENT.register(
                (player, ch, payload) -> { if (ch.equals(channel)) handler.accept(player, payload); });
        //? } else {
        /*WebviewServerEvents.registerHandler(
                (player, ch, payload) -> { if (ch.equals(channel)) handler.accept(player, payload); });*/
        //? }
    }

    /**
     * Binds an entity to a WebGUI URL. When a player right-clicks the entity, the GUI opens.
     *
     * @param entityUuid        UUID of the entity to bind
     * @param urlTemplate       URL to open; supports {entity_id}, {entity_uuid}, {entity_type},
     *                          {player_name}, {player_uuid} placeholders
     * @param cancelInteraction if true, the default entity interaction (e.g. villager trade) is suppressed
     */
    public static void bindEntity(UUID entityUuid, String urlTemplate, boolean cancelInteraction) {
        EntityBindingStore.bind(entityUuid, new EntityBinding(urlTemplate, cancelInteraction));
    }

    /** Removes the WebGUI binding for the given entity UUID. */
    public static void unbindEntity(UUID entityUuid) {
        EntityBindingStore.unbind(entityUuid);
    }

    /** Returns the entity binding for the given UUID, if one exists. */
    public static Optional<EntityBinding> getEntityBinding(UUID entityUuid) {
        return EntityBindingStore.get(entityUuid);
    }

    /**
     * Binds a block to a WebGUI URL. When a player right-clicks the block, the GUI opens, and the
     * page finds the block in {@code window.webgui.block}.
     *
     * <p>The binding is the position's, not the block's: it survives the block being broken and
     * placed again, and stays behind when it is moved.
     *
     * @param level             the level the block is in
     * @param pos               where the block is
     * @param urlTemplate       URL to open; supports {block_pos}, {block_id}, {block_dimension},
     *                          {player_name}, {player_uuid}, {player_language} placeholders
     * @param cancelInteraction if true, the block's own interaction (a lectern opening, a door
     *                          swinging) is suppressed
     */
    public static void bindBlock(Level level, BlockPos pos, String urlTemplate, boolean cancelInteraction) {
        BlockBindingStore.bind(at(level, pos), new EntityBinding(urlTemplate, cancelInteraction));
    }

    /** Removes the WebGUI binding for the block at the given position. */
    public static void unbindBlock(Level level, BlockPos pos) {
        BlockBindingStore.unbind(at(level, pos));
    }

    /** Returns the binding of the block at the given position, if one exists. */
    public static Optional<EntityBinding> getBlockBinding(Level level, BlockPos pos) {
        return BlockBindingStore.get(at(level, pos));
    }

    /**
     * Binds every block of a type, or of a tag, to a WebGUI URL, in every dimension. A block bound
     * by its position wins over this, and this wins over a bound item in the player's hand. The
     * page gets the same as for a block bound by position.
     *
     * @param block             {@code minecraft:lectern}, or {@code #minecraft:signs} for a tag
     * @param urlTemplate       URL to open, with the same placeholders as {@link #bindBlock}
     * @param cancelInteraction if true, the block's own interaction is suppressed
     * @throws IllegalArgumentException when {@code block} is not a block or tag id
     */
    public static void bindBlockType(String block, String urlTemplate, boolean cancelInteraction) {
        String key = land.webgui.protocol.BlockTypeRules.normalize(block);
        if (key == null) throw new IllegalArgumentException("not a block or tag id: " + block);
        land.webgui.RuleBindings.blockTypes().put(new land.webgui.protocol.BlockTypeRules.Rule(key, null, urlTemplate, cancelInteraction));
        land.webgui.RuleBindings.saveBlockTypes();
    }

    /** Removes the binding of a block type or tag made for every dimension; true when there was one. */
    public static boolean unbindBlockType(String block) {
        String key = land.webgui.protocol.BlockTypeRules.normalize(block);
        if (key == null || !land.webgui.RuleBindings.blockTypes().remove(key, null)) return false;
        land.webgui.RuleBindings.saveBlockTypes();
        return true;
    }

    private static BlockLocation at(Level level, BlockPos pos) {
        return new BlockLocation(Levels.dimension(level), pos.getX(), pos.getY(), pos.getZ());
    }

    /** Maximum URL length accepted by the mod (16 384 characters). */
    public static int maxUrlLength() {
        return WebviewNetworking.MAX_URL_LENGTH;
    }

    /** S2C protocol version this build of the mod uses. */
    public static int protocolVersion() {
        return WebviewNetworking.PROTOCOL_VERSION;
    }

    // --- screens in the world -------------------------------------------------------------

    /**
     * Puts a page on a screen in the world, or replaces the screen with the same id; every
     * player with WebGUI sees it, now and whenever they join. Saved with the world.
     *
     * <p>Events the page sends reach {@link #onPageEvent} with a {@code "screen"} field holding
     * the screen's id, set by the client: a page cannot pretend to be on another screen.
     *
     * <p>A screen takes the crosshair and the player's clicks within reach; one made
     * {@link land.webgui.protocol.Screens.Screen#withInteractive withInteractive(false)} lets them
     * through to the world, for a banner or a sign that only shows something.
     *
     * @throws IllegalStateException when the world already has {@link land.webgui.protocol.Screens#MAX_SCREENS}
     */
    public static void putScreen(land.webgui.protocol.Screens.Screen screen) {
        land.webgui.server.WorldScreenStore.put(screen);
    }

    /** @return whether there was such a screen */
    public static boolean removeScreen(String id) {
        return land.webgui.server.WorldScreenStore.remove(id);
    }

    public static Optional<land.webgui.protocol.Screens.Screen> getScreen(String id) {
        return land.webgui.server.WorldScreenStore.get(id);
    }

    public static java.util.List<land.webgui.protocol.Screens.Screen> screens() {
        return land.webgui.server.WorldScreenStore.all();
    }

    /**
     * An event for the page on one screen, for every player who has it loaded; it arrives as
     * {@code webgui.on(eventName, ...)} does for any page.
     *
     * @return whether there is such a screen
     */
    public static boolean emitToScreen(String id, String eventName, String jsonPayload) {
        return land.webgui.server.WorldScreenStore.emit(id, eventName, jsonPayload);
    }
}
