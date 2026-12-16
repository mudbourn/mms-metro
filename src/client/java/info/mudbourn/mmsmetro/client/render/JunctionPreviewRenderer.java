package info.mudbourn.mmsmetro.client.render;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

// Draws a junction rail in 3D inside the junction editor, seen from above at a tilt.
public final class JunctionPreviewRenderer extends PictureInPictureRenderer<JunctionPreviewRenderer.State> {

    // Degrees the rail is tipped towards the viewer; 90 would look straight down.
    private static final float TILT = 55.0F;

    // One preview to draw: the rail model and the screen area it fills.
    public record State(BlockStateModel model, int x0, int y0, int x1, int y1, float scale,
                        @Nullable ScreenRectangle scissorArea,
                        @Nullable ScreenRectangle bounds) implements PictureInPictureRenderState {
    }

    // Queues a preview of the model in a square of the screen.
    public static void submit(GuiGraphicsExtractor graphics, BlockStateModel model, int x, int y, int size) {
        ScreenRectangle scissor = graphics.scissorStack.peek();
        graphics.guiRenderState.addPicturesInPictureState(new State(model,
            x,
            y,
            x + size,
            y + size,
            size * 0.7F,
            scissor,
            PictureInPictureRenderState.getBounds(x, y, x + size, y + size, scissor)));
    }

    @Override
    public Class<State> getRenderStateClass() {
        return State.class;
    }

    @Override
    protected void renderToTexture(State state, PoseStack poseStack, SubmitNodeCollector collector) {
        Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_3D);
        poseStack.scale(1.0F, -1.0F, -1.0F);
        poseStack.rotateDegrees(Axis.XP, TILT);
        poseStack.translate(-0.5F, -0.0625F, -0.5F);
        List<BlockStateModelPart> parts = new ArrayList<>();
        state.model().collectParts(RandomSource.create(0L), parts);
        collector.submitBlockModel(poseStack,
            Sheets.cutoutBlockItemSheet(),
            parts,
            BlockModelRenderState.EMPTY_TINTS,
            LightCoordsUtil.FULL_BRIGHT,
            OverlayTexture.NO_OVERLAY,
            0);
    }

    @Override
    protected float getTranslateY(int height, int guiScale) {
        return height / 2.0F;
    }

    @Override
    protected String getTextureLabel() {
        return "junction_preview";
    }
}
