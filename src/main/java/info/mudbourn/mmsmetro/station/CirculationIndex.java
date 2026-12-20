package info.mudbourn.mmsmetro.station;

import com.mojang.serialization.Codec;
import info.mudbourn.mmsmetro.block.entity.CirculationBlockEntity;
import info.mudbourn.mmsmetro.registry.ModBlocks;
import info.mudbourn.mmsmetro.train.Dispatcher;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jetbrains.annotations.Nullable;

// A saved index of one world's circulation blocks by name, so a command finds them where their chunks are unloaded.
public final class CirculationIndex extends SavedData {

    // Longest name a block may have.
    public static final int MAX_NAME = 32;

    private static final Codec<CirculationIndex> CODEC = CompoundTag.CODEC.xmap(CirculationIndex::fromNbt, CirculationIndex::toNbt);

    // Saved state types per dimension, since every dimension shares the overworld's state manager.
    private static final Map<ResourceKey<Level>, SavedDataType<CirculationIndex>> TYPES = new HashMap<>();

    // What the index keeps of one block.
    private record Entry(String name, @Nullable UUID owner) {
    }

    private final Map<BlockPos, Entry> depots = new LinkedHashMap<>();

    public static void init() {
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register(CirculationIndex::onLoad);
        ServerLifecycleEvents.SERVER_STARTED.register(CirculationIndex::wakeAll);
    }

    private static CirculationIndex of(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(TYPES.computeIfAbsent(world.dimension(), key -> new SavedDataType<>(
            Identifier.withDefaultNamespace("mms_metro_depots_" + key.identifier().toDebugFileName()),
            CirculationIndex::new,
            CODEC,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE
        )));
    }

    // Records a loaded block, naming one that has no name yet.
    private static void onLoad(BlockEntity blockEntity, ServerLevel world) {
        if (!(blockEntity instanceof CirculationBlockEntity depot)) {
            return;
        }
        if (depot.depotName().isEmpty()) {
            depot.setDepotName(freeName(world));
        } else {
            record(depot, world);
        }
    }

    // Lets every block release the trains that went missing while the server was down.
    private static void wakeAll(MinecraftServer server) {
        for (ServerLevel world : server.getAllLevels()) {
            for (BlockPos pos : of(world).depots.keySet()) {
                Dispatcher.wake(world, pos);
            }
        }
    }

    // The recorded blocks, dropping any that a command removed without telling the index.
    private static Map<BlockPos, Entry> present(ServerLevel world) {
        Map<BlockPos, Entry> depots = of(world).depots;
        for (BlockPos pos : List.copyOf(depots.keySet())) {
            LevelChunk chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk != null && !chunk.getBlockState(pos).is(ModBlocks.CIRCULATION)) {
                forget(world, pos);
            }
        }
        return depots;
    }

    // Records a block's current name and owner.
    public static void record(CirculationBlockEntity depot, ServerLevel world) {
        CirculationIndex index = of(world);
        Entry entry = new Entry(depot.depotName(), depot.owner());
        if (!entry.equals(index.depots.put(depot.getBlockPos().immutable(), entry))) {
            index.setDirty();
        }
    }

    // Drops a removed block and lets go of its line.
    public static void forget(ServerLevel world, BlockPos pos) {
        Dispatcher.close(world, pos);
        CirculationIndex index = of(world);
        if (index.depots.remove(pos) != null) {
            index.setDirty();
        }
    }

    // True when a name is not blank and no block but the one at a position uses it.
    public static boolean isFree(ServerLevel world, String name, @Nullable BlockPos self) {
        BlockPos holder = find(world, name);
        return !name.isBlank() && (holder == null || holder.equals(self));
    }

    // The first unused "Depot n" name.
    public static String freeName(ServerLevel world) {
        int number = 1;
        while (!isFree(world, "Depot " + number, null)) {
            number++;
        }
        return "Depot " + number;
    }

    // The position of the block with a name, ignoring case, or null.
    @Nullable
    public static BlockPos find(ServerLevel world, String name) {
        for (Map.Entry<BlockPos, Entry> depot : present(world).entrySet()) {
            if (depot.getValue().name().equalsIgnoreCase(name)) {
                return depot.getKey();
            }
        }
        return null;
    }

    public static List<BlockPos> near(ServerLevel world, BlockPos center, int reach) {
        List<BlockPos> near = new ArrayList<>();
        for (BlockPos pos : present(world).keySet()) {
            if (pos.distChessboard(center) <= reach) {
                near.add(pos);
            }
        }

        near.sort(Comparator.comparingDouble(pos -> pos.distSqr(center)));

        return near;
    }

    public static boolean contains(ServerLevel world, BlockPos pos) {
        return of(world).depots.containsKey(pos);
    }

    public static String name(ServerLevel world, BlockPos pos) {
        Entry entry = of(world).depots.get(pos);

        return entry == null ? "" : entry.name();
    }

    @Nullable
    public static UUID owner(ServerLevel world, BlockPos pos) {
        Entry entry = of(world).depots.get(pos);
        return entry == null ? null : entry.owner();
    }

    // The names of the blocks whose owner passes a test.
    public static List<String> names(ServerLevel world, Predicate<UUID> owner) {
        List<String> names = new ArrayList<>();
        for (Entry entry : present(world).values()) {
            if (owner.test(entry.owner())) {
                names.add(entry.name());
            }
        }
        return names;
    }

    private CompoundTag toNbt() {
        ListTag list = new ListTag();
        for (Map.Entry<BlockPos, Entry> entry : this.depots.entrySet()) {
            CompoundTag depot = new CompoundTag();
            depot.putLong("Pos", entry.getKey().asLong());
            depot.putString("Name", entry.getValue().name());
            depot.storeNullable("Owner", UUIDUtil.CODEC, entry.getValue().owner());
            list.add(depot);
        }
        CompoundTag nbt = new CompoundTag();
        nbt.put("Depots", list);
        return nbt;
    }

    private static CirculationIndex fromNbt(CompoundTag nbt) {
        CirculationIndex index = new CirculationIndex();
        ListTag list = nbt.getListOrEmpty("Depots");
        for (int i = 0; i < list.size(); i++) {
            CompoundTag depot = list.getCompoundOrEmpty(i);
            index.depots.put(
                BlockPos.of(depot.getLongOr("Pos", 0L)),
                new Entry(depot.getStringOr("Name", ""), depot.read("Owner", UUIDUtil.CODEC).orElse(null))
            );
        }
        return index;
    }
}
