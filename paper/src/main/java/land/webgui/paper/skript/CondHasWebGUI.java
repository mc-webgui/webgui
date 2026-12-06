package land.webgui.paper.skript;

import ch.njol.skript.conditions.base.PropertyCondition;
import land.webgui.paper.WebGUI;
import org.bukkit.entity.Player;

/** {@code %players% (has|have) webgui}, and {@code doesn't have}: whether the client can show pages. */
public class CondHasWebGUI extends PropertyCondition<Player> {

    @Override
    public boolean check(Player player) {
        return WebGUI.hasWebGUI(player);
    }

    @Override
    protected PropertyType getPropertyType() {
        return PropertyType.HAVE;
    }

    @Override
    protected String getPropertyName() {
        return "webgui";
    }
}
