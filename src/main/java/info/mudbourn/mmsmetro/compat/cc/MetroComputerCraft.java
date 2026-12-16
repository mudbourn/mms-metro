package info.mudbourn.mmsmetro.compat.cc;

import dan200.computercraft.api.ComputerCraftAPI;
import dan200.computercraft.api.peripheral.PeripheralLookup;
import info.mudbourn.mmsmetro.block.entity.StationBlockEntity;
import info.mudbourn.mmsmetro.registry.ModBlockEntities;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

// CC:Tweaked integration, only loaded when that mod is present.
public final class MetroComputerCraft {

    // Stations loaded this tick whose neighbouring computers and modems still need a block update.
    private static final Map<ServerLevel, List<BlockPos>> PENDING = new HashMap<>();

    private MetroComputerCraft() {
    }

    public static void register() {
        PeripheralLookup.get().registerForBlockEntity(
            (station, side) -> new StationPeripheral(station),
            ModBlockEntities.STATION
        );
        ComputerCraftAPI.registerAPIFactory(MetroAlertAPI::new);
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((blockEntity, world) -> {
            if (blockEntity instanceof StationBlockEntity station) {
                PENDING.computeIfAbsent(world, w -> new ArrayList<>()).add(station.getBlockPos());
            }
        });
        ServerTickEvents.END_LEVEL_TICK.register(MetroComputerCraft::notifyLoaded);
        ServerTickEvents.END_LEVEL_TICK.register(ComputerLinks::tick);
    }

    // The station block entity at pos when its chunk is already loaded, read without loading or waiting for the chunk.
    static @Nullable StationBlockEntity loadedStation(ServerLevel world, BlockPos pos) {
        LevelChunk chunk = world.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        return chunk != null && chunk.getBlockEntity(pos) instanceof StationBlockEntity station ? station : null;
    }

    // Pokes the neighbours of freshly loaded stations so computers re-attach the peripheral without a reboot.
    private static void notifyLoaded(ServerLevel world) {
        List<BlockPos> loaded = PENDING.remove(world);
        if (loaded == null) {
            return;
        }
        for (BlockPos pos : loaded) {
            if (loadedStation(world, pos) != null) {
                world.updateNeighborsAt(pos, world.getBlockState(pos).getBlock());
            }
        }
    }
}
