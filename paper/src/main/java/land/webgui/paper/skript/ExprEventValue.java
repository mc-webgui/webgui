package land.webgui.paper.skript;

import ch.njol.skript.Skript;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import land.webgui.paper.PageEventReceivedEvent;
import org.bukkit.event.Event;

/**
 * {@code [the] webgui event value %string%}: one top-level field of what the page sent, as text.
 * A string or number reads as itself; an object or a list as JSON; a missing field as nothing.
 * Enough for most pages without a JSON addon.
 */
public class ExprEventValue extends SimpleExpression<String> {

    private Expression<String> key;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        if (!getParser().isCurrentEvent(PageEventReceivedEvent.class)) {
            Skript.error("'webgui event value' can only be used in a webgui event");
            return false;
        }
        key = (Expression<String>) exprs[0];
        return true;
    }

    /** The field as text, or null when the JSON has no such top-level field. */
    static String value(String json, String key) {
        if (json == null || key == null) {
            return null;
        }
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) {
                return null;
            }
            JsonElement v = parsed.getAsJsonObject().get(key);
            if (v == null || v.isJsonNull()) {
                return null;
            }
            return v.isJsonPrimitive() ? v.getAsString() : v.toString();
        } catch (RuntimeException malformed) {
            return null;
        }
    }

    @Override
    protected String[] get(Event event) {
        if (!(event instanceof PageEventReceivedEvent page)) {
            return new String[0];
        }
        String v = value(page.getJson(), key.getSingle(event));
        return v == null ? new String[0] : new String[] {v};
    }

    @Override
    public boolean isSingle() {
        return true;
    }

    @Override
    public Class<? extends String> getReturnType() {
        return String.class;
    }

    @Override
    public String toString(Event event, boolean debug) {
        return "the webgui event value " + key.toString(event, debug);
    }
}
