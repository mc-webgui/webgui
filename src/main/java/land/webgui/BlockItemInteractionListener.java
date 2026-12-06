package land.webgui;

import land.webgui.compat.Levels;
import land.webgui.server.BlockLocation;
import land.webgui.server.EntityBinding;
import land.webgui.server.WebviewEntityContext;
import land.webgui.server.WebviewPlaceholders;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
//? if fabric {
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
//? if <1.21.2 {
/*import net.minecraft.world.InteractionResultHolder;
*///? }
//? } else {
/*import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;*/
//? }

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Right clicks on bound blocks and with bound items, the way {@link EntityInteractionListener}
 * handles bound entities.
 *
 * <p>A bound block wins over a bound item in the hand: the block is what the player aimed at.
 */
public final class BlockItemInteractionListener {

    /**
     * How long after a page opened from a binding another one is not opened.
     *
     * <p>One right click on a block can reach the server twice: as a use on the block and, when
     * the client's own guess at that came to nothing, again as a use of the item in the air. A
     * player holding a bound item while clicking a bound block would otherwise get two pages.
     */
    private static final long REPEAT_NANOS = 250_000_000L;
    private static final Map<UUID, Long> lastOpened = new ConcurrentHashMap<>();

    private BlockItemInteractionListener() {}

    /** What a click on a block came to. */
    private enum Outcome { NONE, OPENED_PASS, OPENED_CANCEL, BOUND_BLOCK }

    /**
     * A right click on a block with the given hand: opens the block's page, or the item's when
     * the block has none.
     */
    private static Outcome onBlock(ServerPlayer player, Level level, InteractionHand hand, BlockPos pos) {
        BlockLocation at = new BlockLocation(Levels.dimension(level), pos.getX(), pos.getY(), pos.getZ());
        var bound = BlockBindingStore.get(at);
        if (bound.isPresent()) {
            // The main hand only, as for entities: the off hand fires right after it.
            if (hand != InteractionHand.MAIN_HAND) return Outcome.BOUND_BLOCK;
            if (!firstOpen(player)) return bound.get().cancelInteraction() ? Outcome.OPENED_CANCEL : Outcome.OPENED_PASS;
            EntityBinding b = bound.get();
            String blockId = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
            String url = WebviewPlaceholders.resolveBlock(b.urlTemplate(), player, at, blockId);
            WebviewNetworking.openGuiWithContext(player, url, WebviewEntityContext.blockJson(at, blockId));
            return b.cancelInteraction() ? Outcome.OPENED_CANCEL : Outcome.OPENED_PASS;
        }
        return onItem(player, hand) ? Outcome.OPENED_CANCEL : Outcome.NONE;
    }

    /** A right click with an item in the given hand; true when it opened a page. */
    private static boolean onItem(ServerPlayer player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        String template = BoundItems.url(stack);
        if (template == null) return false;
        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        // Checked filled in: where the page really goes is what has to be allowed.
        String url = WebviewPlaceholders.resolveItem(template, player, itemId);
        if (!BoundItems.allowed(url)) return false;
        if (!firstOpen(player)) return true;
        WebviewNetworking.openGuiWithContext(player, url, WebviewEntityContext.itemJson(stack));
        return true;
    }

    /** False when a page from a binding opened for this player a moment ago. */
    private static boolean firstOpen(ServerPlayer player) {
        long now = System.nanoTime();
        Long before = lastOpened.put(player.getUUID(), now);
        return before == null || now - before > REPEAT_NANOS;
    }

    //? if fabric {
    public static void register() {
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (world.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
            return switch (onBlock(sp, world, hand, hitResult.getBlockPos())) {
                case OPENED_CANCEL -> InteractionResult.SUCCESS;
                case NONE, OPENED_PASS, BOUND_BLOCK -> InteractionResult.PASS;
            };
        });
        //? if >=1.21.2 {
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (world.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
            return onItem(sp, hand) ? InteractionResult.SUCCESS : InteractionResult.PASS;
        });
        //? } else {
        /*UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (world.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.pass(stack);
            return onItem(sp, hand) ? InteractionResultHolder.success(stack) : InteractionResultHolder.pass(stack);
        });
        *///? }
    }
    //? } else {
    /*public static void register() {
        NeoForge.EVENT_BUS.addListener(BlockItemInteractionListener::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(BlockItemInteractionListener::onRightClickItem);
    }

    // Both events fire on both sides; only the server opens pages, and only for a ServerPlayer.
    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        if (onBlock(sp, event.getLevel(), event.getHand(), event.getPos()) == Outcome.OPENED_CANCEL) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    private static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        if (onItem(sp, event.getHand())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }*/
    //? }
}
