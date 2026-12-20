package info.mudbourn.mmsmetro.train;

import info.mudbourn.mmsmetro.config.MetroConfig;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import info.mudbourn.mmsmetro.path.PathBump;
import info.mudbourn.mmsmetro.path.PathJunction;
import info.mudbourn.mmsmetro.path.PathPoint;
import info.mudbourn.mmsmetro.path.PathKey;
import info.mudbourn.mmsmetro.path.PathReverse;
import info.mudbourn.mmsmetro.path.PathStation;
import info.mudbourn.mmsmetro.path.RailPath;
import info.mudbourn.mmsmetro.registry.ModEntities;
import info.mudbourn.mmsmetro.registry.ModSounds;
import info.mudbourn.mmsmetro.util.MetroAlerts;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import info.mudbourn.mmsmetro.block.AdminStationBlock;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

// One train as saved data: the lead advances by arc-length along a baked path, stops and dwells at each station, and followers trail at a fixed spacing; car entities are views of it.
public final class Consist {

    // Arc distance between neighbouring cars that seats each rear link on the next car's front hook, leaving a 1 pixel body gap.
    public static final double CAR_SPACING = 23.0 / 16.0;

    // Share of the top speed a train with one blast furnace reaches.
    private static final double SINGLE_FURNACE_SPEED = 0.7;

    // Candidate gaps tried when seating a follower's front hook on the car ahead.
    private static final int HOOK_STEPS = 24;

    private enum Phase { RUNNING, DWELLING }

    // How far ahead, in blocks, a train watches for a junction it may have to yield at.
    private static final double JUNCTION_SCAN = 48.0;

    // Distance, in blocks, a yielding train stops short of the junction node.
    private static final double JUNCTION_YIELD_GAP = 2.0;

    // Ticks the train holds after sounding its departure horn before it pulls out.
    private static final int DEPART_DELAY_TICKS = 60;

    // Fixed hold served when caught behind a train, in ticks.
    private static final int BUFFER_HOLD_TICKS = 200;

    // Shortest gap between two collision alerts from one train.
    private static final long COLLISION_ALERT_TICKS = 1200L;

    // Ticks a train may stand held before operators hear of it, long enough for a full queue at a terminus to clear.
    private static final int BLOCKAGE_TICKS = 2400;

    // Most trains followed when looking for a ring of trains blocking each other.
    private static final int BLOCKER_CHAIN = 64;

    // Wait reason of a train held by the one ahead of it.
    private static final String BEHIND_TRAIN = "behind a train";

    // Wait reason of a train giving way at a junction.
    private static final String YIELDING = "yielding at a junction";

    // Slack, in blocks, added to the blocker scan window.
    private static final double BLOCKER_REACH_MARGIN = 4.0;

    // Upper bound on stops walked when predicting visits.
    private static final int VISIT_SEARCH_STOPS = 64;

    // Distance, in blocks, within which a station counts as the one a dwelling train stands at.
    private static final double STATION_REACH = 1.5;
    // Blocks past the end of the track the train brakes toward, so it still rolls when it hits the end.
    private static final double DEAD_END_OVERRUN = 1.5;

    // Blocks after leaving a station during which a stop at the same block counts as calling there twice.
    private static final double SERVED_REACH = 3.0;

    private static final double RETURN_DISTANCE = 48.0;

    private static final int COLLECT_TICKS = 40;

    private static final double YARD_REACH = 512.0;

    private static final int YARD_INTERVAL = 3;

    private static final int SIGNAL_INTERVAL = 10;

    private static final int SIGNAL_MARGIN = 20;

    // Blocks from a terminus within which an inbound train makes a departure skip its spacing hold.
    private static final double INBOUND_REACH = 64.0;

    // Ticks between a dwelling train's fuel checks at its station.
    private static final int STATION_REFUEL_INTERVAL = 10;

    // Top speed in blocks per tick of a train pushed by hand.
    private static final double MANUAL_MAX_SPEED = 0.1;

    // Speed gained per tick while the driver holds forward or back.
    private static final double MANUAL_ACCELERATION = 0.01;

    // Speed lost per tick while a pushed train coasts without input.
    private static final double MANUAL_FRICTION = 0.004;

    // Blocks before the end of the path at which a pushed train looks for track beyond it.
    private static final double EXTEND_MARGIN = 12.0;

    // Ticks to wait after a failed look for more track before trying again.
    private static final int EXTEND_RETRY_TICKS = 40;

    // Blocks the rebuilt path starts behind the tail, so the whole train stays on it.
    private static final double EXTEND_RUN_UP = 1.5;

    private final UUID id;

    private final MetroConfig config;

    private ServerLevel world;

    private MetroState state;

    private RailPath path;

    private int carCount;

    private MetroCarEntity[] views;

    // Chunk radius the car entity type is tracked within, matching its registered max tracking range.
    private static final int TRACKING_CHUNKS = 10;

    // Why the train is standing still this tick, or empty when it is moving or dwelling normally.
    private String waitReason = "";

    // True while a dwell has been extended because the track ahead is occupied.
    private boolean heldAtPlatform;

    // Consecutive ticks the train has stood waiting for the same kind of hold.
    private int stuckTicks;

    // Ticks left before a scheduled redraw fires, or zero when none is due.
    private int redrawIn;

    private boolean lost;

    private double firedThroughArc;

    private double headArc;

    private double speed;

    private Phase phase = Phase.RUNNING;

    // Block of the station the train last departed, so a rebound or rebaked stop beside it is not called again.
    private BlockPos lastServed;

    // Blocks run since leaving the last served station.
    private double sinceServed;

    private int dwellTimer;

    private boolean collecting;

    private int currentDwellTicks;

    private int nextStationIndex;

    private boolean reverseAfterDwell;

    private boolean called;

    private boolean signalled;

    private int holdTicks;

    private BlockPos yard;

    private String passedTerminal = "";

    private boolean approachBraking;

    private double easeStartArc;

    private double easeStartSpeed;

    private boolean ringCommitted;

    private boolean departing;

    private int departTimer;

    private int bufferHold;

    private long lastCollisionAlert = -COLLISION_ALERT_TICKS;

    // Ticks between track scans while the train stands held behind a train or at a junction; staggered by id so held trains spread their scans.
    private static final int IDLE_SCAN_TICKS = 5;
    private double heldBlockerArc = Double.POSITIVE_INFINITY;
    private double heldJunctionArc = Double.POSITIVE_INFINITY;
    private double heldAtArc = Double.NaN;

    // True once the train this one is buffered behind has moved off during the current hold.
    private boolean blockageCleared;

    // The train found blocking the track ahead by the last headway check, or null when the line was clear.
    private Consist blocker;

    // Arc on this path of the blocking car found by the last headway check.
    private double blockerCarArc = Double.POSITIVE_INFINITY;

    // Rail of the junction this train holds at until the single track to its terminus is free, or null.
    private BlockPos throatHold;

    // True while the train backs out of a terminus throat to let a departing train pass.
    private boolean backingOut;

    private String currentLine = "";

    private String currentDirection = "";

    private int currentLineColor = 0xFFF5A623;

    private String announcement = "";

    // True when the train has a furnace car.
    private boolean furnaces;

    // True when the train has a furnace car at both ends, false when it has only one.
    private boolean tailFurnace;

    // True once the train depends on a furnace car; trains from before furnace cars never are, so they always run.
    private boolean gated;

    // True when the train was bought with a wrench in survival, so breaking it returns its parts.
    private boolean paid;

    // Player who placed the train with a wrench, or null for a command train that only operators pilot.
    private UUID owner;

    // The circulation block that released the train, or null.
    private BlockPos depot;

    // True when the car bodies face against the path, toggled by each turn-around so cars never spin.
    private boolean flipped;

    // Blast furnaces the train was bought with, handed back when the whole train is broken.
    private int furnaceCost;

    // Fuel left in the furnace car in ticks.
    private int fuel;

    // The furnace switch shared by both ends, set by refuelling and by the toggles.
    private boolean lit;

    // Signed speed in blocks per tick of a train pushed by hand, positive toward the head.
    private double manualSpeed;

    // Ticks left before a pushed train looks again for track beyond the end of its path.
    private int extendCooldown;

    public Consist(UUID id, MetroConfig config, RailPath path, double initialHeadArc, int carCount) {
        this.id = id;
        this.config = config;
        this.path = path;
        this.carCount = carCount;
        this.views = new MetroCarEntity[carCount];
        this.headArc = Math.min(initialHeadArc, path.length());
        this.nextStationIndex = firstStationAhead(this.headArc);
        this.firedThroughArc = this.headArc;
        adoptIdentityFromNextStation();
    }

    // Binds the train to the world and state it runs in.
    void attach(ServerLevel world, MetroState state) {
        this.world = world;
        this.state = state;
    }

    private void adoptIdentityFromNextStation() {
        adoptLineFromNextStation();
        applyTravelHeading();
    }

    private void adoptLineFromNextStation() {
        PathStation next = nextStation();
        if (next != null) {
            this.currentLine = next.line();
            this.currentLineColor = lineColorArgb(next.lineColor());
        }
    }

    private void applyTravelHeading() {
        String heading = this.path.headingName(this.headArc);
        if (!heading.isEmpty()) {
            this.currentDirection = heading;
        }
    }

    // Fixes the readout for the leg the train is pulling out onto.
    private void applyDepartureDirection(PathStation departed) {
        if (departed != null && !departed.direction().isEmpty()) {
            this.currentDirection = departed.direction();
            return;
        }
        applyTravelHeading();
    }

    // Sets the readout from the station behind the train, as if it had just left there.
    private void refreshDirection() {
        List<PathStation> stations = this.path.stations();
        int behind = this.nextStationIndex - 1;
        if (behind < 0 && this.path.isLoop()) {
            behind = stations.size() - 1;
        }
        applyDepartureDirection(behind >= 0 && behind < stations.size() ? stations.get(behind) : null);
    }

    // Maps a DyeColor name to an opaque ARGB int, defaulting to white.
    private static int lineColorArgb(String name) {
        DyeColor dye = DyeColor.byName(name, DyeColor.WHITE);
        return 0xFF000000 | (dye.getTextureDiffuseColor() & 0xFFFFFF);
    }

    public UUID id() {
        return this.id;
    }

    public int carCount() {
        return this.carCount;
    }

    // Grows the train to at least this many cars.
    void ensureCars(int count) {
        if (count > this.carCount) {
            MetroCarEntity[] grown = new MetroCarEntity[count];
            System.arraycopy(this.views, 0, grown, 0, this.views.length);
            this.views = grown;
            this.carCount = count;
        }
    }

    RailPath path() {
        return this.path;
    }

    int carCountForGrid() {
        return this.carCount;
    }

    Vec3 carPosForGrid(int index) {
        return this.path.sample(carArc(index)).pos();
    }

    double speedForGrid() {
        return Math.abs(this.speed) + Math.abs(this.manualSpeed);
    }

