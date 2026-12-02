package land.webgui.compat;

import net.minecraft.world.level.Level;

/**
 * Levels, on either side. Kept apart from {@link Mc}, which is the client's and would take the
 * client's classes onto a dedicated server with it.
 */
public final class Levels {

    private Levels() {
    }

    /**
     * The dimension a level is, as {@code minecraft:overworld}.
     *
     * <p>The key's {@code location} became {@code identifier} in 1.21.11.
     */
    public static String dimension(Level level) {
        //? if >1.21.10 {
        return level.dimension().identifier().toString();
        //? } else {
        /*return level.dimension().location().toString();
        *///? }
    }
}
