package land.webgui;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import land.webgui.compat.Args;
import land.webgui.protocol.BlockTypeRules;
import land.webgui.protocol.ItemRules;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.blocks.BlockPredicateArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * {@code /webgui bind blocktype}, {@code /webgui bind item} and their {@code unbind}s: pages bound
 * to every block of a type or tag, and to items by rule.
 */
final class RuleBindingCommands {

    private RuleBindingCommands() {}

    /** {@code blocktype <block|#tag> <url> [cancel_interaction]}. */
    static LiteralArgumentBuilder<CommandSourceStack> bindBlockType(CommandBuildContext registries) {
        return Commands.literal("blocktype")
                .then(Commands.argument("block", blockArgument(registries))
                        .then(Commands.argument("url", Args.string())
                                .executes(ctx -> bindBlockType(ctx, false))
                                .then(Commands.argument("cancel_interaction", Args.bool())
                                        .executes(ctx -> bindBlockType(ctx, BoolArgumentType.getBool(ctx, "cancel_interaction"))))));
    }

    /** {@code blocktype <block|#tag>}: every binding of that block or tag, whatever its dimension. */
    static LiteralArgumentBuilder<CommandSourceStack> unbindBlockType(CommandBuildContext registries) {
        return Commands.literal("blocktype")
                .then(Commands.argument("block", blockArgument(registries))
                        .executes(ctx -> {
                            String block = blockKey(ctx);
                            if (block == null) return 0;
                            int removed = 0;
                            for (BlockTypeRules.Rule r : RuleBindings.blockTypes().list()) {
                                if (r.block.equals(block) && RuleBindings.blockTypes().remove(r.block, r.dimension)) removed++;
                            }
                            if (removed > 0) RuleBindings.saveBlockTypes();
                            final boolean any = removed > 0;
                            ctx.getSource().sendSuccess(() -> Component.literal(any
                                    ? "WebGUI: unbound " + block
                                    : "WebGUI: no page is bound to " + block), true);
                            return removed;
                        }));
    }

    private static com.mojang.brigadier.arguments.ArgumentType<?> blockArgument(CommandBuildContext registries) {
        //? if >26.3 {
        /*return BlockPredicateArgument.blockPredicate();
        *///? } else {
        return BlockPredicateArgument.blockPredicate(registries);
        //? }
    }

    private static int bindBlockType(CommandContext<CommandSourceStack> ctx, boolean cancel) {
        String block = blockKey(ctx);
        if (block == null) return 0;
        String url = StringArgumentType.getString(ctx, "url");
        RuleBindings.blockTypes().put(new BlockTypeRules.Rule(block, null, url, cancel));
        RuleBindings.saveBlockTypes();
        ctx.getSource().sendSuccess(() -> Component.literal("WebGUI: bound every " + block + " -> " + url), true);
        return 1;
    }

    /**
     * The block or tag as typed, normalized. The argument is the game's own, for its suggestions
     * and its check that the block or tag exists; what is kept is the text, since a type binding
     * names a block or tag and nothing finer.
     */
    private static String blockKey(CommandContext<CommandSourceStack> ctx) {
        String raw = null;
        for (ParsedCommandNode<CommandSourceStack> node : ctx.getNodes()) {
            if ("block".equals(node.getNode().getName())) raw = node.getRange().get(ctx.getInput());
        }
        String key = raw == null || raw.contains("[") || raw.contains("{") ? null : BlockTypeRules.normalize(raw);
        if (key == null) {
            ctx.getSource().sendFailure(Component.literal(
                    "WebGUI: give a block or a tag, such as minecraft:lectern or #minecraft:signs, without states or data"));
        }
        return key;
    }

    /** {@code item hand <url> [cancel_interaction]} and {@code item list}. */
    static LiteralArgumentBuilder<CommandSourceStack> bindItem() {
        return Commands.literal("item")
                .then(Commands.literal("hand")
                        .then(Commands.argument("url", Args.string())
                                .executes(ctx -> bindItem(ctx, true))
                                .then(Commands.argument("cancel_interaction", Args.bool())
                                        .executes(ctx -> bindItem(ctx, BoolArgumentType.getBool(ctx, "cancel_interaction"))))))
                .then(Commands.literal("list")
                        .executes(ctx -> {
                            List<ItemRules.Rule> rules = RuleBindings.items().list();
                            if (rules.isEmpty()) {
                                ctx.getSource().sendSuccess(() -> Component.literal("WebGUI: no item bindings"), false);
                                return 0;
                            }
                            StringBuilder out = new StringBuilder("WebGUI: item bindings, first match wins:");
                            for (int i = 0; i < rules.size(); i++) {
                                ItemRules.Rule r = rules.get(i);
                                out.append("\n").append(i + 1).append(". ").append(r.describe()).append(" -> ").append(r.urlTemplate);
                            }
                            String text = out.toString();
                            ctx.getSource().sendSuccess(() -> Component.literal(text), false);
                            return rules.size();
                        }));
    }

    /** {@code item hand} or {@code item <number>}, as {@code bind item list} numbers them. */
    static LiteralArgumentBuilder<CommandSourceStack> unbindItem() {
        return Commands.literal("item")
                .then(Commands.literal("hand")
                        .executes(ctx -> {
                            ItemRules.Rule removed = RuleBindings.items().removeMatching(new ModItemView(held(ctx)));
                            return unbound(ctx, removed);
                        }))
                .then(Commands.argument("number", Args.integer(1, Integer.MAX_VALUE))
                        .executes(ctx -> unbound(ctx, RuleBindings.items().remove(IntegerArgumentType.getInteger(ctx, "number")))));
    }

    private static int unbound(CommandContext<CommandSourceStack> ctx, ItemRules.Rule removed) {
        if (removed == null) {
            ctx.getSource().sendFailure(Component.literal("WebGUI: no item binding matches"));
            return 0;
        }
        RuleBindings.saveItems();
        ctx.getSource().sendSuccess(() -> Component.literal("WebGUI: unbound items by " + removed.describe()), true);
        return 1;
    }

    private static int bindItem(CommandContext<CommandSourceStack> ctx, boolean cancel) throws CommandSyntaxException {
        ItemStack stack = held(ctx);
        if (stack.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("WebGUI: hold the item in your main hand"));
            return 0;
        }
        String url = StringArgumentType.getString(ctx, "url");
        ItemRules.Rule rule = ItemRules.suggest(new ModItemView(stack), url, cancel);
        RuleBindings.items().put(rule);
        RuleBindings.saveItems();
        String warning = rule.tag == null && rule.name == null ? " (every such item: it has no name or plugin id)" : "";
        ctx.getSource().sendSuccess(() -> Component.literal("WebGUI: bound items by " + rule.describe() + " -> " + url + warning), true);
        return 1;
    }

    private static ItemStack held(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        return player.getItemInHand(InteractionHand.MAIN_HAND);
    }
}
