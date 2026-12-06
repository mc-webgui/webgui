package land.webgui.server;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;

public final class WebviewEntityContext {
    private static final Gson GSON = new Gson();

    private WebviewEntityContext() {}

    public static String buildJson(Entity entity) {
        JsonObject o = new JsonObject();
        o.addProperty("uuid", entity.getUUID().toString());
        o.addProperty("type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
        o.addProperty("name", entity.hasCustomName()
                ? entity.getCustomName().getString()
                : entity.getType().getDescription().getString());
        JsonObject pos = new JsonObject();
        pos.addProperty("x", entity.getX());
        pos.addProperty("y", entity.getY());
        pos.addProperty("z", entity.getZ());
        o.add("pos", pos);
        return GSON.toJson(o);
    }

    /**
     * The block a bound page was opened from. Marked with its kind: it travels the same way the
     * entity does, and the client tells the two apart by it.
     */
    public static String blockJson(BlockLocation at, String blockId) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", "block");
        o.addProperty("id", blockId);
        JsonObject pos = new JsonObject();
        pos.addProperty("x", at.x());
        pos.addProperty("y", at.y());
        pos.addProperty("z", at.z());
        o.add("pos", pos);
        o.addProperty("dimension", at.dimension());
        return GSON.toJson(o);
    }

    /** The item a page was opened with, marked with its kind like a block. */
    public static String itemJson(ItemStack stack) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", "item");
        o.addProperty("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        o.addProperty("name", stack.getHoverName().getString());
        o.addProperty("count", stack.getCount());
        return GSON.toJson(o);
    }
}
