package info.mudbourn.mmsmetro.train;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

// Plays a speaker jingle to the players in reach of a loaded speaker block.
final class SpeakerSound {

    // Range, in blocks, a speaker's jingle carries, both straight-line and along the open path it spreads through.
    private static final int RANGE = 24;

    private SpeakerSound() {
    }

    // Sends the jingle only to players whose head the sound reaches through open blocks.
    static void play(ServerLevel world, BlockPos speaker, SoundEvent sound) {
        if (speaker == null || !world.isLoaded(speaker)) {
            return;
        }
        Vec3 source = Vec3.atCenterOf(speaker);
        List<ServerPlayer> listeners = new ArrayList<>();
        for (ServerPlayer player : world.players()) {
            if (player.distanceToSqr(source) <= (double) RANGE * RANGE) {
                listeners.add(player);
            }
        }
        if (listeners.isEmpty()) {
            return;
        }
        Set<BlockPos> ears = new HashSet<>();
        for (ServerPlayer player : listeners) {
            ears.add(BlockPos.containing(player.getEyePosition()));
        }
        Set<BlockPos> heard = reach(world, speaker, ears);
        Holder<SoundEvent> entry = Holder.direct(sound);
        long seed = world.getRandom().nextLong();
        for (ServerPlayer player : listeners) {
            if (!heard.contains(BlockPos.containing(player.getEyePosition()))) {
                continue;
            }
            player.connection.send(new ClientboundSoundPacket(
                entry,
                SoundSource.NEUTRAL,
                source.x,
                source.y,
                source.z,
                1.0f,
                1.0f,
                seed
            ));
        }
    }

    // The ears among the given blocks that the sound spreads into through blocks that are not full solid cubes.
    private static Set<BlockPos> reach(ServerLevel world, BlockPos speaker, Set<BlockPos> ears) {
        Set<BlockPos> seen = new HashSet<>();
        seen.add(speaker);
        Set<BlockPos> reached = new HashSet<>();
        if (ears.contains(speaker)) {
            reached.add(speaker);
        }
        List<BlockPos> frontier = List.of(speaker);
        for (int step = 0; step < RANGE && !frontier.isEmpty() && reached.size() < ears.size(); step++) {
            List<BlockPos> next = new ArrayList<>();
            for (BlockPos pos : frontier) {
                for (Direction dir : Direction.values()) {
                    BlockPos neighbor = pos.relative(dir);
                    if (!world.isLoaded(neighbor) || !seen.add(neighbor)) {
                        continue;
                    }
                    if (ears.contains(neighbor)) {
                        reached.add(neighbor);
                    }
                    BlockState state = world.getBlockState(neighbor);
                    if (!Block.isShapeFullBlock(state.getCollisionShape(world, neighbor))) {
                        next.add(neighbor);
                    }
                }
            }
            frontier = next;
        }
        return reached;
    }
}
