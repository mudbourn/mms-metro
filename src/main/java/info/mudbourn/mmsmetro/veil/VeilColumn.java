package info.mudbourn.mmsmetro.veil;

import io.netty.buffer.Unpooled;
import java.util.Arrays;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import org.jetbrains.annotations.Nullable;

public final class VeilColumn {

    public static final int BLOCKS = 1;

    public static final int SKY_LIGHT = 2;

    public static final int BLOCK_LIGHT = 4;

    private static final int SIZE = 16;

    private static final int LAYER = SIZE * SIZE;

    private static final int FULL_LIGHT = 15;

    private static final BlockState FILLER = Blocks.STONE.defaultBlockState();

    private final ServerLevel level;

    private final boolean skyLit;

    private final LevelChunkSection[] sections;

    private final DataLayer[] blockLight;

    private final DataLayer[] skyLight;

    private VeilColumn(ServerLevel level) {
        this.level = level;

        this.skyLit = level.dimensionType().hasSkyLight();

        this.sections = new LevelChunkSection[level.getSectionsCount()];

        this.blockLight = new DataLayer[this.sections.length];

        this.skyLight = new DataLayer[this.sections.length + 1];
    }

    static VeilColumn copyOf(ServerLevel level, LevelChunk chunk) {
        VeilColumn column = new VeilColumn(level);

        for (int index = 0; index < column.skyLight.length; index++) {
            SectionPos pos = SectionPos.of(
                chunk.getPos(),
                level.getSectionYFromSectionIndex(index)
            );

            if (index < column.sections.length) {
                column.sections[index] = chunk.getSection(index).copy();

                column.blockLight[index] = light(
                    level,
                    LightLayer.BLOCK,
                    pos
                );
            }

            column.skyLight[index] = light(
                level,
                LightLayer.SKY,
                pos
            );
        }

        return column;
    }

    @Nullable
    static VeilColumn saved(ServerLevel level, @Nullable SerializableChunkData data) {
        if (data == null || data.chunkStatus() != ChunkStatus.FULL) {
            return null;
        }

        VeilColumn column = new VeilColumn(level);

        for (SerializableChunkData.SectionData section : data.sectionData()) {
            int index = level.getSectionIndexFromSectionY(section.y());

            if (index >= 0 && index < column.sections.length) {
                column.sections[index] = section.chunkSection();

                column.blockLight[index] = section.blockLight();
            }

            if (data.lightCorrect() && index >= 0 && index < column.skyLight.length) {
                column.skyLight[index] = section.skyLight();
            }
        }

        return column;
    }

    byte[] encode() {
        this.resolveSkyLight();

        boolean[] open = this.openCells();

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

        for (int index = 0; index < this.sections.length; index++) {
            LevelChunkSection section = this.sealed(
                index,
                open
            );

            boolean sky = this.skyLit && !this.skyLight[index].isDefinitelyFilledWith(FULL_LIGHT);

            DataLayer block = this.blockLight[index];

            boolean lit = block != null && !block.isEmpty();

            buf.writeByte((section == null ? 0 : BLOCKS) | (sky ? SKY_LIGHT : 0) | (lit ? BLOCK_LIGHT : 0));

            if (section != null) {
                section.write(buf);
            }

            if (sky) {
                buf.writeBytes(this.skyLight[index].getData());
            }

            if (lit) {
                buf.writeBytes(block.getData());
            }
        }

        byte[] bytes = new byte[buf.readableBytes()];

        buf.readBytes(bytes);

        return bytes;
    }

    @Nullable
    private static DataLayer light(ServerLevel level, LightLayer layer, SectionPos pos) {
        DataLayer data = level.getLightEngine().getLayerListener(layer).getDataLayerData(pos);

        return data == null ? null : data.copy();
    }

    private void resolveSkyLight() {
        DataLayer above = new DataLayer(FULL_LIGHT);

        for (int index = this.skyLight.length - 1; index >= 0; index--) {
            if (this.skyLight[index] == null) {
                this.skyLight[index] = above;
            } else {
                above = spreadDown(this.skyLight[index]);
            }
        }
    }

    private static DataLayer spreadDown(DataLayer layer) {
        if (layer.isDefinitelyHomogenous()) {
            return layer;
        }

        byte[] data = new byte[DataLayer.SIZE];

        for (int y = 0; y < SIZE; y++) {
            System.arraycopy(
                layer.getData(),
                0,
                data,
                y * DataLayer.LAYER_SIZE,
                DataLayer.LAYER_SIZE
            );
        }

        return new DataLayer(data);
    }

    private boolean[] openCells() {
        boolean[] open = new boolean[this.sections.length * SIZE * LAYER];

        for (int index = 0; index < this.sections.length; index++) {
            int start = index * SIZE * LAYER;

            DataLayer sky = this.skyLight[index];

            if (this.isEmpty(index) && (!this.skyLit || sky.isDefinitelyFilledWith(FULL_LIGHT))) {
                Arrays.fill(
                    open,
                    start,
                    start + SIZE * LAYER,
                    true
                );

                continue;
            }

            for (int cell = 0; cell < SIZE * LAYER; cell++) {
                int x = cell & 15;

                int y = cell >> 8;

                int z = cell >> 4 & 15;

                BlockState state = this.state(
                    index,
                    x,
                    y,
                    z
                );

                boolean reached = !this.skyLit || sky.get(x, y, z) > 0 || state.getFluidState().is(FluidTags.WATER);

                open[start + cell] = reached && !state.isSolidRender();
            }
        }

        return open;
    }

    @Nullable
    private LevelChunkSection sealed(int index, boolean[] open) {
        int start = index * SIZE * LAYER;

        PalettedContainer<BlockState> states = this.level.palettedContainerFactory().createForBlockStates();

        boolean blocks = false;

        for (int cell = 0; cell < SIZE * LAYER; cell++) {
            int x = cell & 15;

            int y = cell >> 8;

            int z = cell >> 4 & 15;

            BlockState state = this.state(
                index,
                x,
                y,
                z
            );

            boolean kept = open[start + cell] || !state.isAir() && touchesOpen(
                open,
                start + cell
            );

            BlockState shown = kept ? state : FILLER;

            if (!shown.isAir()) {
                blocks = true;

                states.getAndSetUnchecked(
                    x,
                    y,
                    z,
                    shown
                );
            }
        }

        if (!blocks) {
            return null;
        }

        LevelChunkSection source = this.sections[index];

        return new LevelChunkSection(
            states,
            source == null ? this.level.palettedContainerFactory().createForBiomes() : source.getBiomes()
        );
    }

    private static boolean touchesOpen(boolean[] open, int cell) {
        int x = cell & 15;

        int z = cell >> 4 & 15;

        return x == 0
            || x == 15
            || z == 0
            || z == 15
            || open[cell - 1]
            || open[cell + 1]
            || open[cell - SIZE]
            || open[cell + SIZE]
            || cell >= LAYER && open[cell - LAYER]
            || cell + LAYER >= open.length
            || open[cell + LAYER];
    }

    private boolean isEmpty(int index) {
        return this.sections[index] == null || this.sections[index].hasOnlyAir();
    }

    private BlockState state(int index, int x, int y, int z) {
        return this.sections[index] == null
            ? Blocks.AIR.defaultBlockState()
            : this.sections[index].getBlockState(
                x,
                y,
                z
            );
    }
}
