package land.webgui;

import land.webgui.server.WebviewServerConfig;
import net.minecraft.world.item.ItemStack;
//? if >=1.20.5 {
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
//? } else {
/*import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;*/
//? }

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Items that open a page: any item whose custom data carries {@code "webgui:url"}.
 *
 * <p>Nothing registers them. {@code /give @p compass[custom_data={"webgui:url":"webgui://quests.html"}]}
 * makes one, and so does a datapack, a loot table or another plugin, which is the point.
 */
public final class BoundItems {
    static final String KEY = "webgui:url";
    /** Where Bukkit's PersistentDataContainer lives in an item's custom data. */
    static final String PDC = "PublicBukkitValues";

    /** URLs refused once already, so a refused item does not fill the log on every click. */
    private static final Map<String, Boolean> refused = new ConcurrentHashMap<>();

    private BoundItems() {}

    /** The URL the item opens, or null when it opens none. */
    public static String url(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        // At the root of the custom data, or under PublicBukkitValues, where a Paper plugin's
        // PersistentDataContainer puts it; such an item keeps it when it comes to a mod server.
        //? if >=1.21.5 {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        var tag = data.copyTag();
        String url = tag.getStringOr(KEY, "");
        if (url.isBlank()) url = tag.getCompoundOrEmpty(PDC).getStringOr(KEY, "");
        //? } else if >=1.20.5 {
        /*CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        var tag = data.copyTag();
        String url = tag.getString(KEY);
        if (url.isBlank()) url = tag.getCompound(PDC).getString(KEY);
        *///? } else {
        /*CompoundTag tag = stack.getTag();
        if (tag == null) return null;
        String url = tag.getString(KEY);
        if (url.isBlank()) url = tag.getCompound(PDC).getString(KEY);
        *///? }
        url = url.trim();
        return url.isEmpty() ? null : url;
    }

    /**
     * Whether an item may open this URL: the server's own pages always, anything else only from
     * an origin the server lists in {@code itemUrlOrigins}.
     *
     * <p>Every page this mod opens carries the player's signed token, and an item is something
     * a player can make in creative and hand to someone else. Without the list, a stranger's
     * compass could send its new owner's token to a site of the stranger's choosing.
     */
    public static boolean allowed(String url) {
        if (url.regionMatches(true, 0, "webgui://", 0, "webgui://".length())) return true;
        String origin = origin(url);
        if (origin != null) {
            for (String listed : WebviewServerConfig.itemUrlOrigins()) {
                if (origin.equals(WebGUITrustedOrigins.normalize(listed))) return true;
            }
        }
        if (refused.putIfAbsent(url.toLowerCase(Locale.ROOT), Boolean.TRUE) == null) {
            WebGUIMod.LOGGER.warn("webgui: an item asked to open {}, whose origin is not in itemUrlOrigins; ignored", url);
        }
        return false;
    }

    /**
     * {@code scheme://host[:port]} of a URL, read off its front only: the rest may hold anything,
     * a placeholder left unfilled included, and need not parse. Null for no origin, or for one
     * with credentials in it, which only ever serve to make an address look like another.
     */
    static String origin(String url) {
        int scheme = url.indexOf("://");
        if (scheme <= 0) return null;
        int end = scheme + 3;
        while (end < url.length() && "/?#".indexOf(url.charAt(end)) < 0) end++;
        String authority = url.substring(scheme + 3, end);
        if (authority.isEmpty() || authority.indexOf('@') >= 0) return null;
        return WebGUITrustedOrigins.normalize(url.substring(0, scheme) + "://" + authority);
    }

    /** Forgets which URLs were refused, so a reload that still refuses one says so again. */
    static void forgetRefused() {
        refused.clear();
    }
}
