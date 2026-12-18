package info.mudbourn.mmsmetro.train;

import info.mudbourn.mmsmetro.util.MetroAlerts;
import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.entity.StationBlockEntity;
import info.mudbourn.mmsmetro.block.entity.TerminusMode;
import info.mudbourn.mmsmetro.config.MetroConfig;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import info.mudbourn.mmsmetro.item.MetroSpawnerItem;
import info.mudbourn.mmsmetro.path.PathKey;
import info.mudbourn.mmsmetro.path.PathStation;
import info.mudbourn.mmsmetro.path.RailPath;
import info.mudbourn.mmsmetro.registry.ModEntities;
import info.mudbourn.mmsmetro.station.StationIndex;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

// Ticks the saved trains of each world and spawns, lists and removes them.
public final class ConsistManager {

    // Ticks to wait after a teleport or a circulate spawn before redrawing, so the client has the chunks.
    static final int REDRAW_DELAY = 20;

    // Blocks a player must jump in one tick for the move to count as a teleport.
    private static final double TELEPORT_DISTANCE = 16.0;

    // Where each player was last tick, to spot teleports.
    private record Sighting(ServerLevel world, Vec3 pos) {
    }

    private static final Map<UUID, Sighting> LAST_SEEN = new HashMap<>();

    public static void init() {
        ServerTickEvents.END_LEVEL_TICK.register(ConsistManager::tickWorld);
        ServerTickEvents.END_SERVER_TICK.register(ConsistManager::watchTeleports);
        AttackEntityCallback.EVENT.register(ConsistManager::onAttack);
        ServerEntityEvents.ENTITY_LOAD.register(LegacyCars::onLoad);
        ServerLifecycleEvents.SERVER_STARTED.register(MetroState::migrateStrays);
        ServerLifecycleEvents.SERVER_STOPPING.register(ConsistManager::despawnAllViews);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            LegacyCars.clear();
            LAST_SEEN.clear();
            TrainTickets.clear();
        });
    }

    // Left-clicking a car with the spawner removes its whole train, swing cancelled.
    private static InteractionResult onAttack(Player player, Level world, InteractionHand hand,
                                         Entity entity, EntityHitResult hit) {
        if (!(entity instanceof MetroCarEntity car)
            || !(player.getItemInHand(hand).getItem() instanceof MetroSpawnerItem)) {
            return InteractionResult.PASS;
        }

        if (world instanceof ServerLevel serverWorld) {
            boolean removed = MetroState.of(serverWorld).removeTrain(car.getConsistId());
            car.discard();
            player.sendOverlayMessage(Component.literal(removed ? "Removed the train." : "Removed the car."));
        }
        return InteractionResult.SUCCESS;
    }

    public static boolean isOutOfService(ServerLevel world, MetroCarEntity car) {
        Consist train = MetroState.of(world).train(car.getConsistId());
        return train != null && train.yard() != null;
    }

    // Fuels or switches a furnace car for a player's right-click; true when the click was used.
    public static boolean useFurnace(ServerLevel world, MetroCarEntity car, Player player, InteractionHand hand) {
        Consist train = MetroState.of(world).train(car.getConsistId());
        if (train == null) {
            return false;
        }
        ItemStack held = player.getItemInHand(hand);
        int burn = Fuel.burnTicks(held);
        if (burn > 0) {
            if (!train.addFuel(burn)) {
                player.sendOverlayMessage(Component.translatable("message.mms_metro.furnace_full"));
                return true;
            }
            if (!player.getAbilities().instabuild) {
                held.shrink(1);
            }
            player.sendOverlayMessage(Component.translatable("message.mms_metro.furnace_fuelled"));
            return true;
        }
        boolean sneakToggle = player.isSecondaryUseActive() && held.isEmpty();
        if (sneakToggle || ridesBesidePilot(player, car, train)) {
            if (!(player instanceof ServerPlayer server) || !train.canPilot(server)) {
                player.sendOverlayMessage(Component.translatable("message.mms_metro.furnace_locked"));
                return true;
            }
            boolean on = train.toggleFurnace();
            player.sendOverlayMessage(Component.translatable(on ? "message.mms_metro.furnace_on" : "message.mms_metro.furnace_off"));
            return true;
        }
        return false;
    }

    // True when the player sits in the car next to the pilot car they clicked.
    private static boolean ridesBesidePilot(Player player, MetroCarEntity pilot, Consist train) {
        return pilot.getCarIndex() == train.pilotIndex()
            && player.getVehicle() instanceof MetroCarEntity seat
            && seat.getConsistId().equals(pilot.getConsistId())
            && seat.getCarIndex() == train.driverIndex();
    }

    // Breaks a car of a parked train for a player: a passenger car alone, or the whole train for a furnace car or a sneaking hit, handing back what it cost outside creative.
    public static void breakCar(ServerLevel world, MetroCarEntity car, Player player) {
        Consist train = MetroState.of(world).train(car.getConsistId());
        if (train == null || !train.isParked()) {
            player.sendOverlayMessage(Component.translatable("message.mms_metro.not_parked"));
            return;
        }
        if (!train.canBreak((ServerPlayer) player)) {
            player.sendOverlayMessage(Component.translatable("message.mms_metro.not_breakable"));
            return;
        }
        boolean whole = train.isFurnaceCar(car.getCarIndex()) || player.isSecondaryUseActive();
        int minecarts = whole ? train.carCount() : 1;
        int chains = whole ? train.carCount() - 1 : Math.min(1, train.carCount() - 1);
        int furnaces = whole ? train.furnaceCost() : 0;
        boolean refund = train.isPaid() && !player.getAbilities().instabuild;
        if (whole || train.removeCar(car.getCarIndex())) {
            MetroState.of(world).removeTrain(train.id());
        }
        if (refund) {
            drop(world, car, Items.MINECART, minecarts);
            drop(world, car, Items.IRON_CHAIN, chains);
            drop(world, car, Items.BLAST_FURNACE, furnaces);
        }
        car.discard();
    }

    // Drops an amount of one item where a car stood, in stacks.
    private static void drop(ServerLevel world, MetroCarEntity car, Item item, int amount) {
        for (int left = amount; left > 0; left -= 64) {
            car.spawnAtLocation(world, new ItemStack(item, Math.min(64, left)));
        }
    }

    // The saved trains of a world.
    public static Collection<Consist> trains(ServerLevel world) {
        return MetroState.of(world).trains();
    }

    // The baked path leading from a rail in the facing direction, else the opposite one, or null when there is none.
    public static RailPath pathFrom(ServerLevel world, BlockPos rail, Direction facing) {
        MetroState state = MetroState.of(world);
        RailPath path = state.pathFor(new PathKey(rail.immutable(), facing));
        return path != null ? path : state.pathFor(new PathKey(rail.immutable(), facing.getOpposite()));
    }

    // True when a train fits at the start of a path with its cars at full spacing and clear of other trains.
    public static boolean hasRoom(ServerLevel world, RailPath path, int cars, MetroConfig config) {
        double headArc = (cars - 1) * Consist.CAR_SPACING;
        double ring = path.length() - path.loopStartArc();
        boolean fits = path.isLoop() ? ring >= cars * Consist.CAR_SPACING : path.length() >= headArc;
        return fits && !arcOccupied(MetroState.of(world), path, headArc, cars, config);
    }

    // Spawns a train at the start of a path that has room for it, full and running when fuelled and parked when not.
    public static Consist spawn(ServerLevel world, RailPath path, int cars, MetroConfig config, boolean fuelled,
                                boolean tailFurnace) {
        double headArc = (cars - 1) * Consist.CAR_SPACING;
        return createTrain(MetroState.of(world), path, headArc, cars, config, fuelled, tailFurnace);
    }

    // Creates a train on a baked path with its lead at headArc and seats its views.
    static Consist createTrain(MetroState state, RailPath path, double headArc, int cars, MetroConfig config,
                               boolean fuelled, boolean tailFurnace) {
        Consist consist = new Consist(UUID.randomUUID(), config, path, headArc, cars);
        consist.installFurnace(fuelled, tailFurnace);
        state.addTrain(consist);
        consist.syncViews();
        return consist;
    }

    // Strips a line's display name to its id: every character that is not a Roman letter or digit removed.
    public static String lineId(String lineName) {
        return lineName.replaceAll("[^A-Za-z0-9]", "");
    }

    // Circulates a line by seeding trains evenly over the stops from each terminal, every other stop when trains is 0, reporting to the source; returns the trains placed, or -1 when it refused after reporting why.
    public static int circulate(CommandSourceStack source, String lineId, int trains, int cars, MetroConfig config) {
        ServerLevel world = source.getLevel();
        List<BlockPos> stations = StationIndex.stationsOnLine(world, lineId);
        if (stations.isEmpty()) {
            return 0;
        }
        List<BlockPos> terminals = terminalStations(world, stations);
        Set<String> terminalNames = new LinkedHashSet<>();
        for (BlockPos terminal : terminals) {
            if (world.getBlockEntity(terminal) instanceof StationBlockEntity station) {
                terminalNames.add(station.getStationName());
            }
        }
        if (terminalNames.size() > 2) {
            source.sendFailure(MetroAlerts.line(MetroAlerts.Tag.ERROR, "Line '" + lineId + "' has " + terminalNames.size()
                + " terminal stations (" + String.join(", ", terminalNames) + "); a line can have at most two. Not circulating."));
            return -1;
        }
        MetroState state = MetroState.of(world);
        String lineName = lineId;
        List<Circulation.Launcher> launchers = new ArrayList<>();
        for (BlockPos terminal : terminals) {
            if (!(world.getBlockEntity(terminal) instanceof StationBlockEntity station)) {
                continue;
            }
            Circulation.Launcher launcher = launcherAt(state, world, terminal, station, cars, config);
            if (launcher != null) {
                launchers.add(launcher);
                if (!station.getLineName().isEmpty()) {
                    lineName = station.getLineName();
                }
            }
        }
        if (launchers.isEmpty()) {
            return 0;
        }
        int spots = Circulation.spots(launchers);
        int wanted = trains > 0 ? trains : (spots + Circulation.SPACING_STOPS - 1) / Circulation.SPACING_STOPS;
        int spawned = Circulation.seed(state, launchers, wanted, cars, config);
        String name = lineName;
        source.sendSuccess(() -> MetroAlerts.line(MetroAlerts.Tag.LINE, "Circulating " + name + ": " + spawned + " trains placed over "
            + spots + " stops (" + launchers.size() + " terminals)."), false);
        return spawned;
    }

    // The line's stations marked terminus, or its two farthest-apart stations when none is marked.
    private static List<BlockPos> terminalStations(ServerLevel world, List<BlockPos> stations) {
        List<BlockPos> marked = new ArrayList<>();
        for (BlockPos pos : stations) {
            if (world.getBlockEntity(pos) instanceof StationBlockEntity station && station.isTerminus()) {
                marked.add(pos);
            }
        }
        if (!marked.isEmpty()) {
            return marked;
        }
        BlockPos[] ends = terminals(stations);
        return ends[0].equals(ends[1]) ? List.of(ends[0]) : List.of(ends[0], ends[1]);
    }

    // A terminal's launcher: the path toward its Next Station and the seed arcs from the terminal.
    private static Circulation.Launcher launcherAt(MetroState state, ServerLevel world, BlockPos terminal,
            StationBlockEntity station, int cars, MetroConfig config) {
        BlockPos rail = railNearStation(world, terminal);
        if (rail == null) {
            return null;
        }
        RailPath built = buildFromTerminal(world, terminal, rail);
        if (built == null) {
            return null;
        }
        RailPath path = state.pathFor(built.key());
        if (path == null) {
            return null;
        }
        double headArc = Math.min((cars - 1) * Consist.CAR_SPACING, path.length());
        List<PathStation> stops = Circulation.stopsAhead(path, headArc, station.getStationName());
        if (stops.isEmpty()) {
            return null;
        }
        return new Circulation.Launcher(path, Circulation.seedArcs(path, headArc, stops));
    }

    // The two ends of a line: the start terminal and the opposite terminal.
    private static BlockPos[] terminals(List<BlockPos> stations) {
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (BlockPos pos : stations) {
            minX = Math.min(minX, pos.getX());
            maxX = Math.max(maxX, pos.getX());
            minZ = Math.min(minZ, pos.getZ());
            maxZ = Math.max(maxZ, pos.getZ());
        }
        boolean northSouth = (maxZ - minZ) >= (maxX - minX);
        BlockPos start = stations.get(0);
        BlockPos opposite = stations.get(0);
        for (BlockPos pos : stations) {
            if (northSouth ? pos.getZ() > start.getZ() : pos.getX() < start.getX()) {
                start = pos;
            }
            if (northSouth ? pos.getZ() < opposite.getZ() : pos.getX() > opposite.getX()) {
                opposite = pos;
            }
        }
        return new BlockPos[]{start, opposite};
    }

    public static List<Direction> headingsAt(ServerLevel world, BlockPos station) {
        BlockPos rail = railNearStation(world, station);
        return rail == null
            ? Direction.Plane.HORIZONTAL.stream().toList()
            : RailPath.railExits(world, rail);
    }

    private static BlockPos railNearStation(ServerLevel world, BlockPos station) {
        for (int dy = 0; dy >= -2; dy--) {
            BlockPos rail = scanRailLayer(world, station, dy);
            if (rail != null) {
                return rail;
            }
        }
        for (int dy = 1; dy <= 2; dy++) {
            BlockPos rail = scanRailLayer(world, station, dy);
            if (rail != null) {
                return rail;
            }
        }
        return null;
    }

    private static BlockPos scanRailLayer(ServerLevel world, BlockPos station, int dy) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos candidate = station.offset(dx, dy, dz);
                if (BaseRailBlock.isRail(world, candidate)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static RailPath buildFromTerminal(ServerLevel world, BlockPos terminal, BlockPos terminalRail) {
        StationBlockEntity station = world.getBlockEntity(terminal) instanceof StationBlockEntity be ? be : null;
        RailPath best = null;
        boolean bestHeaded = false;
        for (Direction exit : RailPath.railExits(world, terminalRail)) {
            RailPath path = RailPath.build(world, terminalRail, exit, RailPath.MAX_NODES);
            boolean headed = station != null && leavesTerminal(path, exit, station);
            if (best == null || (headed && !bestHeaded) || (headed == bestHeaded && path.length() > best.length())) {
                best = path;
                bestHeaded = headed;
            }
        }
        return best != null && best.length() > 0.0 ? best : null;
    }

    private static boolean leavesTerminal(RailPath path, Direction exit, StationBlockEntity terminal) {
        return terminal.getTerminusMode() == TerminusMode.ONE_WAY
            ? exit != terminal.getTurnedHeading()
            : headsToNext(path, terminal);
    }

    private static boolean headsToNext(RailPath path, StationBlockEntity terminal) {
        String own = stationKey(terminal.getStationName());
        String next = stationKey(terminal.getNextStation());
        if (next.isEmpty()) {
            return false;
        }
        for (PathStation stop : path.stations()) {
            String name = stationKey(stop.name());
            if (!name.equals(own)) {
                return name.startsWith(next);
            }
        }
        return false;
    }

    // A station name lowercased with every character that is not a Roman letter or digit removed.
    private static String stationKey(String name) {
        return lineId(name).toLowerCase(Locale.ROOT);
    }

    // True when a train already sits within a car spacing of any point a new train would occupy along the path.
    static boolean arcOccupied(MetroState state, RailPath path, double headArc, int cars, MetroConfig config) {
        double clearance = Consist.CAR_SPACING;
        for (int i = 0; i < cars; i++) {
            Vec3 point = path.sample(Math.max(0.0, headArc - i * Consist.CAR_SPACING)).pos();
            for (Consist train : state.trains()) {
                if (train.anyCarWithin(point, clearance)) {
                    return true;
                }
            }
        }
        return false;
    }

    // Removes every ownerless train serving the line, returning how many trains were removed.
    public static int removeByLine(ServerLevel world, String lineId) {
        return removeOwnerless(world, train -> lineId(train.lineName()).equalsIgnoreCase(lineId));
    }

    private static int removeOwnerless(ServerLevel world, Predicate<Consist> match) {
        MetroState state = MetroState.of(world);
        List<UUID> ids = new ArrayList<>();
        for (Consist consist : state.trains()) {
            if (!consist.hasOwner() && match.test(consist)) {
                ids.add(consist.id());
            }
        }
        for (UUID id : ids) {
            state.removeTrain(id);
        }
        return ids.size();
    }

    // Line ids of the trains in a world, or only of the ownerless ones, for command autocomplete.
    public static Set<String> activeLineIds(ServerLevel world, boolean ownerlessOnly) {
        Set<String> ids = new LinkedHashSet<>();
        for (Consist consist : MetroState.of(world).trains()) {
            String id = lineId(consist.lineName());
            if (!id.isEmpty() && !(ownerlessOnly && consist.hasOwner())) {
                ids.add(id);
            }
        }
        return ids;
    }

    public static BlockPos findRail(Level world, BlockPos base) {
        BlockPos[] candidates = {base, base.below(), base.below(2)};
        for (BlockPos candidate : candidates) {
            if (BaseRailBlock.isRail(world, candidate)) {
                return candidate;
            }
        }
        return null;
    }

    // Removes every ownerless train and any loaded car without a train, returning the number of trains removed.
    public static int removeAll(ServerLevel world) {
        MetroState state = MetroState.of(world);
        int removed = removeOwnerless(world, train -> true);
        for (MetroCarEntity car : world.getEntities(ModEntities.METRO_CAR, car -> state.train(car.getConsistId()) == null)) {
            car.discard();
        }
        return removed;
    }

    // Removes the ownerless train with the car nearest a position, loaded or not.
    public static boolean removeNearest(ServerLevel world, Vec3 pos) {
        MetroState state = MetroState.of(world);
        Consist nearest = null;
        double best = Double.MAX_VALUE;
        for (Consist consist : state.trains()) {
            double distance = consist.nearestCarSq(pos);
            if (!consist.hasOwner() && distance < best) {
                best = distance;
                nearest = consist;
            }
        }
        if (nearest == null) {
            return false;
        }
        return state.removeTrain(nearest.id());
    }

    // Rebakes the paths of every train, or only of the trains on one line, returning how many paths were marked.
    public static int rebake(ServerLevel world, String lineId) {
        MetroState state = MetroState.of(world);
        int marked = state.markAllDirty(lineId);
        state.rebakeDirty(false);
        return marked;
    }

    // Removes every view before the server stops, leaving non-player riders in the world.
    private static void despawnAllViews(MinecraftServer server) {
        for (ServerLevel world : server.getAllLevels()) {
            MetroState state = MetroState.peek(world);
            if (state != null) {
                for (Consist consist : state.trains()) {
                    consist.despawnViews();
                }
            }
        }
    }

    // Dismounts non-player riders from the views of a world, keeping the views.
    public static void dismountMobs(ServerLevel world) {
        MetroState state = MetroState.peek(world);
        if (state != null) {
            for (Consist consist : state.trains()) {
                consist.dismountMobs();
            }
        }
    }

    // Redraws a train a player reports as broken, only once the whole train is inside that player's simulation distance.
    public static void redraw(ServerLevel world, UUID id, Vec3 playerPos) {
        MetroState state = MetroState.peek(world);
        Consist train = state == null ? null : state.train(id);
        int chunks = world.getServer().getPlayerList().getSimulationDistance();
        if (train != null && train.allCarsWithinChunks(playerPos, chunks)) {
            train.redraw();
        }
    }

    // Schedules a redraw of every train near a player who changed world or jumped far in one tick.
    private static void watchTeleports(MinecraftServer server) {
        Map<UUID, Sighting> seen = new HashMap<>();
        int chunks = server.getPlayerList().getSimulationDistance();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel world = player.level();
            Vec3 pos = player.position();
            Sighting last = LAST_SEEN.get(player.getUUID());
            seen.put(player.getUUID(), new Sighting(world, pos));
            if (last == null || player.getVehicle() instanceof MetroCarEntity) {
                continue;
            }
            if (last.world() == world && last.pos().distanceToSqr(pos) < TELEPORT_DISTANCE * TELEPORT_DISTANCE) {
                continue;
            }
            MetroState state = MetroState.peek(world);
            if (state == null) {
                continue;
            }
            for (Consist consist : state.trains()) {
                if (consist.anyCarWithinChunks(pos, chunks)) {
                    consist.scheduleRedraw(REDRAW_DELAY);
                }
            }
        }
        LAST_SEEN.clear();
        LAST_SEEN.putAll(seen);
    }

    private static void tickWorld(ServerLevel world) {
        MetroState state = LegacyCars.hasPending(world) ? MetroState.of(world) : MetroState.peek(world);
        if (state == null) {
            return;
        }
        LegacyCars.migrate(world, state);
        TrainTickets.update(world, state.trains());
        if (state.trains().isEmpty()) {
            return;
        }

        state.grid().rebuild(state.trains());
        for (Consist consist : new ArrayList<>(state.trains())) {
            consist.tick();

            if (!state.hasTrain(consist)) {
                continue;
            }

            consist.syncViews();
            consist.tickRedraw(world.getServer().getPlayerList().getSimulationDistance());
        }
        state.rebakeIfDue();
        state.setDirty();
    }
}
