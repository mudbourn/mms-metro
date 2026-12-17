package info.mudbourn.mmsmetro.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import info.mudbourn.mmsmetro.block.SpectralVeilBlock;
import info.mudbourn.mmsmetro.block.VeilDimension;
import java.util.EnumMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelTerrainRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;

public final class VeilRenderer {

    private static final double SURFACE_OFFSET = 0.003;

    private static final double REBUILD_DISTANCE = 64.0;

    private static final float CAMERA_PULL = 511.0F / 512.0F;

    private static final AABB VEIL_BOX = new AABB(BlockPos.ZERO).inflate(SURFACE_OFFSET);

    private static final Map<VeilDimension, VeilMesh> VEILS = new EnumMap<>(VeilDimension.class);

    private static final Map<VeilDimension, BlockPos> ANCHORS = new EnumMap<>(VeilDimension.class);

    private static BlockPos origin = BlockPos.ZERO;

    private static VeilMesh glass;

    private static VeilView view;

    private static GpuBufferSlice transform;

    private VeilRenderer() {
    }

    public static void register() {
        VeilScan.register();

        VeilSnapshots.register();

        ClientTickEvents.END_CLIENT_TICK.register(VeilRenderer::tick);

        LevelRenderEvents.BEFORE_RENDER_PASS.register(VeilRenderer::prepare);
    }

    public static void draw(RenderPass pass) {
        if (transform == null) {
            return;
        }

        view.draw(
            pass,
            transform,
            VEILS
        );

        transform = null;
    }

    private static void tick(Minecraft client) {
        if (client.level != null && client.player == null) {
            return;
        }

        boolean moved = client.level != null && glass != null && !origin.closerThan(
            client.player.blockPosition(),
            REBUILD_DISTANCE
        );

        if (VeilScan.takeStale(client.level) || moved) {
            rebuild(client.level);
        }

        if (glass == null && view != null) {
            view.close();

            view = null;
        }

        VeilSnapshots.tick(
            client,
            ANCHORS
        );
    }

    private static void rebuild(ClientLevel level) {
        VEILS.values().forEach(VeilMesh::close);

        VEILS.clear();

        ANCHORS.clear();

        if (glass != null) {
            glass.close();
        }

        glass = null;

        if (level == null) {
            return;
        }

        origin = client().player.blockPosition();

        VeilScan.forEachVeil(
            (pos, state) -> ANCHORS.merge(
                state.getValue(SpectralVeilBlock.DIMENSION),
                pos.immutable(),
                VeilRenderer::nearest
            )
        );

        for (VeilDimension dimension : ANCHORS.keySet()) {
            VeilMesh faces = buildVeils(
                level,
                dimension
            );

            if (faces != null) {
                VEILS.put(
                    dimension,
                    faces
                );
            }
        }

        if (VEILS.isEmpty()) {
            return;
        }

        glass = VeilMesh.build(
            "Veil glass",
            origin,
            faces -> VeilScan.forEachNearbyGlass(
                (pos, state) -> addGlass(
                    level,
                    faces,
                    pos,
                    state
                )
            )
        );
    }

    private static BlockPos nearest(BlockPos first, BlockPos second) {
        return first.distSqr(origin) <= second.distSqr(origin) ? first : second;
    }

    private static VeilMesh buildVeils(ClientLevel level, VeilDimension dimension) {
        return VeilMesh.build(
            "Veil faces",
            origin,
            faces -> VeilScan.forEachVeil(
                (pos, state) -> {
                    if (state.getValue(SpectralVeilBlock.DIMENSION) == dimension) {
                        addVeil(
                            level,
                            faces,
                            pos
                        );
                    }
                }
            )
        );
    }

    private static void addVeil(ClientLevel level, VeilMesh.Faces faces, BlockPos pos) {
        for (Direction side : Direction.values()) {
            if (!level.getBlockState(pos.relative(side)).isSolidRender()) {
                faces.add(
                    pos,
                    VEIL_BOX,
                    side
                );
            }
        }
    }

    private static void addGlass(ClientLevel level, VeilMesh.Faces faces, BlockPos pos, BlockState state) {
        VoxelShape shape = state.getShape(
            level,
            pos
        );

        boolean full = Block.isShapeFullBlock(shape);

        for (AABB box : shape.toAabbs()) {
            for (Direction side : Direction.values()) {
                boolean hidden = full && isFullGlass(
                    level,
                    pos.relative(side)
                );

                if (!hidden) {
                    faces.add(
                        pos,
                        box,
                        side
                    );
                }
            }
        }
    }

    private static boolean isFullGlass(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);

        return VeilScan.isGlass(state) && Block.isShapeFullBlock(
            state.getShape(
                level,
                pos
            )
        );
    }

    private static void prepare(LevelTerrainRenderContext context) {
        transform = null;

        CameraRenderState camera = context.levelState().cameraRenderState;

        boolean isSeen = glass != null && VEILS.values().stream().anyMatch(
            faces -> camera.cullFrustum.isVisible(faces.bounds())
        );

        if (!isSeen) {
            return;
        }

        RenderTarget main = client().gameRenderer.mainRenderTarget();

        if (view == null) {
            view = new VeilView(
                main.width,
                main.height
            );
        }

        view.fit(
            main.width,
            main.height
        );

        Matrix4f modelView = new Matrix4f(camera.viewRotationMatrix).scale(CAMERA_PULL).translate(
            (float) (origin.getX() - camera.pos.x),
            (float) (origin.getY() - camera.pos.y),
            (float) (origin.getZ() - camera.pos.z)
        );

        transform = RenderSystem.getDynamicUniforms().writeTransform(modelView);

        view.prepare(
            camera,
            transform,
            glass,
            VEILS
        );
    }

    private static Minecraft client() {
        return Minecraft.getInstance();
    }
}
