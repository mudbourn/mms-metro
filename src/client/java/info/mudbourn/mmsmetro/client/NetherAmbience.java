package info.mudbourn.mmsmetro.client;

import info.mudbourn.mmsmetro.world.SpawnGuard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.List;

// Client copy of the spawn guard's Nether markers, used to mute biome ambience on the roof near stations and speed bumps.
public final class NetherAmbience {

    private static volatile List<BlockPos> markers = List.of();

    private NetherAmbience() {
    }

    public static void set(List<BlockPos> positions) {
        markers = List.copyOf(positions);
    }

    // Whether ambience is muted at this point in the player's current level.
    public static boolean muted(double x, double y, double z) {
        Minecraft client = Minecraft.getInstance();
        return client.level != null && client.level.dimension() == Level.NETHER && SpawnGuard.covers(markers, x, y, z);
    }

    // Whether ambience is muted where the local player stands.
    public static boolean mutedAtPlayer() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && muted(player.getX(), player.getY(), player.getZ());
    }
}
