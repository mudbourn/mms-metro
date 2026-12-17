package info.mudbourn.mmsmetro.client.render;

import info.mudbourn.mmsmetro.veil.VeilColumn;
import io.netty.buffer.Unpooled;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.dimension.DimensionType;
import org.jetbrains.annotations.Nullable;

final class SnapshotColumn {

    private static final int FULL_LIGHT = 15;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private static final BlockState FLOOR = Blocks.STONE.defaultBlockState();

    private final int minY;

    private final int openSky;

    private final LevelChunkSection[] sections;

    private final DataLayer[] skyLight;

    private final DataLayer[] blockLight;

    SnapshotColumn(DimensionType type) {
        this.minY = type.minY();

        this.openSky = type.hasSkyLight() ? FULL_LIGHT : 0;

        this.sections = new LevelChunkSection[type.height() >> SectionPos.SECTION_BITS];

        this.skyLight = new DataLayer[this.sections.length];

        this.blockLight = new DataLayer[this.sections.length];
    }

    static SnapshotColumn read(DimensionType type, PalettedContainerFactory factory, byte[] data) {
        SnapshotColumn column = new SnapshotColumn(type);

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));

        for (int index = 0; index < column.sections.length; index++) {
            int flags = buf.readByte();

            if ((flags & VeilColumn.BLOCKS) != 0) {
                LevelChunkSection section = new LevelChunkSection(factory);

                section.read(buf);

                column.sections[index] = section;
            }

            if ((flags & VeilColumn.SKY_LIGHT) != 0) {
                column.skyLight[index] = readLight(buf);
            }

            if ((flags & VeilColumn.BLOCK_LIGHT) != 0) {
                column.blockLight[index] = readLight(buf);
            }
        }

        return column;
    }

    int sectionCount() {
        return this.sections.length;
    }

    boolean isEmpty(int index) {
        return this.sections[index] == null;
    }

    BlockState block(int x, int y, int z) {
        if (y < this.minY) {
            return FLOOR;
        }

        int index = this.indexOf(y);

        if (index >= this.sections.length || this.sections[index] == null) {
            return AIR;
        }

        return this.sections[index].getBlockState(
            x & SectionPos.SECTION_MASK,
            y & SectionPos.SECTION_MASK,
            z & SectionPos.SECTION_MASK
        );
    }

    int light(LightLayer layer, int x, int y, int z) {
        boolean sky = layer == LightLayer.SKY;

        int index = this.indexOf(y);

        if (index < 0) {
            return 0;
        }

        DataLayer[] layers = sky ? this.skyLight : this.blockLight;

        if (index >= layers.length || layers[index] == null) {
            return sky ? this.openSky : 0;
        }

        return layers[index].get(
            x & SectionPos.SECTION_MASK,
            y & SectionPos.SECTION_MASK,
            z & SectionPos.SECTION_MASK
        );
    }

    @Nullable
    Holder<Biome> biome(int x, int y, int z) {
        int wanted = this.indexOf(y);

        LevelChunkSection nearest = null;

        int distance = Integer.MAX_VALUE;

        for (int index = 0; index < this.sections.length; index++) {
            if (this.sections[index] != null && Math.abs(index - wanted) < distance) {
                nearest = this.sections[index];

                distance = Math.abs(index - wanted);
            }
        }

        if (nearest == null) {
            return null;
        }

        return nearest.getNoiseBiome(
            QuartPos.fromBlock(x) & 3,
            QuartPos.fromBlock(y) & 3,
            QuartPos.fromBlock(z) & 3
        );
    }

    private int indexOf(int y) {
        return y - this.minY >> SectionPos.SECTION_BITS;
    }

    private static DataLayer readLight(FriendlyByteBuf buf) {
        byte[] bytes = new byte[DataLayer.SIZE];

        buf.readBytes(bytes);

        return new DataLayer(bytes);
    }
}
