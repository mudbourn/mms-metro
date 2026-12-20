package info.mudbourn.mmsmetro.train;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.CirculationBlock;
import info.mudbourn.mmsmetro.block.entity.CirculationBlockEntity;
import info.mudbourn.mmsmetro.config.MetroConfig;
import info.mudbourn.mmsmetro.path.PathJunction;
import info.mudbourn.mmsmetro.path.PathKey;
import info.mudbourn.mmsmetro.path.RailPath;
import info.mudbourn.mmsmetro.registry.ModTickets;
import info.mudbourn.mmsmetro.station.CirculationIndex;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

// Releases trains from circulation blocks, one at a time and spaced along the line.
public final class Dispatcher {

    // Most trains one block keeps running.
    public static final int MAX_TRAINS = 64;

    // Number of trains that lets a block pick as many as legacy circulation would for its direction.
    public static final int AUTOMATIC = -1;

    // Ticks between two looks at a block.
    private static final int INTERVAL = 10;

    // Ticks the front shows a release.
    private static final int RELEASE_TICKS = 60;

    // Ticks without new parts before a train shorter than the longest leaves.
    private static final int SETTLE_TICKS = 100;

    // Ticks between renewals of the chunks a bake waits for.
    private static final int ROUTE_RENEWAL = 40;

    // Chunks around a block kept loaded while it has a train to release.
    private static final int DEPOT_RADIUS = 2;

    // Most coal loaded into a released train, worth one coal block.
    private static final int COAL_PER_TRAIN = 8;

    static final int RETURN_REACH = 3;

    private static final int COLLECT_GAP_TICKS = 20;

    private Dispatcher() {
    }

    static BlockPos depotFor(ServerLevel world, Consist train, BlockPos stop) {
        if (train.owner() == null) {
            return null;
        }

        boolean bound = train.depot() != null && CirculationIndex.contains(world, train.depot());
        for (BlockPos pos : CirculationIndex.near(world, stop, RETURN_REACH)) {
            if (train.owner().equals(CirculationIndex.owner(world, pos)) && (!bound || pos.equals(train.depot()))) {
                return pos;
            }
        }

        return null;
    }

    static String refusal(ServerLevel world, Consist train, BlockPos pos) {
        if (train.owner() == null) {
            return "the train has no owner";
        }

        return train.owner().equals(CirculationIndex.owner(world, pos))
            ? "the train belongs to " + CirculationIndex.name(world, train.depot())
            : "the train and the depot have different owners";
    }

    static boolean takeBack(ServerLevel world, Consist train, BlockPos pos) {
        LevelChunk chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) {
            wake(world, pos);
            return false;
        }

        if (!(chunk.getBlockEntity(pos) instanceof CirculationBlockEntity depot)) {
            return false;
        }

        if (train.isPaid()) {
            if (!depot.store(TrainParts.refund(train.carCount(), train.furnaceCost()))) {
                return false;
            }

            int coal = Math.min(COAL_PER_TRAIN, train.fuel() / Fuel.burnTicks(Items.COAL.getDefaultInstance()));
            if (coal > 0) {
                depot.store(List.of(new ItemStack(Items.COAL, coal)));
            }
        }

        depot.collected(world.getGameTime() + COLLECT_GAP_TICKS);

