package land.webgui.paper.skript;

import ch.njol.skript.lang.Literal;
import ch.njol.skript.lang.SkriptEvent;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import land.webgui.paper.PageEventReceivedEvent;
import org.bukkit.event.Event;

/**
 * {@code on webgui [page] event [%-string%]}: a page sent something with
 * {@code webgui.postToGame({ channel, ... })}, optionally only on one channel. Not Skript's
 * {@code SimpleEvent}, which refuses an event with an argument, even an optional one.
 */
public class EvtPageEvent extends SkriptEvent {

    private Literal<String> channel;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Literal<?>[] args, int matchedPattern, ParseResult parseResult) {
        channel = args.length > 0 ? (Literal<String>) args[0] : null;
        return true;
    }

    @Override
    public boolean check(Event event) {
        if (!(event instanceof PageEventReceivedEvent page)) {
            return false;
        }
        if (channel == null) {
            return true;
        }
        String wanted = channel.getSingle();
        return wanted != null && wanted.equals(page.getChannel());
    }

    @Override
    public String toString(Event event, boolean debug) {
        return "webgui event" + (channel == null ? "" : " " + channel.toString(event, debug));
    }
}
