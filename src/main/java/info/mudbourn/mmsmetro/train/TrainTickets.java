package info.mudbourn.mmsmetro.train;

import info.mudbourn.mmsmetro.registry.ModTickets;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

// Holds small tickets around the chunks a train's cars occupy, kept a while after the train leaves.
final class TrainTickets {

    // Ticket radius that entity-ticks only the centre chunk.
    private static final int SEEN_RADIUS = 2;

    // Ticket radius that block-ticks the centre chunk and ticks no entities.
    private static final int UNSEEN_RADIUS = 1;

    // Farthest a car is sent to players, in chunks, plus one chunk of margin.
    private static final int SEEN_CHUNKS = 11;

    // Ticks a ticket outlives the last car leaving its chunk.
    private static final long LINGER_TICKS = 100;

    private static final Map<ServerLevel, Held> HELD = new HashMap<>();

    private TrainTickets() {
    }

    static void update(ServerLevel world, Collection<Consist> trains) {
        LongSet occupied = new LongOpenHashSet();
        for (Consist train : trains) {
            train.collectCarChunks(occupied);
        }

        LongSet seen = new LongOpenHashSet();
        LongSet unseen = new LongOpenHashSet();
        for (long chunk : occupied) {
            ChunkPos pos = ChunkPos.unpack(chunk);
            if (isSeen(world, pos)) {
                seen.add(chunk);
            } else {
                addNeighbourhood(pos, unseen);
            }
        }

        Held held = HELD.computeIfAbsent(world, w -> new Held());
        renew(world, held.seen, seen, SEEN_RADIUS);
        renew(world, held.unseen, unseen, UNSEEN_RADIUS);
    }

    static void clear() {
        HELD.clear();
    }

    private static boolean isSeen(ServerLevel world, ChunkPos pos) {
        for (ServerPlayer player : world.players()) {
            if (player.chunkPosition().getChessboardDistance(pos) <= SEEN_CHUNKS) {
                return true;
            }
        }
        return false;
    }

    // Adds the 3x3 chunks that a seen ticket would block-tick.
    private static void addNeighbourhood(ChunkPos pos, LongSet out) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                out.add(ChunkPos.pack(pos.x() + dx, pos.z() + dz));
            }
        }
    }

    // Holds a ticket on each wanted chunk and drops those that have lapsed.
    private static void renew(ServerLevel world, Long2LongOpenHashMap held, LongSet wanted, int radius) {
        long now = world.getGameTime();
        for (long chunk : wanted) {
            if (held.put(chunk, now + LINGER_TICKS) == held.defaultReturnValue()) {
                world.getChunkSource().addTicketWithRadius(ModTickets.TRAIN, ChunkPos.unpack(chunk), radius);
            }
        }

        ObjectIterator<Long2LongMap.Entry> it = held.long2LongEntrySet().fastIterator();
        while (it.hasNext()) {
            Long2LongMap.Entry entry = it.next();
            if (entry.getLongValue() < now) {
                world.getChunkSource().removeTicketWithRadius(ModTickets.TRAIN, ChunkPos.unpack(entry.getLongKey()), radius);
                it.remove();
            }
        }
    }

    // Expiry tick of each held ticket, by chunk.
    private static final class Held {
        private final Long2LongOpenHashMap seen = new Long2LongOpenHashMap();
        private final Long2LongOpenHashMap unseen = new Long2LongOpenHashMap();
    }
}
