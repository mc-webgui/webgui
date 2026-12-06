package land.webgui.server;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.List;
import land.webgui.compat.Levels;
import land.webgui.protocol.Screens;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /webgui screen ...}: placing pages in the world.
 *
 * <ul>
 * <li>{@code here <id> <width> <height> <url>}: on the block face the player is looking at,
 *     facing out of it, or a few blocks in front of them, facing them;</li>
 * <li>{@code add <id> <pos> <facing> <width> <height> <url>}: at a position, facing north,
 *     south, east, west, up or down;</li>
 * <li>{@code remove <id>}, {@code list};</li>
 * <li>{@code url <id> <url>}, {@code resolution <id> <pixels per block>},
 *     {@code transparent <id> <true|false>}, {@code interactive <id> <true|false>}: change
 *     one;</li>
 * <li>{@code emit <id> <event> [json]}: an event for its page.</li>
 * </ul>
 *
 * <p>The same id again replaces the screen, which is also how one is moved.
 */
public final class WorldScreenCommands {

    /** How far {@code here} looks for a block face. */
    private static final double PLACE_REACH = 24;
    /** Off the face, so the page is in front of the block rather than inside it. */
    private static final double FACE_GAP = 0.02;

    private static final List<String> FACINGS = List.of("north", "south", "east", "west", "up", "down");

    private WorldScreenCommands() {
    }

    private static final SuggestionProvider<CommandSourceStack> IDS =
            suggesting(() -> WorldScreenStore.all().stream().map(Screens.Screen::id).toList());

    private static final SuggestionProvider<CommandSourceStack> FACING = suggesting(() -> FACINGS);

    /**
     * Suggests the words, as they are when the player is typing. From 26.4 the game takes only
     * suggestions of its own kinds, and a server-side one is how a mod offers its own words.
     */
    private static SuggestionProvider<CommandSourceStack> suggesting(java.util.function.Supplier<Iterable<String>> words) {
        //? if >26.3 {
        /*net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion suggestion = (server, ctx, builder) ->
                net.minecraft.commands.suggestions.SuggestionContext.suggest(words.get(), builder);
        return suggestion.toBrigadier();
        *///? } else {
        return (ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(words.get(), builder);
        //? }
    }

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("screen")
                .then(Commands.literal("here")
                        .then(Commands.argument("id", land.webgui.compat.Args.word())
                                .then(size(WorldScreenCommands::here))))
                .then(Commands.literal("add")
                        .then(Commands.argument("id", land.webgui.compat.Args.word())
                                .then(Commands.argument("pos", Vec3Argument.vec3(false))
                                        .then(Commands.argument("facing", land.webgui.compat.Args.word())
                                                .suggests(FACING)
                                                .then(size(WorldScreenCommands::add))))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("id", land.webgui.compat.Args.word()).suggests(IDS)
                                .executes(WorldScreenCommands::remove)))
                .then(Commands.literal("list").executes(WorldScreenCommands::list))
                .then(Commands.literal("url")
                        .then(Commands.argument("id", land.webgui.compat.Args.word()).suggests(IDS)
                                .then(Commands.argument("url", land.webgui.compat.Args.greedyString())
                                        .executes(ctx -> change(ctx, s -> s.withUrl(StringArgumentType.getString(ctx, "url")))))))
                .then(Commands.literal("resolution")
                        .then(Commands.argument("id", land.webgui.compat.Args.word()).suggests(IDS)
                                .then(Commands.argument("pixels", land.webgui.compat.Args.integer(Screens.MIN_RESOLUTION, Screens.MAX_RESOLUTION))
                                        .executes(ctx -> change(ctx, s -> new Screens.Screen(s.id(), s.world(), s.x(), s.y(), s.z(),
                                                s.yaw(), s.pitch(), s.width(), s.height(), s.url(),
                                                IntegerArgumentType.getInteger(ctx, "pixels"), s.transparent(),
                                                s.interactive()))))))
                .then(Commands.literal("transparent")
                        .then(Commands.argument("id", land.webgui.compat.Args.word()).suggests(IDS)
                                .then(Commands.argument("value", land.webgui.compat.Args.bool())
                                        .executes(ctx -> change(ctx, s -> new Screens.Screen(s.id(), s.world(), s.x(), s.y(), s.z(),
                                                s.yaw(), s.pitch(), s.width(), s.height(), s.url(), s.resolution(),
                                                BoolArgumentType.getBool(ctx, "value"), s.interactive()))))))
                .then(Commands.literal("interactive")
                        .then(Commands.argument("id", land.webgui.compat.Args.word()).suggests(IDS)
                                .then(Commands.argument("value", land.webgui.compat.Args.bool())
                                        .executes(ctx -> change(ctx, s -> s.withInteractive(BoolArgumentType.getBool(ctx, "value")))))))
                .then(Commands.literal("emit")
                        .then(Commands.argument("id", land.webgui.compat.Args.word()).suggests(IDS)
                                .then(Commands.argument("event", land.webgui.compat.Args.string())
                                        .executes(ctx -> emit(ctx, null))
                                        .then(Commands.argument("json", land.webgui.compat.Args.greedyString())
                                                .executes(ctx -> emit(ctx, StringArgumentType.getString(ctx, "json")))))));
    }

