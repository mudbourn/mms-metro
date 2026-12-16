package info.mudbourn.mmsmetro.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.FacingMarkerBlock;
import info.mudbourn.mmsmetro.block.StationMapBlock;
import info.mudbourn.mmsmetro.block.entity.StationMapBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;

public class StationMapRenderer implements BlockEntityRenderer<StationMapBlockEntity, StationMapRenderState> {

    private static final Component LABEL = Component.translatable("gui.mms_metro.you_are_here");

    private static final Identifier LARGE_MAP = texture("map_1600");
    private static final Identifier MEDIUM_MAP = texture("map_800");
    private static final Identifier SMALL_MAP = texture("map_400");
    private static final Identifier RING = texture("ring");
    private static final Identifier SOLID = texture("solid");

    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;

    private static final float MAP_BLOCKS = 2.875F;
    private static final float FRAME_BLOCKS = 0.125F;
    private static final float PANEL_FRONT = -0.4365F;
    private static final float LARGE_MAP_DENSITY = 330.0F;
    private static final float MEDIUM_MAP_DENSITY = 165.0F;

    private static final float LAYER_DEPTH = 2.0F;
    private static final float LEADER_HALF_WIDTH = 3.0F;
    private static final float PULSE_GROWTH = 40.0F;
    private static final int PULSE_MILLIS = 1800;
    private static final float LABEL_HALF_WIDTH = 120.0F;
    private static final float LABEL_HALF_HEIGHT = 24.0F;
    private static final float LABEL_TEXT_WIDTH = 212.0F;
    private static final float LABEL_TEXT_SCALE = 3.5F;

    private final Font font;

