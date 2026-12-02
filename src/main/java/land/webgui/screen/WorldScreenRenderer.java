package land.webgui.screen;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import land.webgui.compat.Ids;
import land.webgui.compat.Mc;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
//? if >1.21.10 {
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
//? } else {
/*import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
*///? }
//? if !fabric {
/*import net.neoforged.neoforge.common.NeoForge;
*///? }

/**
 * Draws the screens in the world.
 *
 * <p>Each screen is one quad with the page on it, lit as if it gave off its own light: a
 * screen is a display, and a display in a dark room is not dark. The quad goes through the
 * game's own text render type, which already has everything a page needs — the texture as it
 * is, alpha for a page with a transparent background, and a depth offset so a screen hung
 * flat against a wall does not flicker into it.
 *
 * <p>How it reaches the frame differs, and that is most of this class:
 *
 * <ul>
 * <li><strong>Up to 1.21.1</strong> the world is drawn straight away, so the quad is written
 *     into the game's buffers right after the entities and drawn there and then.</li>
 * <li><strong>From 1.21.11</strong> the world is collected first and drawn later, and the
 *     quad is handed in with everything else as custom geometry. NeoForge 1.21.11 has no way
 *     in to that collection, so there it is drawn straight away too.</li>
 * </ul>
 *
 * <p>Seen from behind, a screen is a dark panel rather than a mirrored page or nothing at
 * all: something a player can walk around and still read as an object. A screen with a
 * transparent page has no casing to show: it is only what the page draws, so from behind it
 * shows the page again, the right way round, and while it has nothing to show it is not there.
 */
public final class WorldScreenRenderer {

    /** The screens to draw this frame, in the order to draw them; kept to spare the garbage. */
    private static final List<WorldScreens.Live> SORTED = new ArrayList<>();

    /** Sky and block light both at their brightest. */
    private static final int FULL_BRIGHT = 0xF000F0;

    /** Untinted: the face of a screen whose page has not painted yet, and the back of every screen. */
    private static final int PANEL_COLOR = 0xFFFFFFFF;
    private static final int BACK_COLOR = 0xFFFFFFFF;

    // A screen that is off is black; its back is the dark grey of a casing.
    //? if >1.21.10 {
    private static final Identifier PANEL = Ids.of("minecraft", "textures/block/black_concrete.png");
    private static final Identifier BACK = Ids.of("minecraft", "textures/block/gray_concrete.png");
    //? } else {
    /*private static final ResourceLocation PANEL = Ids.of("minecraft", "textures/block/black_concrete.png");
    private static final ResourceLocation BACK = Ids.of("minecraft", "textures/block/gray_concrete.png");
    *///? }

    private WorldScreenRenderer() {
    }

    public static void register() {
        //? if fabric {
        //? if >=26 {
        /*net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(
                context -> submit(context.submitNodeCollector(), context.poseStack()));
        *///? } else if >1.21.10 {
        net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.BEFORE_ENTITIES.register(
                context -> submit(context.commandQueue(), context.matrices()));
        //? } else {
        /*net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.AFTER_ENTITIES.register(
                context -> drawNow(context.matrixStack()));
        *///? }
        //? } else {
        /*//? if >=26 {
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent event) ->
                submit(event.getSubmitNodeCollector(), event.getPoseStack()));
        //? } else if >1.21.10 {
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterEntities event) ->
                drawNow(event.getPoseStack()));
        //? } else {
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderLevelStageEvent event) -> {
            if (event.getStage() == net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
                drawNow(event.getPoseStack());
            }
        });
        //? }
        *///? }
    }

    /** One quad: where it goes, what it is drawn with, and how. */
    private interface Sink {
        void quad(PoseStack poses, RenderType type, float halfWidth, float halfHeight, int color, boolean back);
    }

    //? if >1.21.10 {
    // Hands the quads in with the rest of the world, to be drawn when it is. (A line comment:
    // on older versions this whole method is commented out, and a block comment would end it.)
    private static void submit(net.minecraft.client.renderer.OrderedSubmitNodeCollector collector, PoseStack poses) {
        if (collector == null) {
            return;
        }
        collect(poses != null ? poses : new PoseStack(), (stack, type, hw, hh, color, back) ->
                collector.submitCustomGeometry(stack, type,
                        (pose, consumer) -> emit(consumer, pose.pose(), hw, hh, color, back)));
    }
    //? }

