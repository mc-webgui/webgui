package land.webgui.server;

import net.minecraft.world.entity.Entity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;

public final class WebviewPlaceholders {
    private WebviewPlaceholders() {}

    public static String resolve(String template, ServerPlayer player, Entity entity) {
        String entityId = entity.getUUID().toString();
        String entityType = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
        return template
                .replace("{entity_id}",   entityId)
                .replace("{entity_uuid}", entityId)
                .replace("{entity_type}", entityType)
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