    // The line the train currently serves.
    public String lineName() {
        return this.currentLine;
    }

    public double headArc() {
        return this.headArc;
    }

    void setHeadArc(double arc) {
        this.headArc = Math.min(arc, this.path.length());
        this.firedThroughArc = this.headArc;
        this.nextStationIndex = firstStationAhead(this.headArc);
        refreshDirection();
    }

    boolean isDwelling() {
        return this.phase == Phase.DWELLING;
    }

    // The direction label the train currently shows.
    public String directionName() {
        return this.currentDirection;
    }

    // Length of the whole train along the track.
    private double trainLength() {
        return this.carCount * CAR_SPACING;
    }

    Vec3 leadPos() {
        return this.path.sample(this.headArc).pos();
    }

    // Squared distance from a point to the nearest car.
    double nearestCarSq(Vec3 point) {
        double best = Double.MAX_VALUE;
        for (int i = 0; i < this.carCount; i++) {
            best = Math.min(best, this.path.sample(carArc(i)).pos().distanceToSqr(point));
        }
        return best;
    }

    // True when any car sits within a box of the given half-size around a point.
    boolean anyCarWithin(Vec3 point, double clearance) {
        for (int i = 0; i < this.carCount; i++) {
            Vec3 pos = this.path.sample(carArc(i)).pos();
            if (Math.abs(pos.x - point.x) <= clearance
                && Math.abs(pos.y - point.y) <= clearance
                && Math.abs(pos.z - point.z) <= clearance) {
                return true;
            }
        }
        return false;
    }

    // One summary line for the list command.
    private int liveViews() {
        int live = 0;
        for (MetroCarEntity car : this.views) {
            if (car != null && !car.isRemoved()) {
                live++;
            }
        }
        return live;
    }

    public String describe() {
        return this.id.toString().substring(0, 8)
            + " at " + BlockPos.containing(this.path.sample(this.headArc).pos()).toShortString()
            + " " + summary();
    }

    // describe() without the id and position, for chat lines that show those separately.
    public String summary() {
        return "line=" + (this.currentLine.isEmpty() ? "-" : this.currentLine)
            + " cars=" + liveViews() + "/" + this.carCount
            + " " + this.phase.name().toLowerCase()
            + " arc=" + Math.round(this.headArc) + "/" + Math.round(this.path.length())
            + (this.lost ? " LOST (track removed under the train)" : "")
            + (stuckSeconds() > 0 ? " waiting " + stuckSeconds() + "s (" + this.waitReason + ")" : "");
    }

    void installFurnace(boolean fuelled, boolean tailFurnace) {
        this.furnaces = true;
        this.tailFurnace = tailFurnace;
        this.gated = true;
        this.fuel = fuelled ? Fuel.CAP : 0;
        this.lit = fuelled;
        this.flipped = !tailFurnace && startsThroughTerminus();
    }

    private boolean startsThroughTerminus() {
        List<PathStation> stations = this.path.stations();
        return !stations.isEmpty() && stations.get(0).through();
    }

    // True when the train was paid for in survival.
    public boolean isPaid() {
        return this.paid;
    }

    // Marks the train as paid for in survival with the blast furnaces it was built from.
    public void setPaid(int furnaceCost) {
        this.paid = true;
        this.furnaceCost = furnaceCost;
    }

    // True when a player placed the train or owns the circulation block that released it.
    boolean hasOwner() {
        return this.owner != null;
    }

    // Records the player who placed the train.
    public void setOwner(UUID owner) {
        this.owner = owner;
    }

    UUID owner() {
        return this.owner;
    }

    int fuel() {
        return this.fuel;
    }

    BlockPos yard() {
        return this.yard;
    }

    // Records the circulation block that released the train.
    void setDepot(BlockPos depot) {
        this.depot = depot;
    }

    // The circulation block that released the train, or null.
    BlockPos depot() {
        return this.depot;
    }

    // True when the player may take the train apart: a wrench-placed train, by its owner or any operator.
    public boolean canBreak(ServerPlayer player) {
        return this.owner != null && canPilot(player);
    }

    // True when the player may switch or drive the train: its owner, or any operator.
    public boolean canPilot(ServerPlayer player) {
        return Commands.LEVEL_GAMEMASTERS.check(player.permissions())
            || (this.owner != null && this.owner.equals(player.getUUID()));
    }

    // Blast furnaces handed back when the whole train is broken.
    public int furnaceCost() {
        return this.furnaceCost;
    }

    // True when the train may move: it never needed a furnace, or its furnace is on and has fuel.
    public boolean isPowered() {
        return !this.gated || (this.furnaces && this.lit && this.fuel > 0);
    }

    // Index of the pilot furnace car: the head, or the end of a one-furnace train that turned around and is pushed.
    public int pilotIndex() {
        return !this.tailFurnace && this.flipped ? this.carCount - 1 : 0;
    }

    // Index of the car next to the pilot, whose rider drives the train.
    public int driverIndex() {
        return pilotIndex() == 0 ? 1 : pilotIndex() - 1;
    }

    // True when the car at an index is a furnace car, the pilot or the tail furnace at the end.
    public boolean isFurnaceCar(int index) {
        return this.furnaces && (index == pilotIndex() || (this.tailFurnace && index == this.carCount - 1));
    }

    // True when the car at an index is the burning furnace: the tail one, so its smoke trails behind the riders, or the only one.
    public boolean isBurningCar(int index) {
        return this.furnaces && index == (this.tailFurnace ? this.carCount - 1 : pilotIndex());
    }

    // Top speed in blocks per tick, lower for a train with one blast furnace.
    private double topSpeed() {
        double top = this.config.speedPerTick();
        return this.furnaces && !this.tailFurnace ? top * SINGLE_FURNACE_SPEED : top;
    }

    // True when the train stands still and unpowered, so its cars can be broken.
    public boolean isParked() {
        return !isPowered() && this.speed <= 1.0e-4;
    }

    // Adds burn ticks up to the cap and switches the furnace on; false when it is already full.
    public boolean addFuel(int ticks) {
        if (!this.furnaces || this.fuel >= Fuel.CAP) {
            return false;
        }
        this.fuel = Math.min(Fuel.CAP, this.fuel + ticks);
        this.lit = true;
        return true;
    }

    // Flips the furnace switch and returns the new state.
    public boolean toggleFurnace() {
        this.lit = !this.lit;
        playFromPilot(this.lit ? ModSounds.FURNACE_ON : ModSounds.FURNACE_OFF, 1.0f);
        if (this.lit && this.phase != Phase.DWELLING) {
            refreshDirection();
            this.announcement = buildDepartAnnouncement();
        }
        return this.lit;
    }

    // Fills the furnace to the cap without touching its switch.
    void fillFuel() {
        if (this.furnaces) {
            this.fuel = Fuel.CAP;
        }
    }

    boolean removeCar(int index) {
        if (index < 0 || index >= this.carCount) {
            return this.carCount == 0;
        }
        MetroCarEntity[] next = new MetroCarEntity[this.carCount - 1];
        for (int i = 0; i < this.carCount; i++) {
            if (i != index) {
                next[i < index ? i : i - 1] = this.views[i];
            }
        }
        this.views = next;
        this.carCount--;
        for (int i = 0; i < next.length; i++) {
            if (next[i] != null) {
                next[i].setCarIndex(i);
            }
        }
        if (index == 0) {
            this.headArc = Math.max(0.0, this.headArc - CAR_SPACING);
        }
        if (this.phase == Phase.RUNNING) {
            this.nextStationIndex = firstStationAhead(this.headArc);
        }
        return this.carCount == 0;
    }

