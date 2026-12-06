package land.webgui.paper.skript;

import ch.njol.skript.Skript;
import ch.njol.skript.conditions.base.PropertyCondition;
import ch.njol.skript.lang.ExpressionType;
import ch.njol.skript.registrations.EventValues;
import ch.njol.skript.util.Version;
import land.webgui.paper.PageEventReceivedEvent;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * WebGUI's Skript syntax, registered when Skript 2.10 or newer is installed:
 *
 * <pre>
 * open webgui page "webgui://shop.html" to player
 * open webgui hud "webgui://hud.html" to all players
 * send webgui event "balance" with data "{""coins"": 5}" to player
 * show webgui toast "Quest complete" with description "Wolf hunt" with icon "minecraft:bone" to player
 * if player has webgui: ...
 *
 * on webgui event "shop:buy":
 *     set {_item} to webgui event value "item"
 *     send "%player% wants %{_item}%" to console
 * </pre>
 *
 * <p>Only this package names Skript's classes, and only this class is touched from the plugin, so
 * the plugin loads the same without Skript.
 */
public final class SkriptHook {

    private SkriptHook() {
    }

    /** Registers the syntax; false, with the reason logged, when this Skript cannot take it. */
    public static boolean register(JavaPlugin plugin) {
        if (Skript.getVersion().isSmallerThan(new Version(2, 10))) {
            plugin.getLogger().warning("Skript " + Skript.getVersion() + " is too old for WebGUI's syntax; it needs 2.10 or newer");
            return false;
        }
        if (!Skript.isAcceptRegistrations()) {
            plugin.getLogger().warning("Skript no longer takes new syntax (was WebGUI reloaded?); restart the server for WebGUI's");
            return false;
        }
        Skript.registerAddon(plugin);
        Skript.registerEffect(EffOpenPage.class,
                "open webgui [page] %string% (to|for) %players%",
                "open webgui hud %string% (to|for) %players%");
        Skript.registerEffect(EffSendEvent.class,
                "send webgui event %string% [with data %-string%] to %players%");
        Skript.registerEffect(EffToast.class,
                "show webgui toast %string% [with description %-string%] [with icon %-string%] to %players%");
        PropertyCondition.register(CondHasWebGUI.class, PropertyCondition.PropertyType.HAVE, "webgui", "players");
        Skript.registerEvent("WebGUI Page Event", EvtPageEvent.class, PageEventReceivedEvent.class,
                "webgui [page] event [%-string%]");
        EventValues.registerEventValue(PageEventReceivedEvent.class, Player.class, PageEventReceivedEvent::getPlayer);
        EventValues.registerEventValue(PageEventReceivedEvent.class, String.class, PageEventReceivedEvent::getChannel);
        Skript.registerExpression(ExprEventData.class, String.class, ExpressionType.SIMPLE,
                "[the] webgui event (data|json)");
        Skript.registerExpression(ExprEventValue.class, String.class, ExpressionType.COMBINED,
                "[the] webgui event value %string%");
        return true;
    }
}
