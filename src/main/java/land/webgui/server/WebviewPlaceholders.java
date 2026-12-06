package land.webgui.server;

import net.minecraft.world.entity.Entity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;

public final class WebviewPlaceholders {
    private WebviewPlaceholders() {}

    public static String resolve(String template, ServerPlayer player, Entity entity) {
        String entityId = entity.getUUID().toString();
        String entityType = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
        return player(template
                .replace("{entity_id}",   entityId)
                .replace("{entity_uuid}", entityId)
                .replace("{entity_type}", entityType), player);
    }

    /** For a page bound to a block: the block's place and what stands there, and the player. */
    public static String resolveBlock(String template, ServerPlayer player, BlockLocation at, String blockId) {
        return player(template
                .replace("{block_pos}",       at.coordinates())
                .replace("{block_id}",        blockId)
                .replace("{block_dimension}", at.dimension()), player);
    }

    /** For a page an item opens: which item, the id an item rule matched it by (or empty), and the player. */
    public static String resolveItem(String template, ServerPlayer player, String itemId, String itemTag) {
        return player(template.replace("{item_id}", itemId).replace("{item_tag}", itemTag), player);
    }

    /** For the page opened on join: whether this is the player's first visit, and the player. */
    public static String resolveJoin(String template, ServerPlayer player, boolean firstJoin) {
        return player(template.replace("{first_join}", Boolean.toString(firstJoin)), player);
    }

    private static String player(String template, ServerPlayer player) {
        return template
                .replace("{player_name}", player.getName().getString())
                .replace("{player_uuid}", player.getUUID().toString())
                .replace("{player_language}", language(player));
    }

    /**
     * The language the player's game is set to, e.g. {@code en_us}.
     *
     * <p>Empty on 1.20.1: the server there reads the setting from the client's packet and keeps
     * only what it acts on, which is not the language.
     */
    static String language(ServerPlayer player) {
        //? if >=1.20.2 {
        String language = player.clientInformation().language();
        return language == null ? "" : language;
        //? } else {
        /*return "";
        *///? }
    }
}
