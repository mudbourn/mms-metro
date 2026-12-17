package info.mudbourn.mmsmetro.client.render;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.registry.ModBlocks;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

public final class VeilScan {

    private static final TagKey<Block> GLASS = TagKey.create(
        Registries.BLOCK,
        Identifier.fromNamespaceAndPath(
            MmsMetro.MOD_ID,
            "veil_glass"
        )
    );

    private static final int GLASS_REACH = 2;

    private static final LongOpenHashSet VEIL_SECTIONS = new LongOpenHashSet();

    private static ClientLevel level;

    private static boolean stale;

    private VeilScan() {
    }

    static void register() {
        ClientChunkEvents.CHUNK_LOAD.register(VeilScan::chunkLoaded);

        ClientChunkEvents.CHUNK_UNLOAD.register(VeilScan::chunkUnloaded);
    }

    static boolean isVeil(BlockState state) {
        return state.is(ModBlocks.SPECTRAL_VEIL);
    }

    static boolean isGlass(BlockState state) {
        return state.is(GLASS);
    }

    static boolean takeStale(ClientLevel current) {
        adopt(current);

        boolean wasStale = stale;

        stale = false;

        return wasStale;
    }

    public static void blockChanged(ClientLevel changed, BlockPos pos, BlockState oldState, BlockState newState) {
        adopt(changed);

        if (isVeil(newState)) {
            VEIL_SECTIONS.add(SectionPos.asLong(pos));
        }

        boolean uncovers = oldState.isSolidRender() != newState.isSolidRender() && touchesVeil(pos);

        if (matters(oldState) || matters(newState) || uncovers) {
            stale = true;
        }
    }

    private static boolean touchesVeil(BlockPos pos) {
        if (VEIL_SECTIONS.isEmpty()) {
            return false;
        }

        for (Direction side : Direction.values()) {
            if (isVeil(level.getBlockState(pos.relative(side)))) {
                return true;
            }
        }

        return false;
    }

    static void forEachVeil(BiConsumer<BlockPos, BlockState> action) {
        LongIterator sections = VEIL_SECTIONS.iterator();

        while (sections.hasNext()) {
            forEachIn(
                sections.nextLong(),
                VeilScan::isVeil,
                action
            );
        }
    }

    static void forEachNearbyGlass(BiConsumer<BlockPos, BlockState> action) {
        LongOpenHashSet nearby = new LongOpenHashSet();

        LongIterator sections = VEIL_SECTIONS.iterator();

        while (sections.hasNext()) {
            addNeighbours(
                nearby,
                sections.nextLong()
            );
        }

        LongIterator glassSections = nearby.iterator();

        while (glassSections.hasNext()) {
            forEachIn(
                glassSections.nextLong(),
                VeilScan::isGlass,
                action
            );
        }
    }

    private static void addNeighbours(LongOpenHashSet nearby, long section) {
        for (int x = -GLASS_REACH; x <= GLASS_REACH; x++) {
            for (int y = -GLASS_REACH; y <= GLASS_REACH; y++) {
                for (int z = -GLASS_REACH; z <= GLASS_REACH; z++) {
                    nearby.add(
                        SectionPos.offset(
                            section,
                            x,
                            y,
                            z
                        )
                    );
                }
            }
        }
    }

    private static void forEachIn(long key, Predicate<BlockState> filter, BiConsumer<BlockPos, BlockState> action) {
        LevelChunkSection section = sectionAt(key);

        if (section == null || section.hasOnlyAir() || !section.maybeHas(filter)) {
            return;
        }

        int baseX = SectionPos.sectionToBlockCoord(SectionPos.x(key));

        int baseY = SectionPos.sectionToBlockCoord(SectionPos.y(key));

        int baseZ = SectionPos.sectionToBlockCoord(SectionPos.z(key));

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int index = 0; index < SectionPos.SECTION_BLOCK_COUNT; index++) {
            int x = index & SectionPos.SECTION_MASK;

            int z = index >> SectionPos.SECTION_BITS & SectionPos.SECTION_MASK;

            int y = index >> SectionPos.SECTION_BITS * 2;

            BlockState state = section.getBlockState(
                x,
                y,
                z
            );

            if (filter.test(state)) {
                pos.set(
                    baseX + x,
                    baseY + y,
                    baseZ + z
                );

                action.accept(
                    pos,
                    state
                );
            }
        }
    }

    private static LevelChunkSection sectionAt(long key) {
        LevelChunk chunk = level.getChunkSource().getChunk(
            SectionPos.x(key),
            SectionPos.z(key),
            ChunkStatus.FULL,
            false
        );

        int index = level.getSectionIndexFromSectionY(SectionPos.y(key));

        if (chunk == null || index < 0 || index >= level.getSectionsCount()) {
            return null;
        }

        return chunk.getSection(index);
    }

    private static void chunkLoaded(ClientLevel loaded, LevelChunk chunk) {
        adopt(loaded);

        forgetColumn(chunk);

        for (int index = 0; index < loaded.getSectionsCount(); index++) {
            LevelChunkSection section = chunk.getSection(index);

            if (section.hasOnlyAir()) {
                continue;
            }

            if (section.maybeHas(VeilScan::isVeil)) {
                VEIL_SECTIONS.add(
                    keyOf(
                        chunk,
                        index
                    )
                );
            }

            if (section.maybeHas(VeilScan::matters)) {
                stale = true;
            }
        }
    }

    private static void chunkUnloaded(ClientLevel unloaded, LevelChunk chunk) {
        if (unloaded == level) {
            forgetColumn(chunk);
        }
    }

    private static void forgetColumn(LevelChunk chunk) {
        for (int index = 0; index < level.getSectionsCount(); index++) {
            long key = keyOf(
                chunk,
                index
            );

            if (VEIL_SECTIONS.remove(key)) {
                stale = true;
            }
        }
    }

    private static long keyOf(LevelChunk chunk, int index) {
        return SectionPos.asLong(
            chunk.getPos().x(),
            level.getSectionYFromSectionIndex(index),
            chunk.getPos().z()
        );
    }

    private static boolean matters(BlockState state) {
        return isVeil(state) || isGlass(state);
    }

    private static void adopt(ClientLevel current) {
        if (level == current) {
            return;
        }

        level = current;

        VEIL_SECTIONS.clear();

        stale = true;
    }
}
