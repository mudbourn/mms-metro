package info.mudbourn.mmsmetro.train;

import com.mojang.serialization.Codec;
import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.JunctionBlock;
import info.mudbourn.mmsmetro.block.SpeakerBlock;
import info.mudbourn.mmsmetro.block.SpeedBumpBlock;
import info.mudbourn.mmsmetro.block.StationBlock;
import info.mudbourn.mmsmetro.path.PathKey;
import info.mudbourn.mmsmetro.path.PathReverse;
import info.mudbourn.mmsmetro.path.PathStation;
import info.mudbourn.mmsmetro.path.RailPath;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// The saved trains of one world: baked paths shared by trains, and the trains themselves.
public final class MetroState extends SavedData {

    private static final Codec<MetroState> CODEC = CompoundTag.CODEC.xmap(MetroState::fromNbt, MetroState::toNbt);

    // Saved state types per dimension, since every dimension shares the overworld's state manager.
    private static final Map<ResourceKey<Level>, SavedDataType<MetroState>> TYPES = new HashMap<>();

    // Most paths baked by one request, so a pathological network cannot bake forever.
    private static final int BAKE_LIMIT = 32;

    // Ticks between rebakes of dirty paths.
    private static final int REBAKE_INTERVAL = 20;

    private final Map<PathKey, RailPath> paths = new LinkedHashMap<>();

    private final Map<UUID, Consist> trains = new LinkedHashMap<>();

    // Departure logs per terminus station, kept in memory to space departures evenly.
    private final Map<Long, TerminusLog> termini = new HashMap<>();

    private final Map<BlockPos, Integer> arrivals = new HashMap<>();

    private final Map<BlockPos, String> refusals = new HashMap<>();

    // The line each circulation block releases trains onto, kept baked while the block stands.
    private final Map<BlockPos, HeldLine> held = new HashMap<>();

    private final Set<PathKey> dirty = new LinkedHashSet<>();

    // The longest version of each path a rebake cut short, so a rail put back restores the route at once.
    private final Map<PathKey, RailPath> uncut = new HashMap<>();

    // The chunks asked for on behalf of each path whose rebake met a chunk that is not loaded.
    private final Map<PathKey, LongSet> awaited = new HashMap<>();

    private ServerLevel world;

    private long lastRebakeTick;

    // Whether migrateStrays has already run on this overworld file.
    private boolean straysMigrated;

    // The world's state, bound to the world so its trains can read it.
    public static MetroState of(ServerLevel world) {
        MetroState state = world.getDataStorage().computeIfAbsent(type(world));
        state.bind(world);
        return state;
    }

    // The world's state if one exists already, else null.
    static MetroState peek(ServerLevel world) {
        MetroState state = world.getDataStorage().get(type(world));
        if (state != null) {
            state.bind(world);
        }
        return state;
    }

    // The state type of a world's dimension, keeping the original id for the overworld.
    private static SavedDataType<MetroState> type(ServerLevel world) {
        return TYPES.computeIfAbsent(world.dimension(), key -> new SavedDataType<>(
            Identifier.withDefaultNamespace(key == Level.OVERWORLD ? "mms_metro_trains" : "mms_metro_trains_" + key.identifier().toDebugFileName()),
            MetroState::new,
            CODEC,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE
        ));
    }

    private void bind(ServerLevel bound) {
        if (this.world == bound) {
            return;
        }
        this.world = bound;
        for (Consist train : this.trains.values()) {
            train.attach(bound, this);
        }
    }