    public StationMapRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.font();
    }

    @Override
    public StationMapRenderState createRenderState() {
        return new StationMapRenderState();
    }

    @Override
    public void extractRenderState(
        StationMapBlockEntity map,
        StationMapRenderState state,
        float partialTick,
        Vec3 cameraPos,
        ModelFeatureRenderer.CrumblingOverlay breakProgress
    ) {
        BlockEntityRenderer.super.extractRenderState(
            map,
            state,
            partialTick,
            cameraPos,
            breakProgress
        );

        state.facing = map.getBlockState().getValue(FacingMarkerBlock.FACING);
        state.size = map.getBlockState().getValue(StationMapBlock.SIZE);
        state.showsMap = map.getPicture().isEmpty();
        state.station = state.showsMap ? StationMapLayout.find(map.getStationName()) : null;
        state.picture = state.showsMap ? null : PictureStore.find(map.getPicture(), map.getPictureVersion());
    }

    @Override
    public void submit(StationMapRenderState state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        poses.pushPose();
        poses.translate(0.5F, 0.5F, 0.5F);
        poses.rotateDegrees(Axis.YP, -state.facing.toYRot());
        poses.translate(0.0F, 0.0F, PANEL_FRONT);

        if (state.showsMap) {
            this.submitMap(
                state,
                poses,
                collector,
                camera
            );
        } else if (state.picture != null) {
            submitPicture(
                state,
                state.picture,
                poses,
                collector,
                camera
            );
        }

        poses.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    private void submitMap(
        StationMapRenderState state,
        PoseStack poses,
        SubmitNodeCollector collector,
        CameraRenderState camera
    ) {
        float size = StationMapLayout.size();
        float scale = MAP_BLOCKS / size;

        poses.scale(scale, -scale, scale);
        poses.translate(-size / 2.0F, -size / 2.0F, 0.0F);

        submitQuad(
            poses,
            collector,
            0,
            mapTexture(state, camera),
            WHITE,
            0.0F,
            0.0F,
            size,
            size
        );

        if (state.station != null) {
            this.submitMarker(state.station, poses, collector);
        }
    }

    private static void submitPicture(
        StationMapRenderState state,
        PictureStore.Picture picture,
        PoseStack poses,
        SubmitNodeCollector collector,
        CameraRenderState camera
    ) {
        float width = state.size.width() - FRAME_BLOCKS;
        float height = state.size.height() - FRAME_BLOCKS;
        float centre = state.size.height() % 2 == 0 ? 0.5F : 0.0F;
        float density = Math.min(picture.width() / width, picture.height() / height);
        float marginU = (1.0F - width * density / picture.width()) / 2.0F;
        float marginV = (1.0F - height * density / picture.height()) / 2.0F;

        poses.translate(0.0F, centre, 0.0F);
        poses.scale(1.0F, -1.0F, 1.0F);
        submitQuad(
            poses,
            collector,
            0,
            picture.texture(pixelsPerBlock(state, camera) / density),
            WHITE,
            -width / 2.0F,
            -height / 2.0F,
            width / 2.0F,
            height / 2.0F,
            marginU,
            marginV
        );
    }

    private void submitMarker(StationMapLayout.Station station, PoseStack poses, SubmitNodeCollector collector) {
        float pulse = (Util.getMillis() % PULSE_MILLIS) / (float) PULSE_MILLIS;

        submitLeader(station, poses, collector);
        submitRing(
            station,
            poses,
            collector,
            station.radius(),
            WHITE
        );
        submitRing(
            station,
            poses,
            collector,
            station.radius() + PULSE_GROWTH * pulse,
            ARGB.white(1.0F - pulse)
        );
        submitQuad(
            poses,
            collector,
            3,
            SOLID,
            WHITE,
            station.labelX() - LABEL_HALF_WIDTH,
            station.labelY() - LABEL_HALF_HEIGHT,
            station.labelX() + LABEL_HALF_WIDTH,
            station.labelY() + LABEL_HALF_HEIGHT
        );
        this.submitLabelText(station, poses, collector);
    }

    private void submitLabelText(StationMapLayout.Station station, PoseStack poses, SubmitNodeCollector collector) {
        FormattedCharSequence text = LABEL.getVisualOrderText();
        int width = this.font.width(text);
        float scale = Math.min(LABEL_TEXT_SCALE, LABEL_TEXT_WIDTH / width);

        poses.pushPose();
        poses.translate(station.labelX(), station.labelY(), 4 * LAYER_DEPTH);
        poses.scale(scale, scale, 1.0F);
        collector.order(4).submitText(
            poses,
            (1 - width) / 2.0F,
            -3.5F,
            text,
            false,
            Font.DisplayMode.NORMAL,
            LightCoordsUtil.FULL_BRIGHT,
            BLACK,
            0,
            0
        );
        poses.popPose();
    }

    private static void submitLeader(StationMapLayout.Station station, PoseStack poses, SubmitNodeCollector collector) {
        float acrossX = station.labelX() - station.x();
        float acrossY = station.labelY() - station.y();
        float length = Mth.sqrt(acrossX * acrossX + acrossY * acrossY);

        poses.pushPose();
        poses.translate(station.x(), station.y(), 0.0F);
        poses.rotateDegrees(Axis.ZP, (float) Math.toDegrees(Math.atan2(acrossY, acrossX)));
        submitQuad(
            poses,
            collector,
            1,
            SOLID,
            WHITE,
            station.radius(),
            -LEADER_HALF_WIDTH,
            length,
            LEADER_HALF_WIDTH
        );
        poses.popPose();
    }

    private static void submitRing(
        StationMapLayout.Station station,
        PoseStack poses,
        SubmitNodeCollector collector,
        float radius,
        int color
    ) {
        submitQuad(
            poses,
            collector,
            2,
            RING,
            color,
            station.x() - radius,
            station.y() - radius,
            station.x() + radius,
            station.y() + radius
        );
    }

    private static void submitQuad(
        PoseStack poses,
        SubmitNodeCollector collector,
        int layer,
        Identifier texture,
        int color,
        float left,
        float top,
        float right,
        float bottom
    ) {
        submitQuad(
            poses,
            collector,
            layer,
            texture,
            color,
            left,
            top,
            right,
            bottom,
            0.0F,
            0.0F
        );
    }

    private static void submitQuad(
        PoseStack poses,
        SubmitNodeCollector collector,
        int layer,
        Identifier texture,
        int color,
        float left,
        float top,
        float right,
        float bottom,
        float marginU,
        float marginV
    ) {
        float depth = layer * LAYER_DEPTH;

        collector.order(layer).submitCustomGeometry(
            poses,
            RenderTypes.text(texture),
            (pose, buffer) -> {
                addCorner(
                    pose,
                    buffer,
                    color,
                    left,
                    top,
                    depth,
                    marginU,
                    marginV
                );

                addCorner(
                    pose,
                    buffer,
                    color,
                    left,
                    bottom,
                    depth,
                    marginU,
                    1.0F - marginV
                );

                addCorner(
                    pose,
                    buffer,
                    color,
                    right,
                    bottom,
                    depth,
                    1.0F - marginU,
                    1.0F - marginV
                );

                addCorner(
                    pose,
                    buffer,
                    color,
                    right,
                    top,
                    depth,
                    1.0F - marginU,
                    marginV
                );
            }
        );
    }

    private static void addCorner(
        PoseStack.Pose pose,
        VertexConsumer buffer,
        int color,
        float x,
        float y,
        float depth,
        float u,
        float v
    ) {
        buffer.addVertex(pose, x, y, depth)
            .setColor(color)
            .setUv(u, v)
            .setLight(LightCoordsUtil.FULL_BRIGHT);
    }

    private static double pixelsPerBlock(StationMapRenderState state, CameraRenderState camera) {
        double distance = Math.max(0.1, Math.sqrt(state.blockPos.distToCenterSqr(camera.pos)));
        float focalLength = Math.abs(camera.projectionMatrix.m11());

        return Minecraft.getInstance().getWindow().getHeight() * focalLength / (2.0 * distance);
    }

    private static Identifier mapTexture(StationMapRenderState state, CameraRenderState camera) {
        double pixelsPerBlock = pixelsPerBlock(state, camera);

        if (pixelsPerBlock > LARGE_MAP_DENSITY) {
            return LARGE_MAP;
        }

        return pixelsPerBlock > MEDIUM_MAP_DENSITY ? MEDIUM_MAP : SMALL_MAP;
    }

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "textures/station_map/" + name + ".png");
    }
}
