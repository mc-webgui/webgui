package land.webgui;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import land.webgui.compat.Levels;
import land.webgui.server.BlockLocation;
import land.webgui.server.EntityBinding;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import land.webgui.server.WebviewServerConfig;
//? if fabric {
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.world.entity.Entity;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
//? } else {
/*import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;*/
//? }

import java.util.Collection;

public final class WebviewCommands {

    private WebviewCommands() {}

    private static int bindEntities(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, boolean cancel)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Collection<? extends Entity> entities = EntityArgument.getEntities(ctx, "selector");
        String url = StringArgumentType.getString(ctx, "url");
        EntityBinding binding = new EntityBinding(url, cancel);
        for (Entity e : entities) {
            EntityBindingStore.bind(e.getUUID(), binding);
        }
        final int count = entities.size();
        ctx.getSource().sendSuccess(
                () -> Component.literal("WebGUI: bound " + count + " entity/entities -> " + url),
                true);
        return count;
    }

    /**
     * {@code /webgui bind block <pos> <url> [cancel_interaction]}: a right click on the block at
     * {@code pos}, in the dimension the command runs in, opens the page.
     */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> bindBlock() {
        return Commands.literal("block")
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("url", land.webgui.compat.Args.string())
                                .executes(ctx -> bindBlock(ctx, false))
                                .then(Commands.argument("cancel_interaction", land.webgui.compat.Args.bool())
                                        .executes(ctx -> bindBlock(ctx, BoolArgumentType.getBool(ctx, "cancel_interaction"))))));
    }

    private static int bindBlock(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, boolean cancel)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        BlockLocation at = blockAt(ctx);
        String url = StringArgumentType.getString(ctx, "url");
        BlockBindingStore.bind(at, new EntityBinding(url, cancel));
        ctx.getSource().sendSuccess(
                () -> Component.literal("WebGUI: bound block " + at.coordinates() + " in " + at.dimension() + " -> " + url),
                true);
        return 1;
    }

    /** {@code /webgui unbind block <pos>}. */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> unbindBlock() {
        return Commands.literal("block")
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(ctx -> {
                            BlockLocation at = blockAt(ctx);
                            boolean removed = BlockBindingStore.unbind(at);
                            ctx.getSource().sendSuccess(() -> Component.literal(removed
                                    ? "WebGUI: unbound block " + at.coordinates() + " in " + at.dimension()
                                    : "WebGUI: no page is bound to block " + at.coordinates() + " in " + at.dimension()), true);
                            return removed ? 1 : 0;
                        }));
    }

    private static BlockLocation blockAt(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        BlockPos pos = BlockPosArgument.getBlockPos(ctx, "pos");
        return new BlockLocation(Levels.dimension(ctx.getSource().getLevel()), pos.getX(), pos.getY(), pos.getZ());
    }

    /**
     * {@code /webgui toast <targets> <title> [description]}: a toast on each player's screen.
     * The title is one word or a quoted string; the description is the rest of the line.
     */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> toastCommand() {
        return Commands.literal("toast")
                .then(Commands.argument("targets", EntityArgument.players())
                        .then(Commands.argument("title", land.webgui.compat.Args.string())
                                .executes(ctx -> sendToast(ctx, null))
                                .then(Commands.argument("description", land.webgui.compat.Args.greedyString())
                                        .executes(ctx -> sendToast(ctx, StringArgumentType.getString(ctx, "description"))))));
    }

    private static int sendToast(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, String description)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "targets");
        String title = StringArgumentType.getString(ctx, "title");
        for (ServerPlayer p : players) {
            land.webgui.api.WebviewApi.showToast(p, title, description, null);
        }
        ctx.getSource().sendSuccess(() -> Component.literal("WebGUI: toast → " + players.size() + " player(s)"), true);
        return players.size();
    }

    /**
     * {@code /webgui hud <targets> <url> [layer] [x y width height [z]]} and
     * {@code /webgui hud <targets> close [layer]}. The URL stays a greedy argument, as it always
     * was, and what follows it is read by {@link land.webgui.protocol.HudCommand}.
     */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> hudCommand() {
        return Commands.literal("hud")
                .then(Commands.argument("targets", EntityArgument.players())
                        .then(Commands.literal("close")
                                .executes(ctx -> closeHud(ctx, ""))
                                .then(Commands.argument("layer", land.webgui.compat.Args.greedyString())
                                        .executes(ctx -> closeHud(ctx, StringArgumentType.getString(ctx, "layer")))))
                        .then(Commands.argument("url", land.webgui.compat.Args.greedyString())
                                .executes(WebviewCommands::openHud)));
    }

    private static int openHud(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "targets");
        land.webgui.protocol.HudCommand hud;
        try {
            hud = land.webgui.protocol.HudCommand.parse(StringArgumentType.getString(ctx, "url"));
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.literal(e.getMessage()));
            return 0;
        }
        int sent = 0;
        for (ServerPlayer p : players) {
            if (WebviewNetworking.openHudLayer(p, hud.layer(), hud.url(), hud.placement())) {
                sent++;
            }
        }
        reportHud(ctx, "Web HUD", hud.layer(), sent, players.size());
        return sent;
    }

    private static int closeHud(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, String text)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "targets");
        String layer = land.webgui.protocol.HudCommand.closeLayer(text);
        if (layer == null) {
            ctx.getSource().sendFailure(Component.literal("Not a layer name: " + text));
            return 0;
        }
        int sent = 0;
        for (ServerPlayer p : players) {
            if (WebviewNetworking.closeHudLayer(p, layer)) {
                sent++;
            }
        }
        reportHud(ctx, "Web HUD closed", layer, sent, players.size());
        return sent;
    }

    /** One line for a hud command: how many got it, and how many have a WebGUI without layers. */
    private static void reportHud(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx,
                                  String what, String layer, int sent, int targeted) {
        String where = land.webgui.protocol.Protocol.MAIN_HUD_LAYER.equals(layer) ? "" : " (layer " + layer + ")";
        String skipped = sent < targeted
                ? ", " + (targeted - sent) + " skipped: no WebGUI, or one without HUD layers (before 2.11.0)"
                : "";
        ctx.getSource().sendSuccess(
                () -> Component.literal(what + where + " -> " + sent + " player(s)" + skipped), true);
    }

    /**
     * Who may run {@code /webgui}: game masters, permission level 2. From 26.4 the game takes
     * only its own permission checks here and refuses a lambda when the commands are built.
     */
    private static java.util.function.Predicate<CommandSourceStack> opOnly() {
        //? if >26.3 {
        /*return Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS);
        *///? } else {
        return WebviewCommands::hasOp2;
        //? }
    }

    private static boolean hasOp2(CommandSourceStack s) {
        //? if >26.3 {
        /*return net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS.check(s.permissions());
        *///? } else if >=1.21.5 {
        return net.minecraft.commands.Commands.LEVEL_GAMEMASTERS.check(s.permissions());
        //? } else {
        /*return s.hasPermission(2);
        *///? }
    }

    //? if fabric {
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(
                        Commands.literal("webgui")
                                .requires(opOnly())
                                .then(Commands.literal("gui")
                                        .then(Commands.argument("targets", EntityArgument.players())
                                                .then(Commands.argument("url", land.webgui.compat.Args.greedyString())
                                                        .executes(ctx -> {
                                                            Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "targets");
                                                            String url = StringArgumentType.getString(ctx, "url");
                                                            for (ServerPlayer p : players) {
                                                                WebviewNetworking.openGui(p, url);
                                                            }
                                                            ctx.getSource().sendSuccess(
                                                                    () -> Component.literal("Web GUI → " + players.size() + " player(s)"),
                                                                    true);
                                                            return players.size();
                                                        }))))
                                .then(Commands.literal("bind")
                                        .then(bindBlock())
                                        .then(RuleBindingCommands.bindBlockType(registryAccess))
                                        .then(RuleBindingCommands.bindItem())
                                        .then(Commands.literal("entity")
                                                .then(Commands.argument("selector", EntityArgument.entities())
                                                        .then(Commands.argument("url", land.webgui.compat.Args.string())
                                                                .executes(ctx -> bindEntities(ctx, false))
                                                                .then(Commands.argument("cancel_interaction", land.webgui.compat.Args.bool())
                                                                        .executes(ctx -> bindEntities(ctx,
                                                                                BoolArgumentType.getBool(ctx, "cancel_interaction"))))))))
                                .then(Commands.literal("unbind")
                                        .then(unbindBlock())
                                        .then(RuleBindingCommands.unbindBlockType(registryAccess))
                                        .then(RuleBindingCommands.unbindItem())
                                        .then(Commands.literal("entity")
                                                .then(Commands.argument("selector", EntityArgument.entities())
                                                        .executes(ctx -> {
                                                            Collection<? extends Entity> entities = EntityArgument.getEntities(ctx, "selector");
                                                            int count = 0;
                                                            for (Entity e : entities) {
                                                                if (EntityBindingStore.unbind(e.getUUID())) count++;
                                                            }
                                                            final int removed = count;
                                                            ctx.getSource().sendSuccess(
                                                                    () -> Component.literal("WebGUI: unbound " + removed + " entity/entities"),
                                                                    true);
                                                            return removed;
                                                        }))))
                                .then(toastCommand())
                                .then(land.webgui.server.WorldScreenCommands.build())
                                .then(Commands.literal("reload")
                                        .executes(ctx -> {
                                            String msg = WebviewServerConfig.reload();
                                            EntityBindingStore.load();
                                            BlockBindingStore.load();
                                            RuleBindings.load();
                                            BoundItems.forgetRefused();
                                            // Every setting the client holds a copy of has to be
                                            // pushed again, or online players keep the old one.
                                            for (ServerPlayer p : ctx.getSource().getServer().getPlayerList().getPlayers()) {
                                                WebviewNetworking.sendConfigSnapshot(p);
                                            }
                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), true);
                                            return 1;
                                        }))
                                .then(hudCommand())));
    }
    //? } else {
    /*public static void register() {
        NeoForge.EVENT_BUS.addListener(WebviewCommands::onRegisterCommands);
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("webgui")
                        .requires(opOnly())
                        .then(Commands.literal("gui")
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .then(Commands.argument("url", land.webgui.compat.Args.greedyString())
                                                .executes(ctx -> {
                                                    Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "targets");
                                                    String url = StringArgumentType.getString(ctx, "url");
                                                    for (ServerPlayer p : players) {
                                                        WebviewNetworking.openGui(p, url);
                                                    }
                                                    ctx.getSource().sendSuccess(
                                                            () -> Component.literal("Web GUI -> " + players.size() + " player(s)"),
                                                            true);
                                                    return players.size();
                                                }))))
                        .then(Commands.literal("bind")
                                .then(bindBlock())
                                .then(RuleBindingCommands.bindBlockType(event.getBuildContext()))
                                .then(RuleBindingCommands.bindItem())
                                .then(Commands.literal("entity")
                                        .then(Commands.argument("selector", EntityArgument.entities())
                                                .then(Commands.argument("url", land.webgui.compat.Args.string())
                                                        .executes(ctx -> bindEntities(ctx, false))
                                                        .then(Commands.argument("cancel_interaction", land.webgui.compat.Args.bool())
                                                                .executes(ctx -> bindEntities(ctx,
                                                                        BoolArgumentType.getBool(ctx, "cancel_interaction"))))))))
                        .then(Commands.literal("unbind")
                                .then(unbindBlock())
                                .then(RuleBindingCommands.unbindBlockType(event.getBuildContext()))
                                .then(RuleBindingCommands.unbindItem())
                                .then(Commands.literal("entity")
                                        .then(Commands.argument("selector", EntityArgument.entities())
                                                .executes(ctx -> {
                                                    Collection<? extends Entity> entities = EntityArgument.getEntities(ctx, "selector");
                                                    int count = 0;
                                                    for (Entity e : entities) {
                                                        if (EntityBindingStore.unbind(e.getUUID())) count++;
                                                    }
                                                    final int removed = count;
                                                    ctx.getSource().sendSuccess(
                                                            () -> Component.literal("WebGUI: unbound " + removed + " entity/entities"),
                                                            true);
                                                    return removed;
                                                }))))
                        .then(toastCommand())
                                .then(land.webgui.server.WorldScreenCommands.build())
                        .then(Commands.literal("reload")
                                .executes(ctx -> {
                                    String msg = WebviewServerConfig.reload();
                                    EntityBindingStore.load();
                                    BlockBindingStore.load();
                                    RuleBindings.load();
                                    BoundItems.forgetRefused();
                                    // Every setting the client holds a copy of has to be pushed
                                    // again, or online players keep the old one.
                                    for (ServerPlayer p : ctx.getSource().getServer().getPlayerList().getPlayers()) {
                                        WebviewNetworking.sendConfigSnapshot(p);
                                    }
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), true);
                                    return 1;
                                }))
                        .then(hudCommand()));
    }*/
    //? }
}