    // Moves each train of the overworld file whose origin rail is absent there but present in exactly one other dimension into that dimension.
    static void migrateStrays(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        MetroState home = of(overworld);
        if (home.straysMigrated) {
            return;
        }
        for (Consist train : new ArrayList<>(home.trains.values())) {
            BlockPos origin = train.path().key().origin();
            if (BaseRailBlock.isRail(overworld, origin)) {
                continue;
            }
            List<ServerLevel> owners = new ArrayList<>();
            for (ServerLevel world : server.getAllLevels()) {
                if (world != overworld && BaseRailBlock.isRail(world, origin)) {
                    owners.add(world);
                }
            }
            if (owners.size() != 1) {
                continue;
            }
            ServerLevel target = owners.get(0);
            home.trains.remove(train.id());
            train.discardViews();
            MetroState destination = of(target);
            destination.paths.putIfAbsent(train.path().key(), train.path());
            destination.addTrain(train);
            MmsMetro.LOGGER.info("Moved train {} from the overworld file to {}", train.id(), target.dimension().identifier());
        }
        home.collectPaths();
        home.straysMigrated = true;
        home.setDirty();
    }

    // Trains bucketed by position, rebuilt at the start of each tick.
    private final TrainGrid grid = new TrainGrid();

    TrainGrid grid() {
        return this.grid;
    }

    // True while the train is still registered here; a map lookup instead of a scan of every train.
    boolean hasTrain(Consist train) {
        return this.trains.get(train.id()) == train;
    }

    public Collection<Consist> trains() {
        return this.trains.values();
    }

    public Consist train(UUID id) {
        return this.trains.get(id);
    }

    // The departure log of the terminus at a station block.
    TerminusLog terminus(BlockPos pos) {
        return this.termini.computeIfAbsent(pos.asLong(), key -> new TerminusLog());
    }

    int countArrival(BlockPos terminus, int most) {
        int count = Math.min(
            most,
            this.arrivals.getOrDefault(terminus, 0) + 1
        );
        this.arrivals.put(terminus.immutable(), count);
        setDirty();

        return count;
    }

    void clearArrivals(BlockPos terminus) {
        this.arrivals.remove(terminus);
        this.refusals.remove(terminus);
        setDirty();
    }

    int arrivals(BlockPos terminus) {
        return this.arrivals.getOrDefault(terminus, 0);
    }

    void callForDecommission(BlockPos terminus, int every) {
        this.arrivals.put(
            terminus.immutable(),
            every
        );
        this.refusals.remove(terminus);
        setDirty();
    }

    void refuse(BlockPos terminus, String reason) {
        this.refusals.put(
            terminus.immutable(),
            reason
        );
    }

    String refusal(BlockPos terminus) {
        return this.refusals.getOrDefault(terminus, "");
    }

    Collection<RailPath> paths() {
        return this.paths.values();
    }

    void addTrain(Consist train) {
        train.attach(this.world, this);
        this.trains.put(train.id(), train);
        setDirty();
    }

    // Drops a train and its views, returning false when it was not present.
    boolean removeTrain(UUID id) {
        Consist train = this.trains.remove(id);
        if (train == null) {
            return false;
        }
        train.discardViews();
        Dispatcher.wakeLine(this.world, this, train);
        collectPaths();
        setDirty();
        return true;
    }

    // The lines circulation blocks release trains onto, by block.
    Map<BlockPos, HeldLine> heldLines() {
        return this.held;
    }

    // Keeps a circulation block's line baked.
    void holdPath(BlockPos depot, PathKey key, int target) {
        HeldLine line = new HeldLine(key, target);
        if (!line.equals(this.held.put(depot.immutable(), line))) {
            setDirty();
        }
    }

    // Updates the number of trains a circulation block that already holds a line is set to.
    void setHeldTarget(BlockPos depot, int target) {
        HeldLine line = this.held.get(depot);
        if (line != null) {
            holdPath(depot, line.path(), target);
        }
    }

    // Lets go of a removed circulation block's line.
    void releasePath(BlockPos depot) {
        if (this.held.remove(depot) != null) {
            collectPaths();
            setDirty();
        }
    }

    // The baked path for a key, baking it and the turn-arounds it leads to when absent; null when no track lies there.
    public RailPath pathFor(PathKey key) {
        RailPath existing = this.paths.get(key);
        return existing != null ? existing : bakeChain(key, false);
    }

