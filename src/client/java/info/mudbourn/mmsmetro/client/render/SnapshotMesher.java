package info.mudbourn.mmsmetro.client.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.block.BlockModelLighter;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.FluidStateModelSet;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.util.CommonColors;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

record SnapshotMesher(
    boolean ambientOcclusion,
    int biomeBlend,
    BlockStateModelSet blockModels,
    FluidStateModelSet fluidModels,
    BlockColors colors
) {

    private static final int INITIAL_BYTES = 262144;

    private static final int CENTER = 8;

    private static final int CORNERS = 4;

    private static final int DIMMEST_LIGHT = 1;

    static SnapshotMesher current() {
        Minecraft client = Minecraft.getInstance();

        return new SnapshotMesher(
            client.options.ambientOcclusion().get(),
            client.options.biomeBlendRadius().get(),
            client.getModelManager().getBlockStateModelSet(),
            client.getModelManager().getFluidStateModelSet(),
            client.getBlockColors()
        );
    }

    Result build(SnapshotRegion region, ChunkPos origin, int eyeY) {
        Layer solid = new Layer();

        Layer translucent = new Layer();

        BlockModelLighter.enableCaching();

        try {
            if (region.isWhole()) {
                this.fill(
                    region,
                    origin,
                    solid,
                    translucent
                );
            }

            return new Result(
                solid,
                solid.builder.build(),
                translucent,
                translucent.builder.build(),
                bounds(
                    region,
                    solid,
                    translucent
                ),
                region.centerColumn().biome(
                    CENTER,
                    eyeY,
                    CENTER
                )
            );
        } catch (RuntimeException exception) {
            solid.close();

            translucent.close();

            throw exception;
        } finally {
            BlockModelLighter.clearCache();
        }
    }

    private void fill(SnapshotRegion region, ChunkPos origin, Layer solid, Layer translucent) {
        ModelBlockRenderer blocks = new ModelBlockRenderer(
            this.ambientOcclusion,
            true,
            this.colors
        );

        FluidRenderer fluids = new FluidRenderer(this.fluidModels);

        ChunkPos center = region.center();

        int originX = origin.getMinBlockX();

        int originZ = origin.getMinBlockZ();

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int index = 0; index < region.centerColumn().sectionCount(); index++) {
            if (region.centerColumn().isEmpty(index)) {
                continue;
            }

            int baseY = region.getMinY() + SectionPos.sectionToBlockCoord(index);

            solid.moveTo(
                center.getMinBlockX() - originX,
                baseY,
                center.getMinBlockZ() - originZ
            );

            translucent.moveTo(
                center.getMinBlockX() - originX,
                baseY,
                center.getMinBlockZ() - originZ
            );

            for (int cell = 0; cell < SectionPos.SECTION_BLOCK_COUNT; cell++) {
                pos.set(
                    center.getMinBlockX() + (cell & SectionPos.SECTION_MASK),
                    baseY + (cell >> SectionPos.SECTION_BITS * 2),
                    center.getMinBlockZ() + (cell >> SectionPos.SECTION_BITS & SectionPos.SECTION_MASK)
                );

                BlockState state = region.getBlockState(pos);

                this.closeCaves(
                    region,
                    pos,
                    origin,
                    solid
                );

                if (state.isAir() || isHidden(region, pos)) {
                    continue;
                }

                FluidState fluid = state.getFluidState();

                if (!fluid.isEmpty()) {
                    fluids.tesselate(
                        region,
                        pos,
                        layer -> layer == ChunkSectionLayer.TRANSLUCENT ? translucent : solid,
                        state,
                        fluid
                    );
                }

                if (state.getRenderShape() != RenderShape.MODEL) {
                    continue;
                }

                blocks.tesselateBlock(
                    (x, y, z, quad, instance) -> {
                        boolean clear = !state.isSolidRender() || quad.materialInfo().layer() == ChunkSectionLayer.TRANSLUCENT;

                        (clear ? translucent : solid).builder.putBlockBakedQuad(
                            x,
                            y,
                            z,
                            quad,
                            instance
                        );
                    },
                    pos.getX() - originX,
                    pos.getY(),
                    pos.getZ() - originZ,
                    region,
                    pos,
                    state,
                    this.blockModels.get(state),
                    state.getSeed(pos)
                );
            }
        }
    }

    private void closeCaves(SnapshotRegion region, BlockPos pos, ChunkPos origin, Layer solid) {
        if (region.getBrightness(LightLayer.SKY, pos) > DIMMEST_LIGHT || !region.isOpen(pos)) {
            return;
        }

        for (Direction side : Direction.values()) {
            BlockPos beyond = pos.relative(side);

            if (!region.isOpen(beyond) && !region.getBlockState(beyond).isSolidRender()) {
                this.putDarkFace(
                    beyond.offset(
                        -origin.getMinBlockX(),
                        0,
                        -origin.getMinBlockZ()
                    ),
                    side.getOpposite(),
                    solid
                );
            }
        }
    }

    private void putDarkFace(BlockPos cell, Direction side, Layer solid) {
        TextureAtlasSprite sprite = this.blockModels.getParticleMaterial(Blocks.STONE.defaultBlockState()).sprite();

        FaceInfo face = FaceInfo.fromFacing(side);

        for (int corner = 0; corner < CORNERS; corner++) {
            FaceInfo.VertexInfo vertex = face.getVertexInfo(corner);

            solid.builder.addVertex(
                cell.getX() + extent(vertex.xFace()),
                cell.getY() + extent(vertex.yFace()),
                cell.getZ() + extent(vertex.zFace()),
                CommonColors.BLACK,
                sprite.getU0(),
                sprite.getV0(),
                OverlayTexture.NO_OVERLAY,
                0,
                side.getStepX(),
                side.getStepY(),
                side.getStepZ()
            );
        }
    }

    private static float extent(FaceInfo.Extent extent) {
        return extent.select(
            0.0F,
            0.0F,
            0.0F,
            1.0F,
            1.0F,
            1.0F
        );
    }

    private static boolean isHidden(SnapshotRegion region, BlockPos pos) {
        if (region.isOpen(pos)) {
            return false;
        }

        for (Direction side : Direction.values()) {
            if (region.isOpen(pos.relative(side))) {
                return false;
            }
        }

        return true;
    }

    private static AABB bounds(SnapshotRegion region, Layer solid, Layer translucent) {
        ChunkPos center = region.center();

        return new AABB(
            center.getMinBlockX(),
            Math.min(solid.bottom, translucent.bottom),
            center.getMinBlockZ(),
            center.getMaxBlockX() + 1,
            Math.max(solid.top, translucent.top),
            center.getMaxBlockZ() + 1
        ).inflate(1.0);
    }

    record Result(
        @Nullable Layer solidLayer,
        @Nullable MeshData solid,
        @Nullable Layer translucentLayer,
        @Nullable MeshData translucent,
        AABB bounds,
        @Nullable Holder<Biome> biome
    ) implements AutoCloseable {

        static final Result EMPTY = new Result(
            null,
            null,
            null,
            null,
            new AABB(BlockPos.ZERO),
            null
        );

        @Override
        public void close() {
            closeMesh(this.solid);

            closeMesh(this.translucent);

            closeLayer(this.solidLayer);

            closeLayer(this.translucentLayer);
        }

        private static void closeMesh(@Nullable MeshData mesh) {
            if (mesh != null) {
                mesh.close();
            }
        }

        private static void closeLayer(@Nullable Layer layer) {
            if (layer != null) {
                layer.close();
            }
        }
    }

    static final class Layer implements VertexConsumer, AutoCloseable {

        private final ByteBufferBuilder bytes = new ByteBufferBuilder(INITIAL_BYTES);

        private final BufferBuilder builder = new BufferBuilder(
            this.bytes,
            PrimitiveTopology.QUADS,
            DefaultVertexFormat.BLOCK
        );

        private int offsetX;

        private int offsetY;

        private int offsetZ;

        private int bottom = Integer.MAX_VALUE;

        private int top = Integer.MIN_VALUE;

        private void moveTo(int x, int y, int z) {
            this.offsetX = x;

            this.offsetY = y;

            this.offsetZ = z;

            this.bottom = Math.min(
                this.bottom,
                y
            );

            this.top = Math.max(
                this.top,
                y + SectionPos.SECTION_SIZE
            );
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this.builder.addVertex(
                x + this.offsetX,
                y + this.offsetY,
                z + this.offsetZ
            );
        }

        @Override
        public void addVertex(
            float x,
            float y,
            float z,
            int color,
            float u,
            float v,
            int overlay,
            int light,
            float normalX,
            float normalY,
            float normalZ
        ) {
            this.builder.addVertex(
                x + this.offsetX,
                y + this.offsetY,
                z + this.offsetZ,
                color,
                u,
                v,
                overlay,
                light,
                normalX,
                normalY,
                normalZ
            );
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this.builder.setColor(
                red,
                green,
                blue,
                alpha
            );
        }

        @Override
        public VertexConsumer setColor(int color) {
            return this.builder.setColor(color);
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this.builder.setUv(
                u,
                v
            );
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this.builder.setUv1(
                u,
                v
            );
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this.builder.setUv2(
                u,
                v
            );
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this.builder.setUv3(
                u,
                v
            );
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this.builder.setNormal(
                x,
                y,
                z
            );
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this.builder.setLineWidth(width);
        }

        @Override
        public void close() {
            this.bytes.close();
        }
    }
}
