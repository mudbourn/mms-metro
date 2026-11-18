package info.mudbourn.mmsmetro.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.cart.MinecartModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.MinecartRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

// Draws a metro car with the vanilla minecart model, posed from our own yaw and pitch.
public class MetroCarEntityRenderer extends EntityRenderer<MetroCarEntity, MetroCarEntityRenderer.State> {

    private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/entity/minecart/minecart.png");

    // Opaque white, the neutral tint that leaves the texture unchanged.
    private static final int WHITE = 0xFFFFFFFF;

    private final MinecartModel model;

    public MetroCarEntityRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);

        this.shadowRadius = 0.7f;
        this.model = new MinecartModel(ctx.bakeLayer(ModelLayers.MINECART));
    }

    // Never frustum-cull a car; it is teleport-driven, so its cull box can lag the body a frame and blink a mid-train car out while it sits in full view.
    @Override
    public boolean shouldRender(MetroCarEntity entity, Frustum frustum, double cameraX, double cameraY, double cameraZ, float partialTick) {
        return true;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(MetroCarEntity entity, State state, float tickDelta) {
        super.extractRenderState(entity, state, tickDelta);
        state.lerpedYaw = entity.getLerpedPathYaw(tickDelta);
        state.lerpedPitch = entity.getLerpedPathPitch(tickDelta);
        // Tint the car by its line colour, falling back to an untinted white when none is set.
        int color = entity.getHudLineColor();
        state.tintColor = (color >>> 24) == 0 ? WHITE : color;
    }

    @Override
    public void submit(State state, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState camera) {
        super.submit(state, matrices, queue, camera);

        matrices.pushPose();
        // Orient about the rail pivot, lift the body onto it, then flip into the model's coordinate space.
        matrices.rotateDegrees(Axis.YP, 90.0f - state.lerpedYaw);
        matrices.rotateDegrees(Axis.ZP, state.lerpedPitch);
        matrices.translate(0.0f, 0.375f, 0.0f);
        matrices.scale(-1.0f, -1.0f, 1.0f);

        queue.submitModel(
            this.model,
            state,
            matrices,
            this.model.renderType(TEXTURE),
            state.lightCoords,
            OverlayTexture.NO_OVERLAY,
            state.tintColor,
            null,
            state.outlineColor
        );

        matrices.popPose();
    }

    public static class State extends MinecartRenderState {
        public float lerpedYaw;
        public float lerpedPitch;
        public int tintColor = WHITE;
    }
}