    // The baked path for a key if one is already held, never baking.
    RailPath bakedPath(PathKey key) {
        return this.paths.get(key);
    }

    // Like pathFor, but never loads a chunk; null when the path is absent and cannot be baked from loaded chunks.
    RailPath pathLoaded(PathKey key) {
        RailPath existing = this.paths.get(key);
        return existing != null ? existing : bakeChain(key, true);
    }

    // Bakes a path, or returns null when a strict bake met an unloaded chunk; an empty path means no track lies there.
    private RailPath bake(PathKey key, boolean loadedOnly) {
        RailPath path = loadedOnly
            ? RailPath.buildLoaded(this.world, key.origin(), key.dir(), RailPath.MAX_NODES)
            : RailPath.build(this.world, key.origin(), key.dir(), RailPath.MAX_NODES);
        if (path != null) {
            path.bakeReverses();
        }
        return path;
    }

    // Bakes a path and every turn-around path reachable from it that is not baked yet.
    private RailPath bakeChain(PathKey first, boolean loadedOnly) {
        Deque<PathKey> queue = new ArrayDeque<>();
        queue.add(first);
        int baked = 0;
        while (!queue.isEmpty() && baked < BAKE_LIMIT) {
            PathKey key = queue.poll();
            if (this.paths.containsKey(key)) {
                continue;
            }
            RailPath path = bake(key, loadedOnly);
            if (path == null || path.length() <= 0.0) {
                continue;
            }
            baked++;
            this.paths.put(key, path);
            for (PathReverse reverse : path.reverses()) {
                queue.add(reverse.key());
            }
        }
        setDirty();
        return this.paths.get(first);
    }

    // Marks every path running through the chunk of a position for the next rebake.
    public static void markPathsDirty(ServerLevel world, BlockPos pos) {
        MetroState state = peek(world);
        if (state == null) {
            return;
        }
        long chunk = ChunkPos.pack(pos);
        for (RailPath path : state.paths.values()) {
            if (path.chunks().contains(chunk)) {
                state.dirty.add(path.key());
            }
        }
    }

    // Marks paths dirty when a block that shapes them changes.
    public static void onBlockChanged(ServerLevel world, BlockPos pos, BlockState oldState, BlockState newState) {
        if (!isTrackBlock(oldState.getBlock()) && !isTrackBlock(newState.getBlock())) {
            return;
        }
        if (oldState.getBlock() == newState.getBlock()
            && oldState.getBlock() instanceof BaseRailBlock rail
            && oldState.getValue(rail.getShapeProperty()) == newState.getValue(rail.getShapeProperty())) {
            return;
        }
        markPathsDirty(world, pos);
    }

    private static boolean isTrackBlock(Block block) {
        return block instanceof BaseRailBlock
            || block instanceof StationBlock
            || block instanceof SpeedBumpBlock
            || block instanceof SpeakerBlock
            || block instanceof JunctionBlock;
    }

    // Asks for a path to be baked again at the next rebake.
    void requestRebake(PathKey key) {
        this.dirty.add(key);
    }

    // Marks every path dirty, or only those a train on the given line runs on.
    int markAllDirty(String lineId) {
        int marked = 0;
        for (RailPath path : this.paths.values()) {
            boolean wanted = lineId == null;
            for (Consist train : this.trains.values()) {
                if (train.path().key().equals(path.key())
                    && (wanted || ConsistManager.lineId(train.lineName()).equalsIgnoreCase(lineId))) {
                    wanted = true;
                }
            }
            if (wanted && this.dirty.add(path.key())) {
                marked++;
            }
        }
        return marked;
    }

    // Rebakes dirty paths once the interval since the last rebake has passed.
    void rebakeIfDue() {
        long now = this.world.getGameTime();
        if (this.dirty.isEmpty() || now - this.lastRebakeTick < REBAKE_INTERVAL) {
            return;
        }
        rebakeDirty(true);
    }