    // Tops the furnace car up from the station it dwells at: free from an infinite fuel station, else from fuel in the containers around it.
    private void refuelAtStation() {
        PathStation here = nextStation();
        if (here == null || this.fuel >= Fuel.CAP) {
            return;
        }
        BlockPos pos = here.pos();
        LevelChunk chunk = this.world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) {
            return;
        }
        if (chunk.getBlockState(pos).getBlock() instanceof AdminStationBlock) {
            fillFuel();
            return;
        }
        for (Direction side : Direction.values()) {
            BlockPos neighbor = pos.relative(side);
            LevelChunk holder = this.world.getChunkSource().getChunkNow(neighbor.getX() >> 4, neighbor.getZ() >> 4);
            if (holder != null && holder.getBlockEntity(neighbor) instanceof Container container) {
                drawFuel(container);
            }
        }
    }

    // Burns fuel items out of a container until the furnace car is full.
    private void drawFuel(Container container) {
        boolean changed = false;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            int burn = Fuel.burnTicks(stack);
            while (burn > 0 && !stack.isEmpty() && this.fuel + burn <= Fuel.CAP) {
                this.fuel += burn;
                changed = true;
                stack.shrink(1);
            }
        }
        if (changed) {
            container.setChanged();
        }
    }

    public void tick() {
        if (this.lost || this.path.length() <= 0.0) {
            return;
        }
        this.waitReason = "";
        if (isPowered() && this.furnaces) {
            this.fuel--;
        }
        if (isPowered()) {
            this.manualSpeed = 0.0;
        } else if (this.extendCooldown > 0) {
            this.extendCooldown--;
        }
        double lastHead = this.headArc;
        if (!isPowered() && this.speed <= 1.0e-4 && tickManual()) {
            keepFinite(lastHead);
            return;
        }
        if (this.phase == Phase.DWELLING) {
            tickDwell();
        } else {
            tickRunning();
        }
        keepFinite(lastHead);
        this.stuckTicks = this.waitReason.isEmpty() ? 0 : this.stuckTicks + 1;
    }

    // Puts the head back and stops the train if a tick left its arc or speed not a number.
    private void keepFinite(double lastHead) {
        if (!Double.isFinite(this.headArc)) {
            this.headArc = Double.isFinite(lastHead) ? lastHead : 0.0;
            this.speed = 0.0;
        }
        if (!Double.isFinite(this.speed)) {
            this.speed = 0.0;
        }
        if (!Double.isFinite(this.manualSpeed)) {
            this.manualSpeed = 0.0;
        }
        if (!Double.isFinite(this.easeStartArc) || !Double.isFinite(this.easeStartSpeed)) {
            this.easeStartArc = this.headArc;
            this.easeStartSpeed = this.config.accelPerTick();
        }
    }

    // Seconds the train has stood held by another train or a junction, 0 when it is not held.
    public int stuckSeconds() {
        return this.stuckTicks / 20;
    }

    // What is holding the train, or empty when nothing is.
    public String waitReason() {
        return this.waitReason;
    }

    // The block the lead car stands in.
    public BlockPos headBlock() {
        return BlockPos.containing(this.path.sample(this.headArc).pos());
    }

    // Marks the train stopped because its track no longer exists.
    void markLost() {
        this.lost = true;
        this.speed = 0.0;
    }

    // Moves the train onto a rebaked copy of its path, keeping the head on the same rail node.
    void rebased(RailPath old, RailPath fresh) {
        double mapped = fresh.arcMatching(old, this.headArc);
        if (Double.isNaN(mapped)) {
            markLost();
            return;
        }
        double shift = mapped - this.headArc;
        this.path = fresh;
        this.lost = false;
        this.headArc = mapped;
        this.easeStartArc += shift;
        this.firedThroughArc = mapped;
        this.nextStationIndex = this.phase == Phase.DWELLING
            ? stationIndexAt(mapped)
            : firstStationAhead(mapped);
        if (this.currentLine.isEmpty()) {
            adoptLineFromNextStation();
        }
        if (this.phase != Phase.DWELLING) {
            refreshDirection();
        }
    }

    private int stationIndexAt(double arc) {
        List<PathStation> stations = this.path.stations();
        for (int i = 0; i < stations.size(); i++) {
            if (Math.abs(stopArc(this.path, stations.get(i)) - arc) <= STATION_REACH) {
                return i;
            }
        }
        return firstStationAhead(arc);
    }

    private void tickRunning() {
        if (backOut()) {
            return;
        }

        if (this.bufferHold > 0) {
            this.bufferHold--;
            this.speed = 0.0;
            this.waitReason = BEHIND_TRAIN;
            if (this.blocker == null || this.blocker.speed > 1.0e-4 || !this.state.hasTrain(this.blocker)) {
                this.blockageCleared = true;
            }
            return;
        }

        PathStation target = nextStation();
        if (target != null && justServed(target)) {
            this.nextStationIndex++;
            target = nextStation();
        }
        double len = this.path.length();
        boolean wrap = wrappedTarget();
        double stationArc = wrap
            ? Double.POSITIVE_INFINITY
            : (target != null ? stopArc(this.path, target) : len);

        double blockerArc;
        double junctionArc;
        boolean held = this.speed <= 1.0e-4 && this.headArc == this.heldAtArc
            && (this.heldBlockerArc != Double.POSITIVE_INFINITY || this.heldJunctionArc != Double.POSITIVE_INFINITY);
        if (held && (this.world.getGameTime() + (this.id.hashCode() & 0xff)) % IDLE_SCAN_TICKS != 0) {
            blockerArc = this.heldBlockerArc;
            junctionArc = this.heldJunctionArc;
        } else {
            blockerArc = blockingTrainHoldArc();
            double throatArc = throatYieldArc();
            junctionArc = Math.min(junctionYieldArc(), throatArc);
            if (this.throatHold != null && this.blockerCarArc >= throatArc + JUNCTION_YIELD_GAP - 0.5) {
                blockerArc = Double.POSITIVE_INFINITY;
            }
            this.heldBlockerArc = blockerArc;
            this.heldJunctionArc = junctionArc;
            this.heldAtArc = this.headArc;
        }
        double targetArc = Math.min(stationArc, Math.min(blockerArc, junctionArc));
        boolean blockedByTrain = blockerArc <= junctionArc && blockerArc < stationArc;
        boolean yieldingJunction = !blockedByTrain && junctionArc < stationArc;
        double remaining = targetArc - this.headArc;

        boolean deadEnd = crashesAtEnd() && target == null && !wrap && !blockedByTrain && !yieldingJunction;
        double brakingDistance = (this.speed * this.speed) / (2.0 * this.config.accelPerTick())
            - (deadEnd ? DEAD_END_OVERRUN : 0.0);
        boolean powered = isPowered();
        boolean standing = this.speed <= 1.0e-4;
        boolean easeToStation = this.approachBraking && !blockedByTrain && !yieldingJunction && target != null && !wrap;
        if (!powered) {
            double decel = this.config.accelPerTick();
            if (remaining > 1.0e-6) {
                decel = Math.max(decel, (this.speed * this.speed) / (2.0 * remaining));
            }
            this.speed = Math.max(0.0, this.speed - decel);
        } else if (remaining <= brakingDistance) {
            this.speed = Math.max(0.0, this.speed - this.config.accelPerTick());
        } else if (easeToStation) {
            double span = Math.max(1.0e-3, stationArc - this.easeStartArc);
            double stopDist = Math.max(0.0, stationArc - this.headArc);
            double allowed = this.easeStartSpeed * Math.sqrt(stopDist / span);
            if (!Double.isFinite(allowed)) {
                allowed = topSpeed();
            }
            this.speed = Math.min(this.speed + this.config.accelPerTick(), Math.min(topSpeed(), allowed));
        } else {
            this.speed = Math.min(topSpeed(), this.speed + this.config.accelPerTick());
        }

        this.headArc = Math.min(this.headArc + this.speed, targetArc);
        fireCrossedBumps();
        this.sinceServed += this.speed;
        if (this.sinceServed > SERVED_REACH) {
            this.lastServed = null;
        }

        if (wrap && !blockedByTrain && !yieldingJunction && len > 0.0 && this.headArc >= len) {
            double back = this.path.loopStartArc();
            this.headArc = back + (this.headArc - len);
            this.ringCommitted = true;
            this.nextStationIndex = firstStationAtOrAfter(back);
            fireBumpsBetween(back, this.headArc);
            this.firedThroughArc = this.headArc;
            this.approachBraking = false;
            return;
        }

        if (!powered) {
            if (this.headArc >= targetArc) {
                this.speed = 0.0;
            }
            this.waitReason = this.speed > 0.0 ? "" : "furnace off";
            return;
        }

        boolean stopped = this.headArc >= targetArc || (remaining <= brakingDistance && this.speed <= 1.0e-4);
        if (stopped) {
            this.headArc = targetArc;
            this.speed = 0.0;
            if (blockedByTrain) {
                this.waitReason = BEHIND_TRAIN;
                if (this.bufferHold <= 0) {
                    playFromPilot(ModSounds.BUFFER_WAIT, 0.8f);
                    if (firstBehindBlockage()) {
                        alertCollision();
                    }
                }
                this.blockageCleared = false;
                this.bufferHold = BUFFER_HOLD_TICKS;
            } else if (yieldingJunction) {
                this.waitReason = YIELDING;
                if (this.stuckTicks >= BLOCKAGE_TICKS) {
                    alertCollision();
                }
            } else {
                if (target != null) {
                    arriveAt(target);
                } else if (this.path.stopsShort(this.world)) {
                    this.waitReason = "loading the track ahead";
                    this.state.requestRebake(this.path.key());
                } else if (deadEnd) {
                    crash();
                } else {
                    reverse(false);
                }
            }
            return;
        }

        if (standing && this.speed > 1.0e-4) {
            playFromPilot(ModSounds.ACCELERATE, 1.0f);
        }
    }

    // True when the train crashes at the end of the track instead of turning around.
    private boolean crashesAtEnd() {
        return this.gated && this.furnaces && !this.path.isLoop();
    }

    // Stops the train dead at a dead end with a harmless blast and tells the riders and the owner, or every operator for a command train.
    private void crash() {
        this.speed = 0.0;
        this.lit = false;
        this.waitReason = "hit a dead end";
        Vec3 pos = leadPos();
        BlockPos at = BlockPos.containing(pos);
        if (this.world.isLoaded(at)) {
            this.world.sendParticles(ParticleTypes.EXPLOSION_EMITTER, pos.x, pos.y, pos.z, 1, 0.0, 0.0, 0.0, 0.0);
            this.world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 4.0f, 1.0f);
        }
        List<ServerPlayer> told = new ArrayList<>();
        for (int i = 0; i < this.carCount; i++) {
            if (this.views[i] == null) {
                continue;
            }
            for (Entity passenger : this.views[i].getPassengers()) {
                if (passenger instanceof ServerPlayer player && !told.contains(player)) {
                    told.add(player);
                }
            }
        }
        ServerPlayer owner = this.owner == null ? null : this.world.getServer().getPlayerList().getPlayer(this.owner);
        if (owner != null && !told.contains(owner)) {
            told.add(owner);
        }
        if (this.owner == null) {
            for (ServerPlayer player : this.world.getServer().getPlayerList().getPlayers()) {
                if (MetroAlerts.isOperator(player) && !told.contains(player)) {
                    told.add(player);
                }
            }
        }
        MetroAlerts.toPlayers(told, MetroAlerts.Tag.DEAD_END, GlobalPos.of(this.world.dimension(), at), trainName() + ", emergency stop triggered.");
    }

    // How alerts name this train: its short id and line.
    private String trainName() {
        return "Train " + this.id.toString().substring(0, 8)
            + (this.currentLine.isEmpty() ? "" : " (" + this.currentLine + ")");
    }

    // True when the train ahead is the cause of a real blockage, not a queue that will clear or one another train reports.
    private boolean firstBehindBlockage() {
        Consist ahead = this.blocker;
        if (ahead == null || ahead.speed > 1.0e-4) {
            return false;
        }
        if (ahead.lost || !ahead.isPowered()) {
            return true;
        }
        if (ahead.waitReason.equals(BEHIND_TRAIN)) {
            return this.stuckTicks >= BUFFER_HOLD_TICKS && waitsOnItself();
        }
        return !ahead.waitReason.equals(YIELDING) && this.stuckTicks >= BLOCKAGE_TICKS;
    }

    // True when following each train to the one blocking it leads back here, so none of them can ever move.
    private boolean waitsOnItself() {
        Consist ahead = this.blocker;
        for (int i = 0; i < BLOCKER_CHAIN && ahead != null && ahead != this; i++) {
            ahead = ahead.waitReason.equals(BEHIND_TRAIN) ? ahead.blocker : null;
        }
        return ahead == this;
    }

    // Tells operators the train is held by a blockage, at most once a minute per train.
    private void alertCollision() {
        long now = this.world.getGameTime();
        if (now - this.lastCollisionAlert < COLLISION_ALERT_TICKS) {
            return;
        }
        this.lastCollisionAlert = now;
        MetroAlerts.toOperators(this.world.getServer(), MetroAlerts.Tag.COLLISION, GlobalPos.of(this.world.dimension(), headBlock()),
            trainName() + " buffering until blockage is cleared.");
    }

    // True when the train has served every station and is circling a loop back toward the first.
    private boolean wrappedTarget() {
        return this.path.isLoop() && !this.path.stations().isEmpty()
            && this.nextStationIndex >= this.path.stations().size();
    }

    // Arc we must not pass because a train occupies the track ahead, or +infinity when the line is clear within our headway.
    private double blockingTrainHoldArc() {
        double scanEnd = Math.min(this.path.length(), this.headArc + this.config.headway + CAR_SPACING + topSpeed());
        double reach = Math.max(0.0, scanEnd - this.headArc) + BLOCKER_REACH_MARGIN;
        Vec3 head = leadPos();

        double nearestBlockerArc = Double.POSITIVE_INFINITY;
        this.blocker = null;
        this.blockerCarArc = Double.POSITIVE_INFINITY;
        for (Consist other : this.state.grid().near(head, reach, this)) {
            if (other == this) {
                continue;
            }
            double nearReach = reach + other.trainLength();
            if (other.leadPos().distanceToSqr(head) > nearReach * nearReach) {
                continue;
            }
            for (int i = 0; i < other.carCount; i++) {
                Vec3 pos = other.path.sample(other.carArc(i)).pos();
                if (pos.distanceToSqr(head) > reach * reach) {
                    continue;
                }
                for (double arc : this.path.arcsOnTrack(BlockPos.containing(pos))) {
                    if (arc > this.headArc + 0.5 && arc <= scanEnd && arc < nearestBlockerArc) {
                        nearestBlockerArc = arc;
                        this.blockerCarArc = arc;
                        this.blocker = other;
                    }
                }
            }
        }

        if (nearestBlockerArc == Double.POSITIVE_INFINITY) {
            return Double.POSITIVE_INFINITY;
        }
        double gap = Math.max(this.config.headway, CAR_SPACING);
        return Math.max(this.headArc, nearestBlockerArc - gap);
    }

    // Arc we must not pass because a higher-priority train is crossing a junction ahead of us, or +infinity when none is contested.
    private double junctionYieldArc() {
        double hold = Double.POSITIVE_INFINITY;
        for (PathJunction junction : this.path.junctions()) {
            double myArc = junction.arc();
            if (myArc <= this.headArc + 0.5 || myArc - this.headArc > JUNCTION_SCAN) {
                continue;
            }
            if (junctionContested(junction)) {
                hold = Math.min(hold, Math.max(this.headArc, myArc - JUNCTION_YIELD_GAP));
            }
        }
        return hold;
    }

    // Single track to a terminus: the junction it starts at and the arc it ends at.
    private record Throat(PathJunction junction, double end) {
        double arc() {
            return this.junction.arc();
        }
    }

    // The last junction before the next terminus when the track past it is also the way back out, or null when there is none.
    private Throat terminusThroat() {
        PathStation terminus = null;
        List<PathStation> stations = this.path.stations();
        for (int i = this.nextStationIndex; i < stations.size() && terminus == null; i++) {
            if (stations.get(i).terminus()) {
                terminus = stations.get(i);
            }
        }
        if (terminus == null) {
            return null;
        }
        PathJunction throat = null;
        for (PathJunction junction : this.path.junctions()) {
            if (junction.arc() < terminus.arc() && (throat == null || junction.arc() > throat.arc())) {
                throat = junction;
            }
        }
        if (throat == null || throat.arc() - this.headArc > throatScan()) {
            return null;
        }
        RailPath back = turnedPath(this.path, terminus.arc());
        boolean shared = back != null
            && !back.arcsOnTrack(this.path.blockAt(throat.arc() + 1.0)).isEmpty()
            && back.arcsOnTrack(this.path.blockAt(throat.arc() - JUNCTION_YIELD_GAP)).isEmpty();
        return shared ? new Throat(throat, terminus.arc() + 0.5) : null;
    }

    // How far ahead a terminus throat is watched, so a train at any speed can still brake before it.
    private double throatScan() {
        double braking = (this.speed * this.speed) / (2.0 * this.config.accelPerTick());
        return Math.max(JUNCTION_SCAN, braking + 2.0 * this.speed + JUNCTION_YIELD_GAP + BLOCKER_REACH_MARGIN);
    }

    // Arc to hold at while another train is on the single track to our terminus, or +infinity when it is free.
    private double throatYieldArc() {
        this.throatHold = null;
        Throat throat = terminusThroat();
        if (throat == null || throat.arc() <= this.headArc + 0.5 || !throatOccupied(throat)) {
            return Double.POSITIVE_INFINITY;
        }
        this.throatHold = throat.junction().rail();
        return Math.max(this.headArc, throat.arc() - JUNCTION_YIELD_GAP);
    }

    // True when any other train has a car between the throat junction and the terminus.
    private boolean throatOccupied(Throat throat) {
        double reach = throat.end() - throat.arc() + CAR_SPACING;
        for (Consist other : this.state.grid().near(Vec3.atCenterOf(throat.junction().rail()), reach, this)) {
            for (int i = 0; i < other.carCount; i++) {
                if (other.onTrackBetween(i, this.path, throat.arc() - 0.5, throat.end())) {
                    return true;
                }
            }
        }
        return false;
    }

    // True when one of our cars stands on the given path between two arcs.
    private boolean onTrackBetween(int car, RailPath track, double from, double to) {
        BlockPos at = BlockPos.containing(this.path.sample(carArc(car)).pos());
        for (double arc : track.arcsOnTrack(at)) {
            if (arc >= from && arc <= to) {
                return true;
            }
        }
        return false;
    }

    boolean faces(RailPath track, double to) {
        for (int i = 0; i < this.carCount; i++) {
            PathPoint car = this.path.sample(carArc(i));
            for (double arc : track.arcsOnTrack(BlockPos.containing(car.pos()))) {
                double turn = Mth.wrapDegrees(car.yaw() - track.sample(arc).yaw());
                if (arc <= to && Math.abs(turn) > 90.0) {
                    return true;
                }
            }
        }

        return false;
    }

    // Backs the train out of a terminus throat when it stands nose to nose with a departing train; true when it took the tick.
    private boolean backOut() {
        if (!this.backingOut && !facingDeparture()) {
            return false;
        }
        Throat throat = isPowered() ? terminusThroat() : null;
        double stop = throat == null ? this.headArc : throat.arc() - JUNCTION_YIELD_GAP;
        this.backingOut = this.headArc > stop && trackBehindClear();
        if (!this.backingOut) {
            return false;
        }
        this.speed = 0.0;
        this.headArc = Math.max(stop, this.headArc - MANUAL_MAX_SPEED);
        this.firedThroughArc = Math.min(this.firedThroughArc, this.headArc);
        this.waitReason = "backing out for a departing train";
        if (this.headArc <= stop) {
            this.backingOut = false;
            this.bufferHold = 0;
        }
        return true;
    }

    // True when this train and the one ahead of it each wait for the other.
    private boolean facingDeparture() {
        return this.bufferHold > 0
            && this.blocker != null
            && this.blocker.blocker == this
            && this.blocker.bufferHold > 0
            && this.state.hasTrain(this.blocker);
    }

    // True when no train stands right behind the last car.
    private boolean trackBehindClear() {
        double tail = carArc(this.carCount - 1);
        double from = tail - 2.0 * CAR_SPACING;
        if (from < 0.0) {
            return false;
        }
        for (Consist other : this.state.grid().near(this.path.sample(tail).pos(), 2.0 * CAR_SPACING, this)) {
            for (int i = 0; i < other.carCount; i++) {
                if (other.onTrackBetween(i, this.path, from, tail)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean junctionContested(PathJunction junction) {
        String myHeading = this.path.headingName(junction.arc());
        for (Consist other : this.state.grid().near(Vec3.atCenterOf(junction.rail()), JUNCTION_SCAN + CAR_SPACING, this)) {
            if (other == this || junction.rail().equals(other.throatHold)) {
                continue;
            }
            for (double otherArc : other.path.arcsOnTrack(junction.rail())) {
                double otherHead = other.headArc;
                if (otherArc <= otherHead - other.trainLength() - 0.5 || otherArc - otherHead > JUNCTION_SCAN) {
                    continue;
                }
                if (myHeading.equals(other.path.headingName(otherArc))) {
                    continue;
                }
                if (!hasJunctionPriority(
                    other,
                    junction,
                    otherArc
                )) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasJunctionPriority(
        Consist other,
        PathJunction junction,
        double otherArc
    ) {
        boolean givesWay = givesWayAt(junction.arc());
        boolean otherGivesWay = other.givesWayAt(otherArc);

        if (givesWay && !otherGivesWay && !other.heldBefore(otherArc)) {
            return false;
        }

        if (otherGivesWay && !givesWay && !heldBefore(junction.arc())) {
            return true;
        }

        if (this.isDwelling() != other.isDwelling()) {
            return this.isDwelling();
        }
        Vec3 target = junction.station() != null
            ? Vec3.atCenterOf(junction.station())
            : Vec3.atCenterOf(junction.rail());
        double myDist = leadPos().distanceToSqr(target);
        double otherDist = other.leadPos().distanceToSqr(target);
        if (Math.abs(myDist - otherDist) < 1.0e-3) {
            return this.id.compareTo(other.id) < 0;
        }
        return myDist < otherDist;
    }

    private boolean givesWayAt(double arc) {
        double braking = (this.speed * this.speed) / (2.0 * this.config.accelPerTick());
        double lastStop = arc - JUNCTION_YIELD_GAP + topSpeed() + 0.5;

        return this.headArc < arc
            && this.headArc + braking <= lastStop
            && this.path.yieldsAt(arc);
    }

    private boolean heldBefore(double arc) {
        boolean held = this.lost || isParked() || this.stuckTicks > 0;

        return held && this.headArc < arc - JUNCTION_YIELD_GAP - 1.0;
    }

    private void arriveAt(PathStation station) {
        SpeakerSound.play(this.world, station.speaker(), ModSounds.ARRIVAL);
        redrawIfUnseen();
        this.phase = Phase.DWELLING;
        this.departing = false;
        this.departTimer = 0;
        this.approachBraking = false;
        this.currentDwellTicks = station.dwellTicks() > 0 ? station.dwellTicks() : this.config.dwellTicks;
        this.dwellTimer = this.currentDwellTicks;
        this.reverseAfterDwell = turnsAround(station);
        BlockPos home = Dispatcher.depotFor(
            this.world,
            this,
            station.pos()
        );
        if (home != null) {
            Dispatcher.wake(
                this.world,
                home
            );
        }

        this.collecting = collectingDepot(station) != null;
        if (this.collecting) {
            this.dwellTimer = Math.min(
                COLLECT_TICKS,
                this.currentDwellTicks
            );
        }

        if (!station.line().isEmpty()) {
            this.currentLine = station.line();
        }
        this.currentLineColor = lineColorArgb(station.lineColor());
        this.announcement = arrivalAnnouncement(station);
    }

    private String arrivalAnnouncement(PathStation station) {
        if (this.yard != null || this.collecting) {
            return "This train is going out of service. Please leave the train.";
        }

        return station.terminus() && !this.reverseAfterDwell
            ? "This train continues past this station."
            : "The train will depart shortly.";
    }

    private boolean turnsAround(PathStation station) {
        List<PathStation> stations = this.path.stations();
        boolean last = this.nextStationIndex >= stations.size() - 1;
        boolean home = this.yard == null
            && !this.passedTerminal.isEmpty()
            && station.name().equalsIgnoreCase(this.passedTerminal);
        if (home) {
            this.passedTerminal = "";
        }

        if (!station.terminus()) {
            return this.yard != null && last && this.path.turnsAt(this.headArc);
        }

        if (last) {
            return true;
        }

        if (home) {
            return false;
        }

        if (this.yard != null || station.name().isEmpty()) {
            return true;
        }

        int arrivals = this.state.countArrival(
            station.pos(),
            YARD_INTERVAL
        );
        if (arrivals < YARD_INTERVAL) {
            return true;
        }

        BlockPos beyond = yardBeyond(station);
        if (beyond == null) {
            return true;
        }

        this.state.clearArrivals(station.pos());

        this.yard = beyond;
        this.passedTerminal = station.name();

        return false;
    }

    private BlockPos yardBeyond(PathStation terminal) {
        List<PathStation> stations = this.path.stations();
        if (this.path.isLoop()) {
            return null;
        }

        for (int i = this.nextStationIndex + 1; i < stations.size(); i++) {
            PathStation stop = stations.get(i);
            boolean sameLine = stop.line().isEmpty()
                || terminal.line().isEmpty()
                || stop.line().equalsIgnoreCase(terminal.line());
            if (!sameLine || stop.arc() - terminal.arc() > YARD_REACH) {
                return null;
            }

            BlockPos depot = Dispatcher.depotFor(
                this.world,
                this,
                stop.pos()
            );
            if (depot != null) {
                double turn = stopArc(
                    this.path,
                    stations.subList(i, stations.size()).stream()
                        .filter(PathStation::terminus)
                        .findFirst()
                        .orElse(stations.get(stations.size() - 1))
                );

                return this.path.turnsAt(turn) && trackClearTo(turn) ? depot : null;
            }

            if (stop.terminus()) {
                return null;
            }
        }

        return null;
    }

    private boolean trackClearTo(double arc) {
        for (Consist other : this.state.trains()) {
            if (other == this) {
                continue;
            }

            for (int i = 0; i < other.carCount; i++) {
                if (other.onTrackBetween(i, this.path, this.headArc + 0.5, arc + 0.5)) {
                    return false;
                }
            }
        }

        return true;
    }

    private BlockPos collectingDepot(PathStation here) {
        if (here == null || hasPlayerAboard() || (!this.called && this.sinceServed < RETURN_DISTANCE)) {
            return null;
        }

        return Dispatcher.depotFor(
            this.world,
            this,
            here.pos()
        );
    }

    private boolean returnToDepot() {
        BlockPos home = collectingDepot(nextStation());

        return home != null && Dispatcher.takeBack(
            this.world,
            this,
            home
        );
    }

    private void putOffPassengers() {
        for (MetroCarEntity car : this.views) {
            if (car != null) {
                car.putOffPassengers();
            }
        }
    }

    private boolean hasPlayerAboard() {
        for (MetroCarEntity car : this.views) {
            if (car != null && car.getPassengers().stream().anyMatch(ServerPlayer.class::isInstance)) {
                return true;
            }
        }

        return false;
    }

    // The departing cue: the next stop's transfer if any, then the stay-seated warning.
    private String buildDepartAnnouncement() {
        PathStation next = nextStation();
        StringBuilder sb = new StringBuilder();
        if (next != null && next.hub() && !next.transferLine().isEmpty()) {
            sb.append("Transfer for ").append(next.transferLine()).append(". ");
        }
        sb.append("Please remain seated while the train is in motion.");
        return sb.toString();
    }

    private void tickDwell() {
        if (this.furnaces && this.world.getGameTime() % STATION_REFUEL_INTERVAL == 0) {
            refuelAtStation();
        }
        if (this.departing) {
            if (this.departTimer > 0) {
                this.departTimer--;
                return;
            }
            PathStation served = nextStation();
            if (served != null) {
                this.lastServed = served.pos();
                this.sinceServed = 0.0;
                this.called = true;
                this.signalled = false;
            }
            if (this.reverseAfterDwell) {
                if (!reverse(true)) {
                    return;
                }
                this.reverseAfterDwell = false;
                this.yard = null;
            } else {
                this.nextStationIndex++;
            }
            this.departing = false;
            this.phase = Phase.RUNNING;
            this.announcement = buildDepartAnnouncement();
            return;
        }

        if (awaitsSignal() && this.world.getGameTime() % SIGNAL_INTERVAL == 0) {
            checkSignal();
        }

        if (this.dwellTimer > 0) {
            this.dwellTimer--;
            if (this.heldAtPlatform) {
                this.waitReason = "held at the platform by a train ahead";
            }
            return;
        }

        if (!isPowered()) {
            this.waitReason = "furnace off";
            return;
        }

        if (returnToDepot()) {
            return;
        }

        if (this.collecting) {
            this.collecting = false;
            this.dwellTimer = Math.max(
                0,
                this.currentDwellTicks - COLLECT_TICKS
            );

            PathStation here = nextStation();
            if (here != null) {
                this.announcement = arrivalAnnouncement(here);
            }

            return;
        }

        if (awaitsSignal()) {
            this.waitReason = "waiting for the next train to approach";
            return;
        }

        if (!Double.isInfinite(blockingTrainHoldArc())) {
            this.heldAtPlatform = true;
            this.waitReason = "held at the platform by a train ahead";
            this.dwellTimer = this.currentDwellTicks;
            playFromPilot(ModSounds.BUFFER_WAIT, 0.8f);
            return;
        }

        if (this.reverseAfterDwell && !this.signalled && holdForInterval()) {
            return;
        }

        this.heldAtPlatform = false;
        if (this.yard != null) {
            putOffPassengers();
        }

        if (this.reverseAfterDwell && nextStation() != null) {
            this.state.terminus(nextStation().pos()).depart(this.id, this.world.getGameTime());
        }
        playFromPilot(ModSounds.DEPARTURE, 1.0f);
        applyDepartureDirection(nextStation());
        this.departing = true;
        this.departTimer = DEPART_DELAY_TICKS;
    }

    private boolean awaitsSignal() {
        return this.phase == Phase.DWELLING
            && this.depot != null
            && !this.called
            && !this.signalled;
    }

    private void checkSignal() {
        PathStation here = nextStation();
        double soonest = Double.POSITIVE_INFINITY;
        if (here != null) {
            for (Consist other : this.state.trains()) {
                if (other != this) {
                    soonest = Math.min(
                        soonest,
                        other.ticksUntilCall(here, this)
                    );
                }
            }
        }

        double lead = DEPART_DELAY_TICKS + runTicks(trainLength(), 0.0) + SIGNAL_MARGIN;
        this.signalled = Double.isInfinite(soonest) || soonest <= lead;
        this.holdTicks = this.signalled ? 0 : (int) (soonest - lead);
    }

    private double ticksUntilCall(PathStation station, Consist waiting) {
        if (this.lost || !isPowered() || this.yard != null || awaitsSignal()) {
            return Double.POSITIVE_INFINITY;
        }

        PathStation next = nextStation();
        boolean stopped = this.stuckTicks > 0;
        boolean heldOutside = this.phase == Phase.RUNNING && next != null && sharesStop(next, station);
        if (stopped && (this.blocker == waiting || heldOutside)) {
            return 0.0;
        }

        return visits(stop -> sharesStop(stop, station), 2).stream()
            .filter(visit -> !visit.atPlatform())
            .mapToDouble(Visit::ticks)
            .findFirst()
            .orElse(Double.POSITIVE_INFINITY);
    }

    private static boolean sharesStop(PathStation a, PathStation b) {
        if (a.pos().equals(b.pos())) {
            return true;
        }

        boolean sameLine = a.line().isEmpty()
            || b.line().isEmpty()
            || a.line().equalsIgnoreCase(b.line());

        return sameLine && !a.name().isEmpty() && a.name().equalsIgnoreCase(b.name());
    }

    // True while the train waits at a terminus so departures from it stay an even share of the round trip apart.
    private boolean holdForInterval() {
        PathStation here = nextStation();
        if (here == null || trainInbound(here)) {
            return false;
        }
        long wait = this.state.terminus(here.pos()).waitTicks(this.world.getGameTime(), trainsOnLine());
        if (wait <= 0L) {
            return false;
        }
        this.waitReason = "spacing out departures";
        return true;
    }

    private boolean trainInbound(PathStation terminus) {
        for (Consist other : this.state.trains()) {
            if (other == this || other.phase != Phase.RUNNING) {
                continue;
            }
            PathStation next = other.nextStation();
            if (next != null
                    && !next.through()
                    && next.name().equalsIgnoreCase(terminus.name())
                    && Math.abs(next.arc() - other.headArc) <= INBOUND_REACH) {
                return true;
            }
        }
        return false;
    }

    // Trains serving the same line as this one, itself included.
    private int trainsOnLine() {
        return Math.max(1, this.state.grid().onLine(this.currentLine));
    }

    // True when the train runs around a loop, so car arcs wrap past the start of the path.
    private boolean onRing() {
        double back = this.path.loopStartArc();
        return this.path.isLoop() && this.path.length() > 0.0 && (back == 0.0 || this.ringCommitted);
    }

    // Arc of one car, trailing the head and wrapping behind the loop seam once the train has committed to the ring.
    private double carArc(int index) {
        if (!arcCacheValid()) {
            this.arcCacheHead = this.headArc;
            this.arcCachePath = this.path;
            this.arcCacheLength = this.path.length();
            this.arcCacheLoopStart = this.path.loopStartArc();
            this.arcCacheRing = onRing();
            this.arcCacheFilled = 0;
        }
        if (this.arcCache.length < this.carCount) {
            this.arcCache = java.util.Arrays.copyOf(this.arcCache, Math.max(this.carCount, 4));
        }
        if (this.arcCacheFilled == 0) {
            this.arcCache[0] = this.headArc;
            this.arcCacheFilled = 1;
        }
        // Each car trails the one ahead, so fill the walk once and reuse it until the head or path moves.
        while (this.arcCacheFilled <= index) {
            double ahead = this.arcCache[this.arcCacheFilled - 1];
            this.arcCache[this.arcCacheFilled] = ahead - hookSpacing(ahead);
            this.arcCacheFilled++;
        }
        return wrapArc(this.arcCache[index]);
    }

    private boolean arcCacheValid() {
        return this.arcCacheFilled > 0
                && this.arcCacheHead == this.headArc
                && this.arcCachePath == this.path
                && this.arcCacheLength == this.path.length()
                && this.arcCacheLoopStart == this.path.loopStartArc()
                && this.arcCacheRing == onRing();
    }

    // Unwrapped car arcs for the current head, filled on demand by carArc.
    private double[] arcCache = new double[4];
    private int arcCacheFilled;
    private double arcCacheHead = Double.NaN;
    private RailPath arcCachePath;
    private double arcCacheLength;
    private double arcCacheLoopStart;
    private boolean arcCacheRing;

    // Arc of one car when the head stands at the given arc.
    private double carArcFor(double head, int index) {
        double arc = head;
        for (int i = 0; i < index; i++) {
            arc -= hookSpacing(arc);
        }
        return wrapArc(arc);
    }

    // Arc gap behind a car at which the follower's front hook meets this car's rear hook, searched from half to a quarter over full spacing.
    private double hookSpacing(double arc) {
        Vec3 rearHook = hookPoint(wrapArc(arc), -1.0);
        // On straight rail the hooks meet at full spacing, so no search is needed.
        if (hookPoint(wrapArc(arc - CAR_SPACING), 1.0).distanceToSqr(rearHook) < 1.0e-6) {
            return CAR_SPACING;
        }
        double best = CAR_SPACING;
        double bestDist = Double.MAX_VALUE;
        for (int step = 0; step <= HOOK_STEPS; step++) {
            double gap = CAR_SPACING * (1.25 - 0.75 * step / HOOK_STEPS);
            double dist = hookPoint(wrapArc(arc - gap), 1.0).distanceToSqr(rearHook);
            boolean closer = dist < bestDist - 1.0e-6;
            boolean tieNearerRest = dist < bestDist + 1.0e-6 && Math.abs(gap - CAR_SPACING) < Math.abs(best - CAR_SPACING);
            if (closer || tieNearerRest) {
                bestDist = dist;
                best = gap;
            }
        }
        return best;
    }

    // Hook of a car at an arc: half a spacing ahead along its heading and slope for the front, behind for the rear.
    private Vec3 hookPoint(double arc, double side) {
        PathPoint point = this.path.sample(arc);
        double yaw = Math.toRadians(point.yaw());
        double pitch = Math.toRadians(point.pitch());
        double reach = side * CAR_SPACING / 2.0;
        double flat = Math.cos(pitch) * reach;
        return point.pos().add(-Math.sin(yaw) * flat, -Math.sin(pitch) * reach, Math.cos(yaw) * flat);
    }

    // Arc folded behind the loop seam once the train has committed to the ring, else clamped at the path start.
    private double wrapArc(double arc) {
        double len = this.path.length();
        double back = this.path.loopStartArc();
        if (onRing()) {
            double ringLen = len - back;
            if (arc < back && ringLen > 0.0) {
                arc = len - ((back - arc) % ringLen);
            }
            return arc;
        }
        return Math.max(0.0, arc);
    }

    // Block of the train this one stands stalled behind, as "x, y, z", or empty when it is not stalled.
    private String stallText() {
        boolean stalled = this.bufferHold > 0 || (this.heldAtPlatform && this.phase == Phase.DWELLING);
        if (!stalled || this.blocker == null) {
            return "";
        }
        if (this.bufferHold > 0 && this.blockageCleared) {
            return MetroCarEntity.STALL_CLEARED;
        }
        BlockPos pos = this.blocker.headBlock();
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    // Pushes the parked train by hand while its furnace is off; true when it took the tick.
    private boolean tickManual() {
        int input = driverInput();
        if (input == 0 && Math.abs(this.manualSpeed) <= 1.0e-4) {
            this.manualSpeed = 0.0;
            return false;
        }
        if (input != 0) {
            this.manualSpeed = Math.max(-MANUAL_MAX_SPEED,
                Math.min(MANUAL_MAX_SPEED, this.manualSpeed + input * MANUAL_ACCELERATION));
        } else {
            double friction = Math.min(Math.abs(this.manualSpeed), MANUAL_FRICTION);
            this.manualSpeed -= Math.signum(this.manualSpeed) * friction;
        }
        pushHead();
        return true;
    }

    // Forward or back input of the player riding the car next to the pilot: 1 toward the head, -1 toward the tail, 0 for none.
    private int driverInput() {
        int seat = driverIndex();
        if (!this.furnaces || seat < 0 || seat >= this.carCount || isFurnaceCar(seat)
            || this.views[seat] == null || this.views[seat].isRemoved()) {
            return 0;
        }
        for (Entity passenger : this.views[seat].getPassengers()) {
            if (passenger instanceof ServerPlayer player) {
                if (!canPilot(player)) {
                    return 0;
                }
                Input input = player.getLastClientInput();
                return (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
            }
        }
        return 0;
    }

    // Moves the head by the pushed speed, extending the path either way and stopping at the track end, another train or an unloaded chunk.
    private void pushHead() {
        abandonService();
        if (!this.path.isLoop() && this.extendCooldown == 0) {
            boolean extended = true;
            if (this.manualSpeed > 0.0
                && this.path.length() - this.headArc - this.manualSpeed < EXTEND_MARGIN) {
                extended = extendPath();
            } else if (this.manualSpeed < 0.0
                && carArc(this.carCount - 1) + this.manualSpeed < EXTEND_MARGIN) {
                extended = extendPathBack();
            }
            if (!extended) {
                this.extendCooldown = EXTEND_RETRY_TICKS;
            }
        }
        double next = wrapOrClamp(this.headArc + this.manualSpeed, this.path.length());
        if (this.manualSpeed > 0.0) {
            double hold = blockingTrainHoldArc();
            if (next >= hold) {
                next = hold;
                this.manualSpeed = 0.0;
            }
        }
        Vec3 tail = this.path.sample(carArcFor(next, this.carCount - 1)).pos();
        if (this.manualSpeed < 0.0 && tailBlocked(tail)) {
            this.manualSpeed = 0.0;
            return;
        }
        BlockPos block = BlockPos.containing(this.manualSpeed < 0.0 ? tail : this.path.sample(next).pos());
        if (this.world.getChunkSource().getChunkNow(block.getX() >> 4, block.getZ() >> 4) == null) {
            this.manualSpeed = 0.0;
            return;
        }
        if (next == this.headArc) {
            this.manualSpeed = 0.0;
        }
        this.headArc = next;
        this.firedThroughArc = next;
        this.nextStationIndex = firstStationAhead(next);
        refreshDirection();
        this.announcement = buildDepartAnnouncement();
    }

    // True when another train has a car near the point the tail would reach.
    private boolean tailBlocked(Vec3 tail) {
        for (Consist other : this.state.grid().near(tail, CAR_SPACING, this)) {
            if (other != this && other.anyCarWithin(tail, CAR_SPACING)) {
                return true;
            }
        }
        return false;
    }

    // Keeps a pushed head on the path: wrapped around a loop, else held between the tail's start and the end.
    private double wrapOrClamp(double arc, double len) {
        double back = this.path.loopStartArc();
        if (this.path.isLoop() && arc >= len) {
            this.ringCommitted = true;
            return back + (arc - len);
        }
        if (onRing() && arc < back && len > back) {
            return len - ((back - arc) % (len - back));
        }
        double minHead = onRing() ? 0.0 : (this.carCount - 1) * CAR_SPACING;
        return Math.max(minHead, Math.min(len, arc));
    }

    // Drops the running state a pushed train leaves behind, so powering on resumes service from where it stands.
    private void abandonService() {
        this.phase = Phase.RUNNING;
        this.lastServed = null;
        this.departing = false;
        this.dwellTimer = 0;
        this.collecting = false;
        this.heldAtPlatform = false;
        this.reverseAfterDwell = false;
        this.yard = null;
        this.passedTerminal = "";
        this.approachBraking = false;
        this.bufferHold = 0;
        this.speed = 0.0;
    }

    // Rebuilds the path from just behind the tail so it runs further than before; false when no longer track is baked from loaded chunks.
    private boolean extendPath() {
        double startArc = carArc(this.carCount - 1) - EXTEND_RUN_UP;
        if (startArc <= 0.0) {
            return false;
        }
        Direction dir = Direction.fromYRot(this.path.sample(startArc).yaw());
        RailPath fresh = this.state.pathLoaded(new PathKey(this.path.nodeAt(startArc), dir));
        if (fresh == null) {
            return false;
        }
        double mapped = fresh.arcMatching(this.path, this.headArc);
        if (Double.isNaN(mapped) || fresh.length() - mapped <= this.path.length() - this.headArc + 1.0e-3) {
            return false;
        }
        rebased(this.path, fresh);
        return true;
    }

    // Rebuilds the path from further behind the tail by walking back from the head and then forward from the far end; false when no longer track is baked from loaded chunks.
    private boolean extendPathBack() {
        Direction back = Direction.fromYRot(this.path.sample(this.headArc).yaw()).getOpposite();
        RailPath behind = this.state.pathLoaded(new PathKey(this.path.nodeAt(this.headArc), back));
        if (behind == null || behind.length() <= this.headArc + 1.0e-3) {
            return false;
        }
        double end = behind.length();
        Direction forward = Direction.fromYRot(behind.sample(end).yaw()).getOpposite();
        RailPath fresh = this.state.pathLoaded(new PathKey(behind.nodeAt(end), forward));
        if (fresh == null) {
            return false;
        }
        double mapped = fresh.arcMatching(this.path, this.headArc);
        if (Double.isNaN(mapped) || mapped <= this.headArc + 1.0e-3) {
            return false;
        }
        rebased(this.path, fresh);
        return true;
    }

    // Makes each car entity exist exactly where its chunk has entities loaded, and seats it on the path.
    public void syncViews() {
        PathStation next = nextStation();
        String nextName = next != null ? next.name() : "";
        boolean waiting = this.phase == Phase.DWELLING;
        boolean arriving = this.approachBraking && this.phase == Phase.RUNNING;
        String stall = stallText();
        boolean powered = isPowered();
        boolean tinted = powered && !this.currentLine.isEmpty();
        boolean burning = this.lit && this.fuel > 0;
        for (int i = 0; i < this.carCount; i++) {
            double arc = carArc(i);
            PathPoint point = this.path.sample(arc);
            MetroCarEntity car = this.views[i];
            if (car != null && car.isRemoved()) {
                car = null;
                this.views[i] = null;
            }
            boolean active = this.world.areEntitiesLoaded(ChunkPos.pack(BlockPos.containing(point.pos())));
            if (!active && (car == null || !car.hasExactlyOnePlayerPassenger())) {
                if (car != null) {
                    despawn(car);
                    this.views[i] = null;
                }
                continue;
            }
            if (car == null) {
                car = spawnView(i, point, arc);
                if (car == null) {
                    continue;
                }
                this.views[i] = car;
            }
            car.setPos(point.pos().x, point.pos().y, point.pos().z);
            car.setYRot(point.yaw());
            car.setXRot(point.pitch());
            car.setPathYaw(point.yaw());
            car.setPathPitch(point.pitch());
            car.setTrackedPos(point.pos().x, point.pos().y, point.pos().z);
            car.setArcLength((float) arc);
            car.setCarCount(this.carCount);
            car.setHudInfo(this.currentLine, this.currentDirection, nextName, waiting, this.currentLineColor, arriving);
            car.setTinted(tinted);
            car.setFurnace(isFurnaceCar(i));
            car.setFurnaceLit(isBurningCar(i) && burning);
            car.setTrainLit(burning);
            car.setFlipped(this.flipped);
            car.setSpeed((float) this.speed);
            car.setMaxSpeed((float) topSpeed());
            car.setHudAnnouncement(this.announcement);
            car.setHudStall(stall);
            for (Entity passenger : car.getPassengers()) {
                car.positionRider(passenger);
            }
        }
    }

    // Adds the chunk of every car to the set.
    void collectCarChunks(it.unimi.dsi.fastutil.longs.LongSet out) {
        for (int i = 0; i < this.carCount; i++) {
            out.add(ChunkPos.pack(BlockPos.containing(this.path.sample(carArc(i)).pos())));
        }
    }

    // Spawns a car with its path position already published, so the spawn packet carries it.
    private MetroCarEntity spawnView(int index, PathPoint point, double arc) {
        MetroCarEntity car = new MetroCarEntity(ModEntities.METRO_CAR, this.world);
        car.markView();
        car.setConsistId(this.id);
        car.setCarIndex(index);
        car.setCarCount(this.carCount);
        car.setPos(point.pos().x, point.pos().y, point.pos().z);
        car.setYRot(point.yaw());
        car.setXRot(point.pitch());
        car.setPathYaw(point.yaw());
        car.setPathPitch(point.pitch());
        car.setTrackedPos(point.pos().x, point.pos().y, point.pos().z);
        car.setArcLength((float) arc);
        return this.world.addFreshEntity(car) ? car : null;
    }

    // Removes a view, leaving any non-player rider standing where it is.
    private static void despawn(MetroCarEntity car) {
        dismountMobs(car);
        car.discard();
    }

    private static void dismountMobs(MetroCarEntity car) {
        for (Entity passenger : new ArrayList<>(car.getPassengers())) {
            if (!(passenger instanceof Player)) {
                passenger.stopRiding();
            }
        }
    }

    // Dismounts non-player riders from every view and removes the views.
    void despawnViews() {
        for (int i = 0; i < this.views.length; i++) {
            if (this.views[i] != null) {
                despawn(this.views[i]);
                this.views[i] = null;
            }
        }
    }

    // True when every car sits in a chunk within the given chunk distance of a position.
    boolean allCarsWithinChunks(Vec3 point, int chunks) {
        int px = BlockPos.containing(point).getX() >> 4;
        int pz = BlockPos.containing(point).getZ() >> 4;
        for (int i = 0; i < this.carCount; i++) {
            BlockPos car = BlockPos.containing(this.path.sample(carArc(i)).pos());
            if (Math.max(Math.abs((car.getX() >> 4) - px), Math.abs((car.getZ() >> 4) - pz)) > chunks) {
                return false;
            }
        }
        return true;
    }

    // Schedules a redraw after the given number of ticks, keeping any sooner one.
    void scheduleRedraw(int ticks) {
        this.redrawIn = this.redrawIn > 0 ? Math.min(this.redrawIn, ticks) : ticks;
    }

    // Counts down a scheduled redraw and fires it once due if a player is within the given chunk distance of a car.
    void tickRedraw(int chunks) {
        if (this.redrawIn <= 0 || --this.redrawIn > 0) {
            return;
        }
        for (Player player : this.world.players()) {
            if (anyCarWithinChunks(player.position(), chunks)) {
                redraw();
                return;
            }
        }
    }

    // True when any car sits in a chunk within the given chunk distance of a position.
    boolean anyCarWithinChunks(Vec3 point, int chunks) {
        int px = BlockPos.containing(point).getX() >> 4;
        int pz = BlockPos.containing(point).getZ() >> 4;
        for (int i = 0; i < this.carCount; i++) {
            BlockPos car = BlockPos.containing(this.path.sample(carArc(i)).pos());
            if (Math.max(Math.abs((car.getX() >> 4) - px), Math.abs((car.getZ() >> 4) - pz)) <= chunks) {
                return true;
            }
        }
        return false;
    }

    // Drops every view without a player rider so the next sync respawns it.
    void redraw() {
        for (int i = 0; i < this.views.length; i++) {
            MetroCarEntity car = this.views[i];
            if (car != null && !car.hasExactlyOnePlayerPassenger()) {
                despawn(car);
                this.views[i] = null;
            }
        }
    }

    // Dismounts non-player riders from every view, keeping the views.
    void dismountMobs() {
        for (MetroCarEntity car : this.views) {
            if (car != null) {
                dismountMobs(car);
            }
        }
    }

    // Removes every live view.
    void discardViews() {
        for (int i = 0; i < this.views.length; i++) {
            if (this.views[i] != null) {
                this.views[i].discard();
                this.views[i] = null;
            }
        }
    }

    // Fires the arrival announcement for every bump the head advanced across this tick.
    private void fireCrossedBumps() {
        fireBumpsBetween(this.firedThroughArc, this.headArc);
        this.firedThroughArc = this.headArc;
    }

    // Fires every bump whose arc lies in (from, to].
    private void fireBumpsBetween(double from, double to) {
        if (to <= from) {
            return;
        }
        for (PathBump bump : this.path.bumps()) {
            double arc = bump.arc();
            if (arc <= from + 1.0e-6 || arc > to + 1.0e-6) {
                continue;
            }
            this.announcement = buildAnnouncement(bump);
            SpeakerSound.play(this.world, bump.speaker(), ModSounds.TRAIN_INCOMING);
            redrawIfUnseen();
            if (!this.approachBraking) {
                this.easeStartArc = this.headArc;
                this.easeStartSpeed = Math.max(this.speed, this.config.accelPerTick());
            }
            this.approachBraking = true;
        }
    }

    // The approaching cue a bump announces, showing where the exits will be.
    private static String buildAnnouncement(PathBump bump) {
        String exit = bump.exitDirection();
        StringBuilder sb = new StringBuilder();
        if (bump.terminal()) {
            sb.append("This is a terminal station.");
            if (!exit.isEmpty()) {
                sb.append(" Exit will be on the ").append(exit).append('.');
            }
        } else if (!exit.isEmpty()) {
            sb.append("Exit will be on the ").append(exit).append('.');
        }
        return sb.toString();
    }

    // Turns the train around onto the baked path leading back from its turn-around point, flipping the car order so a tail furnace becomes the pilot and a lone furnace pushes from the end.
    private boolean reverse(boolean keepDirection) {
        PathReverse turn = this.path.reverseAt(this.headArc);
        RailPath next = turn == null ? null : this.state.pathFor(turn.key());
        if (next == null) {
            this.speed = 0.0;
            return false;
        }

        for (int i = 0; i < this.views.length / 2; i++) {
            MetroCarEntity swap = this.views[i];
            this.views[i] = this.views[this.views.length - 1 - i];
            this.views[this.views.length - 1 - i] = swap;
        }
        for (int i = 0; i < this.views.length; i++) {
            if (this.views[i] != null) {
                this.views[i].setCarIndex(i);
            }
        }

        this.flipped = !this.flipped;
        this.path = next;
        this.headArc = turnStartArc(next);
        this.speed = 0.0;
        this.phase = Phase.RUNNING;
        this.approachBraking = false;
        this.ringCommitted = false;
        this.nextStationIndex = firstStationAhead(this.headArc);
        this.firedThroughArc = this.headArc;
        if (keepDirection) {
            adoptLineFromNextStation();
        } else {
            adoptIdentityFromNextStation();
        }
        return true;
    }

    // First station at or beyond an arc, so a stop on the loop seam is served each lap.
    private int firstStationAtOrAfter(double arc) {
        List<PathStation> stations = this.path.stations();
        for (int i = 0; i < stations.size(); i++) {
            if (stopArc(this.path, stations.get(i)) >= arc - 1.0e-3) {
                return i;
            }
        }
        return stations.size();
    }

    private int firstStationAhead(double arc) {
        List<PathStation> stations = this.path.stations();
        for (int i = 0; i < stations.size(); i++) {
            if (stopArc(this.path, stations.get(i)) > arc + 1.0e-3) {
                return i;
            }
        }
        return stations.size();
    }

    public record Visit(double ticks, String direction, String terminal, boolean terminates, boolean atPlatform) {
    }

    // Predicts the next calls at a station block by walking the route, timing each run from stop to stop with acceleration and braking, and counting dwells, loop laps and turn-arounds onto baked reverse paths.
    public List<Visit> upcomingVisits(BlockPos stationPos, int max) {
        return visits(station -> station.pos().equals(stationPos), max);
    }

    private List<Visit> visits(Predicate<PathStation> wanted, int max) {
        List<Visit> visits = new ArrayList<>();
        RailPath walk = this.path;
        double x = this.headArc;
        int dir = 1;
        double ticks = 0.0;
        double run = 0.0;
        double startSpeed = this.speed;
        String label = this.currentDirection;
        PathStation here = nextStation();
        if (this.phase == Phase.DWELLING && here != null) {
            if (wanted.test(here)) {
                visits.add(new Visit(
                    0.0,
                    label,
                    terminalFrom(walk, here, 1),
                    this.reverseAfterDwell,
                    true));
            }
            ticks = ticksUntilDeparture();
            startSpeed = 0.0;
            if (!here.direction().isEmpty()) {
                label = here.direction();
            }
            x = stopArc(walk, here);
            if (this.reverseAfterDwell) {
                RailPath turned = turnedPath(walk, x);
                if (turned != null) {
                    walk = turned;
                    x = turnStartArc(turned);
                } else {
                    dir = -1;
                }
            }
        }
        for (int step = 0; step < VISIT_SEARCH_STOPS && visits.size() < max; step++) {
            double len = walk.length();
            PathStation stop = nextStopFrom(walk, x, dir);
            if (stop == null) {
                if (walk.isLoop() && dir > 0) {
                    run += len - x;
                    x = walk.loopStartArc() - 1.0e-3;
                    if (nextStopFrom(walk, x, dir) == null) {
                        break;
                    }
                    continue;
                }
                double end = dir > 0 ? len : 0.0;
                ticks += runTicks(run + Math.abs(end - x), startSpeed);
                run = 0.0;
                startSpeed = 0.0;
                RailPath turned = dir > 0 ? turnedPath(walk, end) : null;
                if (turned != null) {
                    walk = turned;
                    x = turnStartArc(turned);
                } else {
                    x = end;
                    dir = -dir;
                }
                if (nextStopFrom(walk, x, dir) == null) {
                    break;
                }
                continue;
            }
            ticks += runTicks(run + Math.abs(stopArc(walk, stop) - x), startSpeed);
            run = 0.0;
            startSpeed = 0.0;
            x = stopArc(walk, stop);
            if (wanted.test(stop)) {
                visits.add(new Visit(
                    ticks,
                    label,
                    terminalFrom(walk, stop, dir),
                    stop.terminus(),
                    false));
            }
            ticks += (stop.dwellTicks() > 0 ? stop.dwellTicks() : this.config.dwellTicks) + DEPART_DELAY_TICKS;
            if (!stop.direction().isEmpty()) {
                label = stop.direction();
            }
            if (stop.terminus()) {
                RailPath turned = dir > 0 ? turnedPath(walk, x) : null;
                if (turned != null) {
                    walk = turned;
                    x = turnStartArc(turned);
                } else {
                    dir = -dir;
                }
            }
        }
        return visits;
    }

    // Ticks to cover a distance from a starting speed and stop at its end, accelerating to top speed and braking at the configured rate.
    private double runTicks(double distance, double fromSpeed) {
        double accel = Math.max(1.0e-4, this.config.accelPerTick());
        double top = Math.max(1.0e-3, topSpeed());
        double v0 = Math.min(fromSpeed, top);
        double speedUp = (top * top - v0 * v0) / (2.0 * accel);
        double slowDown = top * top / (2.0 * accel);
        if (distance >= speedUp + slowDown) {
            return (top - v0) / accel + top / accel + (distance - speedUp - slowDown) / top;
        }
        double peak = Math.sqrt((2.0 * accel * distance + v0 * v0) / 2.0);
        if (peak <= v0) {
            return v0 > 0.0 ? 2.0 * distance / v0 : 0.0;
        }
        return (peak - v0) / accel + peak / accel;
    }

    // The already-baked path a train turning around at an arc continues on, or null when none is held.
    private RailPath turnedPath(RailPath from, double arc) {
        PathReverse turn = from.reverseAt(arc);
        return turn == null || this.state == null ? null : this.state.bakedPath(turn.key());
    }

    private double turnStartArc(RailPath next) {
        return Math.min(leadToTail(), next.length());
    }

    private double leadToTail() {
        return (this.carCount - 1) * CAR_SPACING;
    }

    private double stopArc(RailPath on, PathStation station) {
        return on.stopArc(station, leadToTail());
    }

    private String terminalFrom(RailPath walk, PathStation from, int dir) {
        PathStation end = from;
        double x = stopArc(walk, from);
        PathStation stop = nextStopFrom(walk, x, dir);
        while (stop != null) {
            end = stop;
            if (stop.terminus()) {
                break;
            }
            x = stopArc(walk, stop);
            stop = nextStopFrom(walk, x, dir);
        }
        return end.name();
    }

    private PathStation nextStopFrom(RailPath walk, double x, int dir) {
        PathStation best = null;
        double bestGap = Double.MAX_VALUE;
        for (PathStation station : walk.stations()) {
            double gap = (stopArc(walk, station) - x) * dir;
            if (gap > 1.0e-3 && gap < bestGap) {
                best = station;
                bestGap = gap;
            }
        }
        return best;
    }

    // Ticks until the train pulls out of its current stop, 0 when it is not dwelling.
    public int ticksUntilDeparture() {
        if (this.phase != Phase.DWELLING) {
            return 0;
        }
        return this.departing ? this.departTimer : Math.max(this.dwellTimer, this.holdTicks) + DEPART_DELAY_TICKS;
    }

    // True while the train is running between stops rather than dwelling at one.
    boolean isRunning() {
        return this.phase == Phase.RUNNING;
    }

    // Names of the stop the train is at or running to and the stop after it on its path, empty where there is none.
    String[] nextTwoStops() {
        List<PathStation> stations = this.path.stations();
        int i = this.nextStationIndex;
        String first = i < stations.size() ? stations.get(i).name() : "";
        String second = i + 1 < stations.size() ? stations.get(i + 1).name() : "";
        return new String[]{first, second};
    }

    private boolean justServed(PathStation station) {
        return this.lastServed != null
            && station.pos().equals(this.lastServed)
            && Math.abs(stopArc(this.path, station) - this.headArc) <= SERVED_REACH;
    }

    private PathStation nextStation() {
        List<PathStation> stations = this.path.stations();
        if (this.nextStationIndex < stations.size()) {
            return stations.get(this.nextStationIndex);
        }
        if (this.path.isLoop() && !stations.isEmpty()) {
            return stations.get(0);
        }
        return null;
    }

    private void playFromLead(SoundEvent sound, float volume) {
        Vec3 pos = leadPos();
        if (!this.world.isLoaded(BlockPos.containing(pos))) {
            return;
        }
        this.world.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.NEUTRAL, volume, 1.0f);
        redrawIfUnseen();
    }

    // Plays a sound bound to the pilot car so it travels with the train, falling back to the lead position when the car is not spawned.
    private void playFromPilot(SoundEvent sound, float volume) {
        MetroCarEntity pilot = this.views.length > 0 ? this.views[0] : null;
        if (pilot == null || pilot.isRemoved()) {
            playFromLead(sound, volume);
            return;
        }
        this.world.playSeededSound(null, pilot, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound),
            SoundSource.NEUTRAL, volume, 1.0f, this.world.getRandom().nextLong());
        redrawIfUnseen();
    }

    // Redraws the train when a player is not tracking a live car that sits within both the simulation and tracking distance of them.
    private void redrawIfUnseen() {
        int chunks = Math.min(this.world.getServer().getPlayerList().getSimulationDistance(), TRACKING_CHUNKS);
        for (ServerPlayer player : this.world.players()) {
            ChunkPos at = player.chunkPosition();
            for (MetroCarEntity car : this.views) {
                if (car == null || car.isRemoved()) {
                    continue;
                }
                ChunkPos carAt = car.chunkPosition();
                boolean near = Math.max(Math.abs(carAt.x() - at.x()), Math.abs(carAt.z() - at.z())) <= chunks;
                if (near && !PlayerLookup.tracking(car).contains(player)) {
                    redraw();
                    return;
                }
            }
        }
    }

    // Serializes the train's motion and display state.
    CompoundTag toNbt() {
        CompoundTag nbt = new CompoundTag();
        nbt.putString("Id", this.id.toString());
        nbt.put("Path", this.path.key().toNbt());
        nbt.putInt("Cars", this.carCount);
        nbt.putBoolean("Lost", this.lost);
        nbt.putDouble("HeadArc", this.headArc);
        nbt.putDouble("Speed", this.speed);
        nbt.putInt("Phase", this.phase.ordinal());
        nbt.putInt("DwellTimer", this.dwellTimer);
        nbt.putBoolean("Collecting", this.collecting);
        nbt.putInt("DwellTicks", this.currentDwellTicks);
        nbt.putInt("NextStation", this.nextStationIndex);
        nbt.putDouble("FiredThrough", this.firedThroughArc);
        nbt.putBoolean("ReverseAfterDwell", this.reverseAfterDwell);
        nbt.putBoolean("Called", this.called);
        nbt.putBoolean("Signalled", this.signalled);
        nbt.putString("PassedTerminal", this.passedTerminal);
        if (this.yard != null) {
            nbt.putLong("Yard", this.yard.asLong());
        }
        nbt.putBoolean("ApproachBraking", this.approachBraking);
        nbt.putDouble("EaseStartArc", this.easeStartArc);
        nbt.putDouble("EaseStartSpeed", this.easeStartSpeed);
        nbt.putBoolean("RingCommitted", this.ringCommitted);
        nbt.putBoolean("Departing", this.departing);
        nbt.putInt("DepartTimer", this.departTimer);
        nbt.putInt("BufferHold", this.bufferHold);
        nbt.putString("Line", this.currentLine);
        nbt.putString("Direction", this.currentDirection);
        nbt.putInt("LineColor", this.currentLineColor);
        nbt.putString("Announcement", this.announcement);
        nbt.putBoolean("Furnaces", this.furnaces);
        nbt.putBoolean("TailFurnace", this.tailFurnace);
        nbt.putBoolean("Gated", this.gated);
        nbt.putBoolean("Paid", this.paid);
        if (this.owner != null) {
            nbt.putString("Owner", this.owner.toString());
        }
        if (this.depot != null) {
            nbt.putLong("Depot", this.depot.asLong());
        }
        nbt.putBoolean("Flipped", this.flipped);
        nbt.putInt("FurnaceCost", this.furnaceCost);
        nbt.putInt("Fuel", this.fuel);
        nbt.putBoolean("Lit", this.lit);
        return nbt;
    }

    // Rebuilds a train from saved data on its baked path.
    static Consist fromNbt(CompoundTag nbt, UUID id, MetroConfig config, RailPath path) {
        Consist consist = new Consist(id, config, path, nbt.getDoubleOr("HeadArc", 0.0), nbt.getIntOr("Cars", 1));
        consist.lost = nbt.getBooleanOr("Lost", false);
        consist.speed = nbt.getDoubleOr("Speed", 0.0);
        int phase = nbt.getIntOr("Phase", 0);
        consist.phase = phase >= 0 && phase < Phase.values().length ? Phase.values()[phase] : Phase.RUNNING;
        consist.dwellTimer = nbt.getIntOr("DwellTimer", 0);
        consist.collecting = nbt.getBooleanOr("Collecting", false);
        consist.currentDwellTicks = nbt.getIntOr("DwellTicks", 0);
        consist.nextStationIndex = nbt.getIntOr("NextStation", 0);
        consist.firedThroughArc = nbt.getDoubleOr("FiredThrough", consist.headArc);
        consist.reverseAfterDwell = nbt.getBooleanOr("ReverseAfterDwell", false);
        consist.called = nbt.getBooleanOr("Called", true);
        consist.signalled = nbt.getBooleanOr("Signalled", false);
        consist.passedTerminal = nbt.getStringOr("PassedTerminal", "");
        consist.yard = nbt.getLong("Yard").map(BlockPos::of).orElse(null);
        consist.approachBraking = nbt.getBooleanOr("ApproachBraking", false);
        consist.easeStartArc = nbt.getDoubleOr("EaseStartArc", 0.0);
        consist.easeStartSpeed = nbt.getDoubleOr("EaseStartSpeed", 0.0);
        consist.ringCommitted = nbt.getBooleanOr("RingCommitted", false);
        consist.departing = nbt.getBooleanOr("Departing", false);
        consist.departTimer = nbt.getIntOr("DepartTimer", 0);
        consist.bufferHold = nbt.getIntOr("BufferHold", 0);
        consist.currentLine = nbt.getStringOr("Line", "");
        consist.currentDirection = nbt.getStringOr("Direction", "");
        consist.currentLineColor = nbt.getIntOr("LineColor", 0xFFF5A623);
        consist.announcement = nbt.getStringOr("Announcement", "");
        consist.furnaces = nbt.getBooleanOr("Furnaces", nbt.getIntOr("Furnace", -1) >= 0);
        consist.tailFurnace = nbt.getBooleanOr("TailFurnace", consist.furnaces);
        consist.gated = nbt.getBooleanOr("Gated", consist.furnaces);
        consist.paid = nbt.getBooleanOr("Paid", false);
        String owner = nbt.getStringOr("Owner", "");
        consist.owner = owner.isEmpty() ? null : UUID.fromString(owner);
        consist.depot = nbt.getLong("Depot").map(BlockPos::of).orElse(null);
        consist.flipped = nbt.getBooleanOr("Flipped", false);
        // Trains paid for before the tail furnace existed carried one blast furnace.
        consist.furnaceCost = nbt.getIntOr("FurnaceCost", consist.paid ? 1 : 0);
        consist.fuel = nbt.getIntOr("Fuel", 0);
        consist.lit = nbt.getBooleanOr("Lit", false);
        consist.keepFinite(0.0);
        return consist;
    }
}
