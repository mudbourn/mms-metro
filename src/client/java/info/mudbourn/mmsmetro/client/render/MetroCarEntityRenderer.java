package info.mudbourn.mmsmetro.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.MinecartRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

// Draws a metro car with the wheeled cart model, posed from our own yaw and pitch.
public class MetroCarEntityRenderer extends EntityRenderer<MetroCarEntity, MetroCarEntityRenderer.State> {

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("mms_metro", "textures/entity/car/metro_car.png");

    private static final Identifier CHIMNEY_TEXTURE = Identifier.fromNamespaceAndPath("mms_metro", "textures/entity/car/chimney.png");

    // Blast furnace scale and the corner it is placed from so it sits centred on the floor.
    private static final float FURNACE_SCALE = 0.8f;
    private static final float FURNACE_CORNER = -0.4f;
    private static final float FURNACE_FLOOR = 0.31f;

    // Furnace block textures in the block atlas.
    private static final Identifier FURNACE_FRONT = Identifier.withDefaultNamespace("block/blast_furnace_front");
    private static final Identifier FURNACE_FRONT_ON = Identifier.withDefaultNamespace("block/blast_furnace_front_on");
    private static final Identifier FURNACE_SIDE = Identifier.withDefaultNamespace("block/blast_furnace_side");
    private static final Identifier FURNACE_TOP = Identifier.withDefaultNamespace("block/blast_furnace_top");

    // Trimmed furnace height in block units and the height of its brick cap above the cut.
    private static final float FURNACE_HEIGHT = 13.0f / 16.0f;
    private static final float FURNACE_CUT = 10.0f / 16.0f;

    // Texture rows kept by the trim: the cap shows rows 0 to 3, the body rows 6 to 16.
    private static final float CAP_ROWS = 3.0f / 16.0f;
    private static final float BODY_ROW = 6.0f / 16.0f;

    // Chimney base height, just above the top of the trimmed furnace.
    private static final float CHIMNEY_BASE = FURNACE_FLOOR + FURNACE_SCALE * FURNACE_HEIGHT;

    // Packed-light bits for the sky channel, kept when a lit train raises its block light.
    private static final int SKY_LIGHT_MASK = 0xFFFF0000;

    // Packed-light value of full block light, which a burning furnace casts over its train.
    private static final int FULL_BLOCK_LIGHT = 15 << 4;

    // Opaque white, the neutral tint that leaves the texture unchanged.
    private static final int WHITE = 0xFFFFFFFF;

    private final MetroCarModel model;
    private final MetroCarModel bodyModel;
    private final MetroCarModel trimModel;
    private final MetroCarModel furnaceModel;
    private final MetroCarModel furnaceBodyModel;
    private final MetroCarModel furnaceTrimModel;
    private final ChimneyModel chimneyModel;