    // Rebakes every dirty path now; a loaded-only rebake leaves a path dirty when it meets an unloaded chunk.
    void rebakeDirty(boolean loadedOnly) {
        this.lastRebakeTick = this.world.getGameTime();
        List<PathKey> keys = new ArrayList<>(this.dirty);
        this.dirty.clear();
        for (PathKey key : keys) {
            rebake(key, loadedOnly);
        }
        collectPaths();
        setDirty();
    }

    private void rebake(PathKey key, boolean loadedOnly) {
        RailPath old = this.paths.get(key);
        if (old == null) {
            return;
        }
        RailPath fresh = loadedOnly ? rebuildLoaded(old) : bake(key, false);
        if (fresh != null && loadedOnly) {
            fresh.bakeReverses();
        }
        if (fresh == null) {
            this.dirty.add(key);
            awaitTrack(key);
            return;
        }
        this.awaited.remove(key);
        if (fresh.length() <= 0.0) {
            this.held.values().removeIf(line -> line.path().equals(key));
            for (Consist train : this.trains.values()) {
                if (train.path().key().equals(key)) {
                    train.markLost();
                }
            }
            return;
        }
        warnIfRerouted(old, fresh);
        this.paths.put(key, fresh);
        if (fresh.length() < old.length()) {
            this.uncut.merge(
                key,
                old,
                (kept, cut) -> kept.length() >= cut.length() ? kept : cut
            );
        } else if (this.uncut.containsKey(key) && fresh.length() >= this.uncut.get(key).length()) {
            this.uncut.remove(key);
        }
        for (PathReverse reverse : fresh.reverses()) {
            if (loadedOnly) {
                pathLoaded(reverse.key());
            } else {
                pathFor(reverse.key());
            }
        }
        for (Consist train : this.trains.values()) {
            if (train.path().key().equals(key)) {
                train.rebased(train.path(), fresh);
            }
        }
    }

    // Rebakes a path from loaded chunks, falling back on its version from before it was cut short; null when neither explains an unloaded chunk.
    private RailPath rebuildLoaded(RailPath old) {
        RailPath fresh = RailPath.rebuildLoaded(this.world, old, RailPath.MAX_NODES);
        RailPath whole = this.uncut.get(old.key());
        return fresh == null && whole != null
            ? RailPath.rebuildLoaded(this.world, whole, RailPath.MAX_NODES)
            : fresh;
    }

    // Asks for the chunks a path runs into, and renews those asked for before so the walk can go on past them.
    private void awaitTrack(PathKey key) {
        LongSet route = this.awaited.computeIfAbsent(key, k -> new LongOpenHashSet());
        route.addAll(RailPath.missingChunks(this.world, key.origin(), key.dir(), RailPath.MAX_NODES));
        route.forEach(chunk -> Dispatcher.load(this.world, chunk));
    }

    // Logs the stops a rebaked path gained or lost, since a changed rail shape can send its trains another way.
    private static void warnIfRerouted(RailPath old, RailPath fresh) {
        Set<BlockPos> before = new LinkedHashSet<>();
        for (PathStation station : old.stations()) {
            before.add(station.pos());
        }
        Set<BlockPos> after = new LinkedHashSet<>();
        for (PathStation station : fresh.stations()) {
            after.add(station.pos());
        }
        Set<BlockPos> lost = new LinkedHashSet<>(before);
        lost.removeAll(after);
        Set<BlockPos> gained = new LinkedHashSet<>(after);
        gained.removeAll(before);
        if (!lost.isEmpty() || !gained.isEmpty()) {
            MmsMetro.LOGGER.warn("Path from {} changed stops on rebake: lost {}, gained {}",
                fresh.key().origin().toShortString(),
                lost,
                gained);
        }
    }

