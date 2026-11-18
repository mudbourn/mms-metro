package info.mudbourn.mmsmetro.station;

import com.mojang.serialization.Codec;
import info.mudbourn.mmsmetro.block.entity.StationBlockEntity;
import info.mudbourn.mmsmetro.train.ConsistManager;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// A saved index of every station block each world has loaded, with its line id, so a line can be found by its id alone even where its chunks are unloaded.
public final class StationIndex extends SavedData {

    private static final Codec<StationIndex> CODEC = CompoundTag.CODEC.xmap(StationIndex::fromNbt, StationIndex::toNbt);

    private static final SavedDataType<StationIndex> TYPE = new SavedDataType<>(
        Identifier.withDefaultNamespace("mms_metro_stations"),
        StationIndex::new,
        CODEC,
        DataFixTypes.SAVED_DATA_COMMAND_STORAGE
    );

    private final Map<BlockPos, String> lines = new LinkedHashMap<>();

    public static void init() {
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register(StationIndex::record);
        ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register(StationIndex::record);
    }

    private static StationIndex of(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(TYPE);
    }

    // Records a station block's current line id as it loads or unloads.
    private static void record(BlockEntity blockEntity, ServerLevel world) {
        if (blockEntity instanceof StationBlockEntity station) {
            of(world).put(station.getBlockPos().immutable(), ConsistManager.lineId(station.getLineName()));
        }
    }

    private void put(BlockPos pos, String lineId) {
        if (!lineId.equals(this.lines.put(pos, lineId))) {
            setDirty();
        }
    }

    private void forget(BlockPos pos) {
        if (this.lines.remove(pos) != null) {
            setDirty();
        }
    }

    // Positions of the station blocks whose line id matches, loading the chunks of matching unloaded ones and dropping entries whose block is gone.
    public static List<BlockPos> stationsOnLine(ServerLevel world, String lineId) {
        StationIndex index = of(world);
        List<BlockPos> out = new ArrayList<>();
        for (Map.Entry<BlockPos, String> entry : new ArrayList<>(index.lines.entrySet())) {
            BlockPos pos = entry.getKey();
            ChunkPos chunk = ChunkPos.containing(pos);
            boolean loaded = world.getChunkSource().hasChunk(chunk.x(), chunk.z());
            if (!loaded && !entry.getValue().equalsIgnoreCase(lineId)) {
                continue;
            }
            if (!(world.getBlockEntity(pos) instanceof StationBlockEntity station)) {
                index.forget(pos);
                continue;
            }
            String live = ConsistManager.lineId(station.getLineName());
            index.put(pos, live);
            if (live.equalsIgnoreCase(lineId)) {
                out.add(pos);
            }
        }
        return out;
    }

    // Every line id with a known station block in the world, for command autocomplete.
    public static Set<String> lineIds(ServerLevel world) {
        Set<String> ids = new LinkedHashSet<>();
        for (String id : of(world).lines.values()) {
            if (!id.isEmpty()) {
                ids.add(id);
            }
        }
        return ids;
    }

    private CompoundTag toNbt() {
        ListTag list = new ListTag();
        for (Map.Entry<BlockPos, String> entry : this.lines.entrySet()) {
            CompoundTag station = new CompoundTag();
            station.putLong("Pos", entry.getKey().asLong());
            station.putString("Line", entry.getValue());
            list.add(station);
        }
        CompoundTag nbt = new CompoundTag();
        nbt.put("Stations", list);
        return nbt;
    }

    private static StationIndex fromNbt(CompoundTag nbt) {
        StationIndex index = new StationIndex();
        ListTag list = nbt.getListOrEmpty("Stations");
        for (int i = 0; i < list.size(); i++) {
            CompoundTag station = list.getCompoundOrEmpty(i);
            index.lines.put(BlockPos.of(station.getLongOr("Pos", 0L)), station.getStringOr("Line", ""));
        }
        return index;
    }
}
