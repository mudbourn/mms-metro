package info.mudbourn.mmsmetro.world;

import com.mojang.serialization.Codec;
import info.mudbourn.mmsmetro.block.entity.SpeedBumpBlockEntity;
import info.mudbourn.mmsmetro.block.entity.StationBlockEntity;
import info.mudbourn.mmsmetro.block.SpeedBumpBlock;
import info.mudbourn.mmsmetro.block.StationBlock;
import info.mudbourn.mmsmetro.MmsMetro;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

// Keeps natural mob spawns and biome ambience off the Nether roof near station and speed bump blocks, saved so markers in unloaded chunks still count.
// Clients get the marker list so they can mute ambient particles and sounds in the same area.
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

    // Server->client: every Nether marker the guard holds.
    public record Markers(List<BlockPos> positions) implements CustomPacketPayload {
        public static final Type<Markers> ID =
            new Type<>(Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "nether_markers"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Markers> CODEC =
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()).map(Markers::new, Markers::positions).cast();

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    private final Set<BlockPos> markers = new HashSet<>();

    public static void init() {
        PayloadTypeRegistry.clientboundPlay().register(Markers.ID, Markers.CODEC);
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register(SpawnGuard::record);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerLevel nether = server.getLevel(Level.NETHER);
            if (nether != null) {
                ServerPlayNetworking.send(handler.getPlayer(), new Markers(new ArrayList<>(of(nether).markers)));
            }
        });
    }

    // Sends the changed marker list to every player.
    private static void changed(ServerLevel world) {
        SpawnGuard guard = of(world);
        guard.setDirty();
        Markers payload = new Markers(new ArrayList<>(guard.markers));
        world.getServer().getPlayerList().getPlayers().forEach(player -> ServerPlayNetworking.send(player, payload));
    }

    private static SpawnGuard of(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(TYPE);
    }

    // Adds a station or speed bump block as it loads or is placed.
    private static void record(BlockEntity blockEntity, ServerLevel world) {
        if (world.dimension() == Level.NETHER
            && (blockEntity instanceof StationBlockEntity || blockEntity instanceof SpeedBumpBlockEntity)
            && of(world).markers.add(blockEntity.getBlockPos().immutable())) {
            changed(world);
        }
    }

    // Drops a marker whose block was replaced; a newly placed marker is recorded before this runs, so it is kept.
    public static void onBlockChanged(ServerLevel world, BlockPos pos, BlockState oldState, BlockState newState) {
        if (world.dimension() == Level.NETHER
            && oldState.getBlock() != newState.getBlock()
            && !(newState.getBlock() instanceof StationBlock || newState.getBlock() instanceof SpeedBumpBlock)
            && of(world).markers.remove(pos)) {
            changed(world);
        }
    }

    // Whether natural spawning is barred at this position.
    public static boolean blocks(ServerLevel world, BlockPos pos) {
        return world.dimension() == Level.NETHER && covers(of(world).markers, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }

    // Whether a point above the roof lies within reach of any marker; shared with the client's ambience check.
    public static boolean covers(Collection<BlockPos> markers, double x, double y, double z) {
        if (y < ROOF_Y) {
            return false;
        }
        double reach = (double) RADIUS * RADIUS;
        for (BlockPos marker : markers) {
            double dx = marker.getX() + 0.5 - x, dy = marker.getY() + 0.5 - y, dz = marker.getZ() + 0.5 - z;
            if (dx * dx + dy * dy + dz * dz <= reach) {
                return true;
            }
        }
        return false;
    }
}