    private interface Placer {
        int run(CommandContext<CommandSourceStack> ctx, double width, double height, String url)
                throws CommandSyntaxException;
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, Double> size(Placer placer) {
        return Commands.argument("width", land.webgui.compat.Args.doubleArg(Screens.MIN_SIZE, Screens.MAX_SIZE))
                .then(Commands.argument("height", land.webgui.compat.Args.doubleArg(Screens.MIN_SIZE, Screens.MAX_SIZE))
                        .then(Commands.argument("url", land.webgui.compat.Args.greedyString())
                                .executes(ctx -> placer.run(ctx,
                                        DoubleArgumentType.getDouble(ctx, "width"),
                                        DoubleArgumentType.getDouble(ctx, "height"),
                                        StringArgumentType.getString(ctx, "url")))));
    }

    private static int here(CommandContext<CommandSourceStack> ctx, double width, double height, String url)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        HitResult hit = player.pick(PLACE_REACH, 1f, false);
        Vec3 centre;
        float yaw;
        float pitch;
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            var face = block.getDirection();
            centre = hit.getLocation().add(face.getStepX() * FACE_GAP, face.getStepY() * FACE_GAP, face.getStepZ() * FACE_GAP);
            float[] facing = Screens.facing(face.getName());
            yaw = facing[0];
            pitch = facing[1];
            // On a floor or a ceiling, turned so it reads the right way up from where the
            // player stands.
            if (pitch < 0) {
                yaw = player.getYRot() + 180f;
            } else if (pitch > 0) {
                yaw = player.getYRot();
            }
        } else {
            Vec3 look = player.getViewVector(1f);
            Vec3 flat = new Vec3(look.x, 0, look.z).normalize();
            centre = player.getEyePosition().add(flat.scale(3));
            yaw = player.getYRot() + 180f;
            pitch = 0f;
        }
        return place(ctx, centre, yaw, pitch, width, height, url);
    }

    private static int add(CommandContext<CommandSourceStack> ctx, double width, double height, String url)
            throws CommandSyntaxException {
        Vec3 pos = Vec3Argument.getVec3(ctx, "pos");
        float[] facing = Screens.facing(StringArgumentType.getString(ctx, "facing"));
        if (facing == null) {
            ctx.getSource().sendFailure(Component.literal("WebGUI: facing must be one of " + String.join(", ", FACINGS)));
            return 0;
        }
        return place(ctx, pos, facing[0], facing[1], width, height, url);
    }

    private static int place(CommandContext<CommandSourceStack> ctx, Vec3 centre, float yaw, float pitch,
                             double width, double height, String url) {
        String id = StringArgumentType.getString(ctx, "id");
        Screens.Screen previous = WorldScreenStore.get(id).orElse(null);
        Screens.Screen screen;
        try {
            screen = new Screens.Screen(id, Levels.dimension(ctx.getSource().getLevel()),
                    round(centre.x), round(centre.y), round(centre.z), yaw, pitch, width, height, url,
                    previous != null ? previous.resolution() : Screens.DEFAULT_RESOLUTION,
                    previous != null && previous.transparent(),
                    previous == null || previous.interactive());
            WorldScreenStore.put(screen);
        } catch (IllegalArgumentException | IllegalStateException e) {
            ctx.getSource().sendFailure(Component.literal("WebGUI: " + e.getMessage()));
            return 0;
        }
        final Screens.Screen placed = screen;
        ctx.getSource().sendSuccess(() -> Component.literal("WebGUI: screen " + placed.id()
                + (previous != null ? " replaced" : " placed") + " at "
                + placed.x() + " " + placed.y() + " " + placed.z()), true);
        return 1;
    }

    private static int remove(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "id");
        if (!WorldScreenStore.remove(id)) {
            ctx.getSource().sendFailure(Component.literal("WebGUI: no screen " + id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("WebGUI: screen " + id + " removed"), true);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        List<Screens.Screen> screens = WorldScreenStore.all();
        if (screens.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("WebGUI: no screens"), false);
            return 0;
        }
        StringBuilder out = new StringBuilder("WebGUI: " + screens.size() + " screen(s)");
        for (Screens.Screen s : screens) {
            out.append("\n  ").append(s.id()).append(" (").append(s.world()).append(' ')
                    .append(s.x()).append(' ').append(s.y()).append(' ').append(s.z()).append(", ")
                    .append(s.width()).append('x').append(s.height()).append(") ").append(s.url());
        }
        String text = out.toString();
        ctx.getSource().sendSuccess(() -> Component.literal(text), false);
        return screens.size();
    }

    private interface Change {
        Screens.Screen apply(Screens.Screen screen);
    }

    private static int change(CommandContext<CommandSourceStack> ctx, Change change) {
        String id = StringArgumentType.getString(ctx, "id");
        Screens.Screen screen = WorldScreenStore.get(id).orElse(null);
        if (screen == null) {
            ctx.getSource().sendFailure(Component.literal("WebGUI: no screen " + id));
            return 0;
        }
        try {
            WorldScreenStore.put(change.apply(screen));
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.literal("WebGUI: " + e.getMessage()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("WebGUI: screen " + id + " updated"), true);
        return 1;
    }

    private static int emit(CommandContext<CommandSourceStack> ctx, String json) {
        String id = StringArgumentType.getString(ctx, "id");
        String event = StringArgumentType.getString(ctx, "event");
        if (json != null && !json.isBlank()) {
            try {
                com.google.gson.JsonParser.parseString(json);
            } catch (RuntimeException e) {
                ctx.getSource().sendFailure(Component.literal("WebGUI: not valid JSON: " + json));
                return 0;
            }
        }
        if (!WorldScreenStore.emit(id, event, json)) {
            ctx.getSource().sendFailure(Component.literal("WebGUI: no screen " + id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("WebGUI: " + event + " -> screen " + id), false);
        return 1;
    }

    /** To a hundredth of a block: a screen placed by eye does not need fifteen digits. */
    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