        return MetroState.of(world).removeTrain(train.id());
    }

    private static boolean isExpecting(MetroState state, BlockPos pos) {
        for (Consist train : state.trains()) {
            if (pos.equals(train.yard())) {
                return true;
            }
        }

        return false;
    }

    // Looks at one block and releases its next train when one is due.
    public static void tick(ServerLevel world, CirculationBlockEntity depot) {
        if (world.getGameTime() % INTERVAL == 0) {
            depot.setReport(update(world, depot));
        }
    }

    // Loads a block for a while so it can look at what it has to do.
    public static void wake(ServerLevel world, BlockPos pos) {
        world.getChunkSource().addTicketWithRadius(ModTickets.DEPOT, ChunkPos.containing(pos), DEPOT_RADIUS);
    }

    // Like wake, returning a future done once the block's chunk is loaded.
    public static CompletableFuture<?> load(ServerLevel world, BlockPos pos) {
        return world.getChunkSource().addTicketAndLoadWithRadius(ModTickets.DEPOT, ChunkPos.containing(pos), DEPOT_RADIUS);
    }

    // Lets go of the line a removed block held.
    public static void close(ServerLevel world, BlockPos pos) {
        MetroState.of(world).releasePath(pos);
    }

    // Trains a block released that still exist.
    public static int running(ServerLevel world, BlockPos pos) {
        return running(MetroState.of(world), pos);
    }

    private static int running(MetroState state, BlockPos pos) {
        int running = 0;
        for (Consist train : state.trains()) {
            if (pos.equals(train.depot())) {
                running++;
            }
        }
        return running;
    }

    private static DepotReport update(ServerLevel world, CirculationBlockEntity depot) {
        BlockPos pos = depot.getBlockPos();
        if (world.getGameTime() < depot.releasingUntil()) {
            return DepotReport.RELEASING;
        }

        boolean settled = depot.isSettled(
            world.getGameTime(),
            SETTLE_TICKS
        );
        MetroState state = MetroState.of(world);
        state.setHeldTarget(pos, depot.target());
        if (depot.target() == 0) {
            depot.route().clear();
            return DepotReport.OFF;
        }

        if (world.getGameTime() < depot.collectingUntil()) {
            return DepotReport.SPACING;
        }

        Direction facing = depot.getBlockState().getValue(CirculationBlock.FACING);
        BlockPos rail = departureRail(world, pos, facing);
        if (rail == null) {
            return DepotReport.NO_RAIL;
        }
        MetroConfig config = MmsMetro.config();
        PathKey key = new PathKey(rail, facing);
        RailPath path = state.bakedPath(key);
        DepotReport full = path == null ? null : fullReport(state, depot, path, config);
        if (full != null) {
            state.holdPath(pos, key, depot.target());
            depot.route().clear();
            return full;
        }
        TrainParts parts = depot.isFree()
            ? new TrainParts(config.trainCars(), true)
            : TrainParts.fit(depot, config.trainCars());
        if (parts == null || (!depot.isFree() && !hasFuel(depot))) {
            return DepotReport.NO_ITEMS;
        }
        if (!settled && !parts.isFull(config.trainCars())) {
            return DepotReport.GATHERING;
        }
        wake(world, pos);

        if (path == null) {
            if (!isRouteLoaded(world, depot, key)) {
                return DepotReport.PREPARING;
            }
            path = state.pathLoaded(key);
            if (path == null) {
                return DepotReport.NO_RAIL;
            }
            full = fullReport(state, depot, path, config);
        }
        state.holdPath(pos, key, depot.target());
        if (full != null) {
            return full;
        }
        RoundTrip trip = tripFrom(state, path, config);
        if (isSingleTrack(state, trip.outward()) && isOccupied(state, trip)) {
            return DepotReport.SINGLE_TRACK;
        }
        if (isExpecting(state, pos) || isFaced(state, path, trainLength(config))) {
            return DepotReport.SPACING;
        }
        if (!isSpaced(state, trip, path, lineLimit(state, pos, depot.target(), trip, config), config)) {
            return DepotReport.SPACING;
        }
        if (!ConsistManager.hasRoom(world, path, parts.cars(), config)) {
            return DepotReport.NO_ROOM;
        }
        release(world, depot, path, parts, config);
        return DepotReport.RELEASING;
    }

    // Trains an automatic block would keep running, or 0 while its line is not baked yet.
    public static int automaticTrains(ServerLevel world, BlockPos pos) {
        MetroState state = MetroState.of(world);
        HeldLine line = state.heldLines().get(pos);
        RailPath path = line == null ? null : state.bakedPath(line.path());
        return path == null ? 0 : tripFrom(state, path, MmsMetro.config()).directionTrains();
    }

    // Wakes the block that released a removed train and every block on its line, since any of them may replace it.
    static void wakeLine(ServerLevel world, MetroState state, Consist train) {
        if (train.depot() != null) {
            wake(world, train.depot());
        }
        state.heldLines().forEach((pos, line) -> {
            RailPath path = state.bakedPath(line.path());
            if (path != null && tripFrom(state, path, MmsMetro.config()).carries(state, train)) {
                wake(world, pos);
            }
        });
    }

    // The runs of a train released at the start of a path.
    private static RoundTrip tripFrom(MetroState state, RailPath path, MetroConfig config) {
        int cars = config.trainCars();
        double headArc = Math.min((cars - 1) * Consist.CAR_SPACING, path.length());
        return RoundTrip.from(state, path, headArc, cars);
    }

    // Why no train is due, counting the block's own trains and every train on its line, or null when one is.
    private static DepotReport fullReport(MetroState state, CirculationBlockEntity depot, RailPath path, MetroConfig config) {
        BlockPos pos = depot.getBlockPos();
        RoundTrip trip = tripFrom(state, path, config);
        int own = depot.target() == AUTOMATIC ? trip.directionTrains() : depot.target();
        if (running(state, pos) >= own) {
            return DepotReport.FULL;
        }
        int onLine = 0;
        for (Consist train : state.trains()) {
            if (pos.equals(train.depot()) || trip.carries(state, train)) {
                onLine++;
            }
        }
        return onLine >= lineLimit(state, pos, depot.target(), trip, config) ? DepotReport.LINE_FULL : null;
    }

    // Most trains the blocks of a line run together: what legacy circulation would, more if their own numbers ask for it, but no more than fit at the headway.
    private static int lineLimit(MetroState state, BlockPos pos, int target, RoundTrip trip, MetroConfig config) {
        int asked = Math.max(0, target);
        for (Map.Entry<BlockPos, HeldLine> entry : state.heldLines().entrySet()) {
            RailPath path = state.bakedPath(entry.getValue().path());
            if (!entry.getKey().equals(pos) && path != null && trip.sharesLine(tripFrom(state, path, config))) {
                asked += Math.max(0, entry.getValue().target());
            }
        }
        int fitting = (int) (trip.length() / (trainLength(config) + config.headway));
        return Math.max(1, Math.min(fitting, Math.max(asked, trip.lineTrains())));
    }

    private static double trainLength(MetroConfig config) {
        return config.trainCars() * Consist.CAR_SPACING;
    }

    // Spawns the train, paying for it from the block unless it is free.
    private static void release(ServerLevel world, CirculationBlockEntity depot, RailPath path, TrainParts parts, MetroConfig config) {
        Consist train = ConsistManager.spawn(world, path, parts.cars(), config, depot.isFree(), parts.tailFurnace());
        if (!depot.isFree()) {
            train.setPaid(parts.furnaces());
            parts.takeFrom(depot);
            train.addFuel(takeFuel(depot));
        }
        train.setOwner(depot.owner());
        train.setDepot(depot.getBlockPos());
        train.scheduleRedraw(ConsistManager.REDRAW_DELAY);
        depot.released(world.getGameTime() + RELEASE_TICKS);
    }

    // The nearest rail beside a block that runs the way the block faces, or null.
    private static BlockPos departureRail(ServerLevel world, BlockPos pos, Direction facing) {
        BlockPos best = null;
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            if ((best == null || near.distSqr(pos) < best.distSqr(pos))
                && world.hasChunk(near.getX() >> 4, near.getZ() >> 4)
                && RailPath.railExits(world, near).contains(facing)) {
                best = near.immutable();
            }
        }
        return best;
    }

    // True once every chunk the line runs through is loaded, asking for the missing ones.
    private static boolean isRouteLoaded(ServerLevel world, CirculationBlockEntity depot, PathKey key) {
        LongSet route = depot.route();
        LongSet missing = RailPath.missingChunks(world, key.origin(), key.dir(), RailPath.MAX_NODES);
        if (missing.isEmpty()) {
            route.clear();
            return true;
        }
        boolean renew = world.getGameTime() % ROUTE_RENEWAL == 0;
        for (long chunk : missing) {
            if (route.add(chunk) && !renew) {
                load(world, chunk);
            }
        }
        if (renew) {
            route.forEach(chunk -> load(world, chunk));
        }
        return false;
    }

    // Asks for a chunk of a line for a while, without waiting for it.
    static void load(ServerLevel world, long chunk) {
        world.getChunkSource().addTicketWithRadius(ModTickets.ROUTE, ChunkPos.unpack(chunk), 1);
    }

    // True when the way back reuses the rails of a run in the other direction, so two trains would meet head-on.
    private static boolean isSingleTrack(MetroState state, RoundTrip.Leg run) {
        RailPath back = run.next() == null ? null : state.bakedPath(run.next());
        if (back == null) {
            return false;
        }
        double middle = (run.from() + run.to()) / 2.0;
        for (double arc : back.arcsOnTrack(run.path().nodeAt(middle))) {
            if (!headSameWay(run.path(), middle, back, arc)) {
                return true;
            }
        }
        return false;
    }

    // True when two paths run in roughly the same direction at the given arcs.
    private static boolean headSameWay(RailPath a, double arcA, RailPath b, double arcB) {
        return Math.abs(Mth.wrapDegrees(a.sample(arcA).yaw() - b.sample(arcB).yaw())) < 90.0;
    }

    // True when any train stands on a path of the trip.
    private static boolean isOccupied(MetroState state, RoundTrip trip) {
        for (Consist train : state.trains()) {
            BlockPos head = BlockPos.containing(train.leadPos());
            for (RoundTrip.Leg leg : trip.legs()) {
                if (!leg.path().arcsOnTrack(head).isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isFaced(MetroState state, RailPath path, double trainLength) {
        double end = path.length();
        for (PathJunction junction : path.junctions()) {
            if (junction.arc() > trainLength) {
                end = Math.min(end, junction.arc());
            }
        }

        for (Consist train : state.trains()) {
            if (train.faces(path, end)) {
                return true;
            }
        }

        return false;
    }

    // True when every train ahead of the block, whoever released it, is far enough to spread the line's trains evenly.
    private static boolean isSpaced(MetroState state, RoundTrip trip, RailPath path, int trains, MetroConfig config) {
        double gap = Math.max(config.headway, trip.length() / trains - trainLength(config));
        for (Consist train : state.trains()) {
            RailPath other = train.path();
            for (double arc : path.arcsOnTrack(other.nodeAt(train.headArc()))) {
                double tail = arc - (train.carCount() - 1) * Consist.CAR_SPACING;
                if (tail < gap && headSameWay(path, arc, other, train.headArc())) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean hasFuel(Container container) {
        return container.countItem(Items.COAL) + container.countItem(Items.COAL_BLOCK) > 0;
    }

    // Takes one coal block, or the coal at hand up to its worth, and returns its burn ticks.
    private static int takeFuel(Container container) {
        if (container.countItem(Items.COAL_BLOCK) > 0) {
            TrainParts.take(container, Items.COAL_BLOCK, 1);
            return Fuel.burnTicks(Items.COAL_BLOCK.getDefaultInstance());
        }
        int coal = Math.min(COAL_PER_TRAIN, container.countItem(Items.COAL));
        TrainParts.take(container, Items.COAL, coal);
        return coal * Fuel.burnTicks(Items.COAL.getDefaultInstance());
    }
}
