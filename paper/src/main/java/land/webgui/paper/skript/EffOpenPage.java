package land.webgui.paper.skript;

import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import land.webgui.paper.WebGUI;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;

/** {@code open webgui [page] %string% to %players%} and {@code open webgui hud %string% to %players%}. */
public class EffOpenPage extends Effect {

    private Expression<String> url;
    private Expression<Player> players;
    private boolean hud;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        url = (Expression<String>) exprs[0];
        players = (Expression<Player>) exprs[1];
        hud = matchedPattern == 1;
        return true;
    }

    @Override
    protected void execute(Event event) {
        String u = url.getSingle(event);
        if (u == null || u.isBlank()) {
            return;
        }
        for (Player player : players.getArray(event)) {
            try {
                if (hud) {
                    WebGUI.openHud(player, u);
                } else {
                    WebGUI.openGui(player, u);
                }
            } catch (IllegalArgumentException tooLong) {
                // Skript has nowhere to report it but the console, which already says why.
                return;
            }
        }
    }

    @Override
    public String toString(Event event, boolean debug) {
        return "open webgui " + (hud ? "hud " : "page ") + url.toString(event, debug) + " to " + players.toString(event, debug);
    }
}
