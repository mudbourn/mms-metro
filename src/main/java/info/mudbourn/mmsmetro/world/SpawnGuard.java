package info.mudbourn.mmsmetro.world;

import com.mojang.serialization.Codec;
import info.mudbourn.mmsmetro.block.entity.SpeedBumpBlockEntity;
import info.mudbourn.mmsmetro.block.entity.StationBlockEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

// Keeps natural mob spawns off the Nether roof near station and speed bump blocks, saved so markers in unloaded chunks still count.
public final class SpawnGuard extends SavedData {

    // Lowest Y above the Nether roof where the guard applies.
    private static final int ROOF_Y = 128;

    // Guard radius around each marker, in blocks.
    private static final int RADIUS = 128;

    private static final Codec<SpawnGuard> CODEC = Codec.LONG_STREAM.xmap(
        stream -> {
            SpawnGuard guard = new SpawnGuard();
            stream.forEach(packed -> guard.markers.add(BlockPos.of(packed)));
            return guard;
        },
        guard -> Arrays.stream(guard.markers.stream().mapToLong(BlockPos::asLong).toArray()));

    private static final SavedDataType<SpawnGuard> TYPE = new SavedDataType<>(
        Identifier.withDefaultNamespace("mms_metro_spawn_guard"),
        SpawnGuard::new,
        CODEC,
        DataFixTypes.SAVED_DATA_COMMAND_STORAGE
    );

    private final Set<BlockPos> markers = new HashSet<>();

    public static void init() {
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register(SpawnGuard::record);
    }

    private static SpawnGuard of(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(TYPE);
    }

    // Adds a station or speed bump block as it loads or is placed.
    private static void record(BlockEntity blockEntity, ServerLevel world) {
        if (world.dimension() == Level.NETHER
            && (blockEntity instanceof StationBlockEntity || blockEntity instanceof SpeedBumpBlockEntity)
            && of(world).markers.add(blockEntity.getBlockPos().immutable())) {
            of(world).setDirty();
        }
    }

    // Drops a marker whose block was replaced.
    public static void onBlockChanged(ServerLevel world, BlockPos pos, BlockState oldState, BlockState newState) {
        if (world.dimension() == Level.NETHER && oldState.getBlock() != newState.getBlock() && of(world).markers.remove(pos)) {
            of(world).setDirty();
        }
    }

    // Whether natural spawning is barred at this position.
    public static boolean blocks(ServerLevel world, BlockPos pos) {
        if (world.dimension() != Level.NETHER || pos.getY() < ROOF_Y) {
            return false;
        }
        long reach = (long) RADIUS * RADIUS;
        for (BlockPos marker : of(world).markers) {
            if (marker.distSqr(pos) <= reach) {
                return true;
            }
        }
        return false;
    }
}