    // Forgets baked paths no train can reach any more.
    private void collectPaths() {
        Set<PathKey> keep = new HashSet<>();
        Deque<PathKey> queue = new ArrayDeque<>();
        for (HeldLine line : this.held.values()) {
            queue.add(line.path());
        }
        for (Consist train : this.trains.values()) {
            queue.add(train.path().key());
        }
        while (!queue.isEmpty()) {
            PathKey key = queue.poll();
            if (!keep.add(key)) {
                continue;
            }
            RailPath path = this.paths.get(key);
            if (path != null) {
                for (PathReverse reverse : path.reverses()) {
                    queue.add(reverse.key());
                }
            }
        }
        this.paths.keySet().retainAll(keep);
        this.dirty.retainAll(keep);
        this.uncut.keySet().retainAll(keep);
        this.awaited.keySet().retainAll(keep);
    }

    private CompoundTag toNbt() {
        CompoundTag nbt = new CompoundTag();
        ListTag pathList = new ListTag();
        for (RailPath path : this.paths.values()) {
            pathList.add(path.toNbt());
        }
        nbt.put("Paths", pathList);
        ListTag trainList = new ListTag();
        for (Consist train : this.trains.values()) {
            trainList.add(train.toNbt());
        }
        nbt.put("Trains", trainList);
        ListTag heldList = new ListTag();
        for (Map.Entry<BlockPos, HeldLine> entry : this.held.entrySet()) {
            CompoundTag depot = entry.getValue().toNbt();
            depot.putLong("Pos", entry.getKey().asLong());
            heldList.add(depot);
        }
        nbt.put("Depots", heldList);

        ListTag arrivalList = new ListTag();
        this.arrivals.forEach((pos, count) -> {
            CompoundTag arrival = new CompoundTag();
            arrival.putLong("Pos", pos.asLong());
            arrival.putInt("Count", count);
            arrivalList.add(arrival);
        });
        nbt.put("Arrivals", arrivalList);

        if (this.straysMigrated) {
            nbt.putBoolean("StraysMigrated", true);
        }
        return nbt;
    }

    private static MetroState fromNbt(CompoundTag nbt) {
        MetroState state = new MetroState();
        state.straysMigrated = nbt.getBooleanOr("StraysMigrated", false);
        ListTag pathList = nbt.getListOrEmpty("Paths");
        for (int i = 0; i < pathList.size(); i++) {
            RailPath path = RailPath.fromNbt(pathList.getCompoundOrEmpty(i));
            state.paths.put(path.key(), path);
        }
        ListTag heldList = nbt.getListOrEmpty("Depots");
        for (int i = 0; i < heldList.size(); i++) {
            CompoundTag depot = heldList.getCompoundOrEmpty(i);
            state.held.put(
                BlockPos.of(depot.getLongOr("Pos", 0L)),
                HeldLine.fromNbt(depot)
            );
        }

        ListTag arrivalList = nbt.getListOrEmpty("Arrivals");
        for (int i = 0; i < arrivalList.size(); i++) {
            CompoundTag arrival = arrivalList.getCompoundOrEmpty(i);
            state.arrivals.put(
                BlockPos.of(arrival.getLongOr("Pos", 0L)),
                arrival.getIntOr("Count", 0)
            );
        }

        ListTag trainList = nbt.getListOrEmpty("Trains");
        for (int i = 0; i < trainList.size(); i++) {
            CompoundTag trainNbt = trainList.getCompoundOrEmpty(i);
            RailPath path = state.paths.get(PathKey.fromNbt(trainNbt.getCompoundOrEmpty("Path")));
            if (path == null) {
                MmsMetro.LOGGER.warn("Dropping a saved train whose path is missing");
                continue;
            }
            try {
                UUID id = UUID.fromString(trainNbt.getStringOr("Id", ""));
                state.trains.put(id, Consist.fromNbt(trainNbt, id, MmsMetro.config(), path));
            } catch (IllegalArgumentException e) {
                MmsMetro.LOGGER.warn("Dropping a saved train with a bad id");
            }
        }
        return state;
    }
}
