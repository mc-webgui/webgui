package land.webgui.paper.skript;

import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import land.webgui.paper.WebGUI;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;

/**
 * {@code send webgui event %string% [with data %-string%] to %players%}: the page hears
 * {@code webgui:<name>}. Data that is JSON goes as is; any other text goes as a JSON string.
 */
public class EffSendEvent extends Effect {

    private Expression<String> name;
    private Expression<String> data;
    private Expression<Player> players;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        name = (Expression<String>) exprs[0];
        data = (Expression<String>) exprs[1];
        players = (Expression<Player>) exprs[2];
        return true;
    }

    /** Text that parses as JSON stays as it is; anything else becomes a JSON string. */
    static String json(String text) {
        if (text == null) {
            return "{}";
        }
        try {
            JsonParser.parseString(text);
            return text;
        } catch (JsonParseException notJson) {
            return new JsonPrimitive(text).toString();
        }
    }

    @Override
    protected void execute(Event event) {
        String n = name.getSingle(event);
        if (n == null || n.isBlank()) {
            return;
        }
        String json = json(data == null ? null : data.getSingle(event));
        for (Player player : players.getArray(event)) {
            WebGUI.emitToPage(player, n, json);
        }
    }

    @Override
    public String toString(Event event, boolean debug) {
        return "send webgui event " + name.toString(event, debug)
                + (data == null ? "" : " with data " + data.toString(event, debug))
                + " to " + players.toString(event, debug);
    }
}
