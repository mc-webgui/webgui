package land.webgui.compat;

/**
 * The pipeline a screen draws a plain texture with.
 *
 * <p>From 1.21.5 a blit names its pipeline. 26.3 moved the pipeline type to another package,
 * and 26.4 moved the name into a type of its own, {@code GuiPipeline}. One constant here rather than a branch at every blit.
 */
public final class Pipelines {

    private Pipelines() {
    }

    //? if >26.3 {
    /*public static final net.minecraft.client.gui.GuiPipeline GUI_TEXTURED = net.minecraft.client.gui.GuiPipeline.TEXTURED;
    *///? } else if >26.2 {
    /*public static final com.mojang.renderpearl.api.pipeline.RenderPipeline GUI_TEXTURED = net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED;
    *///? } else if >=1.21.5 {
    public static final com.mojang.blaze3d.pipeline.RenderPipeline GUI_TEXTURED = net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED;
    //? }
}
