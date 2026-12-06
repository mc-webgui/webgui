package land.webgui.server;

/**
 * A block's place in the world: its dimension, as {@code minecraft:overworld}, and its
 * coordinates.
 */
public record BlockLocation(String dimension, int x, int y, int z) {

    /** {@code 12,64,-3}, as the {@code {block_pos}} placeholder gives it. */
    public String coordinates() {
        return x + "," + y + "," + z;
    }
}
