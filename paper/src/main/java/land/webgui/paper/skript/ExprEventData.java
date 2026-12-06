package land.webgui.paper.skript;

import ch.njol.skript.Skript;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;
import land.webgui.paper.PageEventReceivedEvent;
import org.bukkit.event.Event;

/** {@code [the] webgui event (data|json)}: everything the page sent, as JSON text. */
public class ExprEventData extends SimpleExpression<String> {

    @Override
    public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        if (!getParser().isCurrentEvent(PageEventReceivedEvent.class)) {
            Skript.error("'webgui event data' can only be used in a webgui event");
            return false;
        }
        return true;
    }

    @Override
    protected String[] get(Event event) {
        return event instanceof PageEventReceivedEvent page ? new String[] {page.getJson()} : new String[0];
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
        return "the webgui event data";
    }
}