    public MetroCarEntityRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);

        this.shadowRadius = 0.7f;
        this.model = new MetroCarModel(MetroCarModel.createBodyLayer(false).bakeRoot(), MetroCarModel.Layer.ALL);
        this.bodyModel = new MetroCarModel(MetroCarModel.createBodyLayer(false).bakeRoot(), MetroCarModel.Layer.BODY);
        this.trimModel = new MetroCarModel(MetroCarModel.createBodyLayer(false).bakeRoot(), MetroCarModel.Layer.TRIM);
        this.furnaceModel = new MetroCarModel(MetroCarModel.createBodyLayer(true).bakeRoot(), MetroCarModel.Layer.ALL);
        this.furnaceBodyModel = new MetroCarModel(MetroCarModel.createBodyLayer(true).bakeRoot(), MetroCarModel.Layer.BODY);
        this.furnaceTrimModel = new MetroCarModel(MetroCarModel.createBodyLayer(true).bakeRoot(), MetroCarModel.Layer.TRIM);
        this.chimneyModel = new ChimneyModel(ChimneyModel.createBodyLayer().bakeRoot());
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
        // A flipped car keeps its body facing the way it did before the train turned around.
        boolean flipped = entity.isFlipped();
        state.lerpedYaw = entity.getLerpedPathYaw(tickDelta) + (flipped ? 180.0f : 0.0f);
        state.lerpedPitch = flipped ? -entity.getLerpedPathPitch(tickDelta) : entity.getLerpedPathPitch(tickDelta);
        // Advance the synced arc by the partial tick so the wheels turn every frame, backward on a flipped car.
        float arc = entity.getArcLength() + entity.getSpeed() * tickDelta;
        state.arcLength = flipped ? -arc : arc;
        // Tint only a running car that has a line colour; parked and unlined cars stay white.
        int color = entity.getHudLineColor();
        boolean tinted = entity.isTinted() && (color >>> 24) != 0;
        state.tintColor = tinted ? color : WHITE;
        state.furnace = entity.isFurnace();
        if (entity.isTrainLit()) {
            state.lightCoords = (state.lightCoords & SKY_LIGHT_MASK) | FULL_BLOCK_LIGHT;
        }
        // The furnace mouth faces out from whichever end of the train the car sits at.
        state.frontWest = (entity.getCarIndex() == 0) != flipped;
        state.furnaceLit = entity.isFurnaceLit();
    }

    @Override
    public void submit(State state, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState camera) {
        super.submit(state, matrices, queue, camera);

        if (state.furnace) {
            submitFurnace(state, matrices, queue);
        }

        matrices.pushPose();
        // Orient about the rail pivot, lift the body onto it, then flip into the model's coordinate space.
        matrices.rotateDegrees(Axis.YP, 90.0f - state.lerpedYaw);
        matrices.rotateDegrees(Axis.ZP, state.lerpedPitch);
        matrices.translate(0.0f, 0.375f, 0.0f);
        matrices.scale(-1.0f, -1.0f, 1.0f);

        if (state.tintColor == WHITE) {
            submitLayer(state.furnace ? this.furnaceModel : this.model, state, matrices, queue, WHITE);
        } else {
            submitLayer(state.furnace ? this.furnaceBodyModel : this.bodyModel, state, matrices, queue, WHITE);
            submitLayer(state.furnace ? this.furnaceTrimModel : this.trimModel, state, matrices, queue, state.tintColor);
        }

        matrices.popPose();
    }

    // Submits one car model layer with the given tint.
    private void submitLayer(MetroCarModel layer, State state, PoseStack matrices, SubmitNodeCollector queue, int tint) {
        queue.submitModel(
            layer,
            state,
            matrices,
            layer.renderType(TEXTURE),
            state.lightCoords,
            OverlayTexture.NO_OVERLAY,
            tint,
            null,
            state.outlineColor
        );
    }

    // Draws the trimmed blast furnace and the chimney on top of it in the car's orientation.
    private void submitFurnace(State state, PoseStack matrices, SubmitNodeCollector queue) {
        matrices.pushPose();
        matrices.rotateDegrees(Axis.YP, 90.0f - state.lerpedYaw);
        matrices.rotateDegrees(Axis.ZP, state.lerpedPitch);

        matrices.pushPose();
        matrices.translate(FURNACE_CORNER, FURNACE_FLOOR, FURNACE_CORNER);
        matrices.scale(FURNACE_SCALE, FURNACE_SCALE, FURNACE_SCALE);
        TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        TextureAtlasSprite front = atlas.getSprite(state.furnaceLit ? FURNACE_FRONT_ON : FURNACE_FRONT);
        TextureAtlasSprite side = atlas.getSprite(FURNACE_SIDE);
        TextureAtlasSprite top = atlas.getSprite(FURNACE_TOP);
        TextureAtlasSprite west = state.frontWest ? front : side;
        TextureAtlasSprite east = state.frontWest ? side : front;
        int light = state.lightCoords;
        queue.submitCustomGeometry(matrices, RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS), (pose, buffer) -> {
            wall(pose, buffer, west, light, 0.0f, 0.0f, 0.0f, 1.0f, -1.0f, 0.0f, 0.0f);
            wall(pose, buffer, east, light, 1.0f, 1.0f, 1.0f, 0.0f, 1.0f, 0.0f, 0.0f);
            wall(pose, buffer, side, light, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, -1.0f);
            wall(pose, buffer, side, light, 0.0f, 1.0f, 1.0f, 1.0f, 0.0f, 0.0f, 1.0f);
            float h = FURNACE_HEIGHT;
            vertex(pose, buffer, top, light, 0.0f, h, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f);
            vertex(pose, buffer, top, light, 0.0f, h, 1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f);
            vertex(pose, buffer, top, light, 1.0f, h, 1.0f, 1.0f, 1.0f, 0.0f, 1.0f, 0.0f);
            vertex(pose, buffer, top, light, 1.0f, h, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f);
            vertex(pose, buffer, top, light, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, -1.0f, 0.0f);
            vertex(pose, buffer, top, light, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, -1.0f, 0.0f);
            vertex(pose, buffer, top, light, 1.0f, 0.0f, 1.0f, 1.0f, 1.0f, 0.0f, -1.0f, 0.0f);
            vertex(pose, buffer, top, light, 0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, -1.0f, 0.0f);
        });
        matrices.popPose();

        matrices.translate(0.0f, CHIMNEY_BASE, 0.0f);
        matrices.scale(-1.0f, -1.0f, 1.0f);
        queue.submitModel(
            this.chimneyModel,
            state,
            matrices,
            this.chimneyModel.renderType(CHIMNEY_TEXTURE),
            state.lightCoords,
            OverlayTexture.NO_OVERLAY,
            WHITE,
            null,
            state.outlineColor
        );
        matrices.popPose();
    }

    // Emits one side wall as a body quad below the cut and a brick cap quad above it.
    private static void wall(PoseStack.Pose pose, VertexConsumer buffer, TextureAtlasSprite sprite, int light, float x0, float z0, float x1, float z1, float nx, float ny, float nz) {
        quad(pose, buffer, sprite, light, x0, z0, x1, z1, 0.0f, FURNACE_CUT, BODY_ROW, 1.0f, nx, ny, nz);
        quad(pose, buffer, sprite, light, x0, z0, x1, z1, FURNACE_CUT, FURNACE_HEIGHT, 0.0f, CAP_ROWS, nx, ny, nz);
    }

    // Emits one vertical quad from the left edge to the right edge between two heights and two texture rows.
    private static void quad(PoseStack.Pose pose, VertexConsumer buffer, TextureAtlasSprite sprite, int light, float x0, float z0, float x1, float z1, float y0, float y1, float v0, float v1, float nx, float ny, float nz) {
        vertex(pose, buffer, sprite, light, x0, y1, z0, 0.0f, v0, nx, ny, nz);
        vertex(pose, buffer, sprite, light, x0, y0, z0, 0.0f, v1, nx, ny, nz);
        vertex(pose, buffer, sprite, light, x1, y0, z1, 1.0f, v1, nx, ny, nz);
        vertex(pose, buffer, sprite, light, x1, y1, z1, 1.0f, v0, nx, ny, nz);
    }

    // Emits one furnace vertex with sprite-relative texture coordinates.
    private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, TextureAtlasSprite sprite, int light, float x, float y, float z, float u, float v, float nx, float ny, float nz) {
        buffer.addVertex(pose, x, y, z)
            .setColor(WHITE)
            .setUv(sprite.getU(u), sprite.getV(v))
            .setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(light)
            .setNormal(pose, nx, ny, nz);
    }

    public static class State extends MinecartRenderState {
        public float lerpedYaw;
        public float lerpedPitch;
        public float arcLength;
        public int tintColor = WHITE;
        public boolean furnace;
        public boolean frontWest;
        public boolean furnaceLit;
    }
}
