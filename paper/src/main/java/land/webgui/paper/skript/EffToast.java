package land.webgui.paper.skript;

import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import land.webgui.paper.WebGUI;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;

/** {@code show webgui toast %string% [with description %-string%] [with icon %-string%] to %players%}. */
public class EffToast extends Effect {

    private Expression<String> title;
    private Expression<String> description;
    private Expression<String> icon;
    private Expression<Player> players;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        title = (Expression<String>) exprs[0];
        description = (Expression<String>) exprs[1];
        icon = (Expression<String>) exprs[2];
        players = (Expression<Player>) exprs[3];
        return true;
    }

    @Override
    protected void execute(Event event) {
        String t = title.getSingle(event);
        if (t == null) {
            return;
        }
        String d = description == null ? null : description.getSingle(event);
        String i = icon == null ? null : icon.getSingle(event);
        for (Player player : players.getArray(event)) {
            WebGUI.showToast(player, t, d, i);
        }
    }

    @Override
    public String toString(Event event, boolean debug) {
        return "show webgui toast " + title.toString(event, debug) + " to " + players.toString(event, debug);
    }
}
