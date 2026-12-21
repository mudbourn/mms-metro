package info.mudbourn.mmsmetro.client.render;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;

final class SnapshotRegion implements BlockAndTintGetter {

    static final int REACH = 1;

    private static final int WIDTH = REACH * 2 + 1;

    private final DimensionType type;

    private final ChunkPos center;

    private final SnapshotColumn[] columns;

    private final int blend;

    private final boolean whole;

    SnapshotRegion(
        DimensionType type,
        ChunkPos center,
        SnapshotColumn[] columns,
        int blend,
        boolean whole
    ) {
        this.type = type;

        this.center = center;

        this.columns = columns;

        this.blend = blend;

        this.whole = whole;
    }

    boolean isWhole() {
        return this.whole;
    }

    ChunkPos center() {
        return this.center;
    }

    SnapshotColumn centerColumn() {
        return this.columns[this.columns.length / 2];
    }

    boolean isOpen(BlockPos pos) {
        BlockState state = this.getBlockState(pos);

        if (state.isSolidRender()) {
            return false;
        }

        return !this.type.hasSkyLight()
            || this.isLitFromAbove(pos)
            || this.getBlockState(pos.atY(this.getMinY())).isAir();
    }

    private boolean isLitFromAbove(BlockPos pos) {
        BlockPos.MutableBlockPos above = pos.mutable();

        while (this.getBrightness(LightLayer.SKY, above) == 0) {
            if (this.getFluidState(above).isEmpty()) {
                return false;
            }

            above.move(Direction.UP);
        }

        return true;
    }

    static int slot(int offsetX, int offsetZ) {
        return offsetX + REACH + (offsetZ + REACH) * WIDTH;
    }

    static int slots() {
        return WIDTH * WIDTH;
    }

    @Override
    public CardinalLighting cardinalLighting() {
        return this.type.cardinalLightType().get();
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return LevelLightEngine.EMPTY;
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        return this.column(pos.getX(), pos.getZ()).light(
            layer,
            pos.getX(),
            pos.getY(),
            pos.getZ()
        );
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        int count = 0;

        int red = 0;

        int green = 0;

        int blue = 0;

        for (int x = pos.getX() - this.blend; x <= pos.getX() + this.blend; x++) {
            for (int z = pos.getZ() - this.blend; z <= pos.getZ() + this.blend; z++) {
                Holder<Biome> biome = this.column(x, z).biome(
                    x,
                    pos.getY(),
                    z
                );

                if (biome == null) {
                    continue;
                }

                int color = resolver.getColor(
                    biome.value(),
                    x,
                    z
                );

                count++;

                red += ARGB.red(color);

                green += ARGB.green(color);

                blue += ARGB.blue(color);
            }
        }

        if (count == 0) {
            return -1;
        }

        return ARGB.color(
            red / count,
            green / count,
            blue / count
        );
    }

    @Override
    @Nullable
    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return this.column(pos.getX(), pos.getZ()).block(
            pos.getX(),
            pos.getY(),
            pos.getZ()
        );
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return this.getBlockState(pos).getFluidState();
    }

    @Override
    public int getHeight() {
        return this.type.height();
    }

    @Override
    public int getMinY() {
        return this.type.minY();
    }

    private SnapshotColumn column(int x, int z) {
        return this.columns[slot(
            SectionPos.blockToSectionCoord(x) - this.center.x(),
            SectionPos.blockToSectionCoord(z) - this.center.z()
        )];
    }
}