    //? if <26 {
    // Draws the quads at once, into the frame being drawn. (Line comments: from 26 on this
    // method is commented out, the game no longer having buffers to draw into straight away.)
    private static void drawNow(PoseStack poses) {
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        collect(poses != null ? poses : new PoseStack(), (stack, type, hw, hh, color, back) -> {
            emit(buffers.getBuffer(type), stack.last().pose(), hw, hh, color, back);
            // Now, not with the entities: by the time the game ends its own batches this
            // frame's buffers may already have been drawn.
            buffers.endBatch(type);
        });
    }
    //? }

    private static void collect(PoseStack poses, Sink sink) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !WorldScreens.anyToDraw()) {
            return;
        }
        Vec3 camera = Mc.cameraPosition(mc);
        // Furthest first: a page with a transparent background blends over whatever was drawn
        // before it, so a screen behind it has to be there already.
        SORTED.clear();
        SORTED.addAll(WorldScreens.drawable());
        SORTED.sort(Comparator.comparingDouble(
                (WorldScreens.Live s) -> -camera.distanceToSqr(s.cx, s.cy, s.cz)));
        for (WorldScreens.Live screen : SORTED) {
            double dx = screen.cx - camera.x;
            double dy = screen.cy - camera.y;
            double dz = screen.cz - camera.z;
            boolean front = dx * screen.nx + dy * screen.ny + dz * screen.nz < 0;

            poses.pushPose();
            poses.translate(dx, dy, dz);
            // Into the matrix itself: mulPose takes a quaternion on some versions and only a
            // matrix on others, and nothing here is lit, so the normals it would also turn
            // do not matter.
            poses.last().pose().rotate(screen.rotation);
            if (front || screen.transparent()) {
                var texture = screen.textureForFrame();
                if (texture != null) {
                    sink.quad(poses, page(texture), screen.halfWidth, screen.halfHeight, 0xFFFFFFFF, !front);
                } else if (!screen.transparent()) {
                    sink.quad(poses, panel(), screen.halfWidth, screen.halfHeight, PANEL_COLOR, false);
                }
            } else {
                sink.quad(poses, back(), screen.halfWidth, screen.halfHeight, BACK_COLOR, true);
            }
            poses.popPose();
        }
    }

    /**
     * The four corners, in the screen's own space: x to the right, y up, the face towards +z.
     * Counter-clockwise as seen from the side it is meant to be seen from.
     */
    private static void emit(VertexConsumer out, Matrix4f pose, float hw, float hh, int color, boolean back) {
        if (back) {
            vertex(out, pose, hw, -hh, color, 0, 1);
            vertex(out, pose, -hw, -hh, color, 1, 1);
            vertex(out, pose, -hw, hh, color, 1, 0);
            vertex(out, pose, hw, hh, color, 0, 0);
        } else {
            vertex(out, pose, -hw, -hh, color, 0, 1);
            vertex(out, pose, hw, -hh, color, 1, 1);
            vertex(out, pose, hw, hh, color, 1, 0);
            vertex(out, pose, -hw, hh, color, 0, 0);
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, float x, float y, int color, float u, float v) {
        //? if >=1.21 {
        out.addVertex(pose, x, y, 0f).setColor(color).setUv(u, v).setLight(FULL_BRIGHT);
        //? } else {
        /*out.vertex(pose, x, y, 0f)
                .color((color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF, (color >>> 24) & 0xFF)
                .uv(u, v).uv2(FULL_BRIGHT).endVertex();
        *///? }
    }

    //? if >1.21.10 {
    // The texture as the browser hands it over: an Identifier, typed loosely so the screen
    // that keeps it need not branch on what the game calls one.
    private static RenderType page(Object texture) {
        return RenderTypes.textPolygonOffset((Identifier) texture);
    }

    private static RenderType panel() {
        return RenderTypes.textPolygonOffset(PANEL);
    }

    private static RenderType back() {
        return RenderTypes.text(BACK);
    }
    //? } else {
    /*private static RenderType page(Object texture) {
        return RenderType.textPolygonOffset((ResourceLocation) texture);
    }

    private static RenderType panel() {
        return RenderType.textPolygonOffset(PANEL);
    }

    private static RenderType back() {
        return RenderType.text(BACK);
    }
    *///? }
}
