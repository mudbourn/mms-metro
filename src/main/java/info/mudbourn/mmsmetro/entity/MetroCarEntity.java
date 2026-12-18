package info.mudbourn.mmsmetro.entity;

import info.mudbourn.mmsmetro.registry.ModParticles;
import info.mudbourn.mmsmetro.train.ConsistManager;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

// A train car: a pure display entity driven by the consist, not vanilla physics.
public class MetroCarEntity extends Entity {

    // Position along the path in blocks.
    private static final EntityDataAccessor<Float> ARC_LENGTH =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    // Zero for the lead car, increasing toward the tail.
    private static final EntityDataAccessor<Integer> CAR_INDEX =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.INT);

    // Path-derived orientation synced to the client.
    private static final EntityDataAccessor<Float> PATH_YAW =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    private static final EntityDataAccessor<Float> PATH_PITCH =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    // Onboard HUD line name.
    private static final EntityDataAccessor<String> HUD_LINE =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.STRING);

    private static final EntityDataAccessor<String> HUD_DIRECTION =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.STRING);

    private static final EntityDataAccessor<String> HUD_NEXT_STATION =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.STRING);

    private static final EntityDataAccessor<String> HUD_ANNOUNCEMENT =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.STRING);

    private static final EntityDataAccessor<Boolean> HUD_WAITING =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.BOOLEAN);

    // ARGB colour the HUD tints the line name with.
    private static final EntityDataAccessor<Integer> HUD_LINE_COLOR =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.INT);

    // Stall text sent once the train ahead has moved off but the buffer hold still runs.
    public static final String STALL_CLEARED = "cleared";

    // Block of the train this one is stalled behind, as "x, y, z", or empty when it is not stalled.
    private static final EntityDataAccessor<String> HUD_STALL =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.STRING);

    // True while the train is braking into a station.
    private static final EntityDataAccessor<Boolean> HUD_ARRIVING =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.BOOLEAN);

    // Cars in the whole train, synced so the client can tell when some are missing.
    private static final EntityDataAccessor<Integer> CAR_COUNT =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.INT);

    // The train id as a string, synced so the client can group a train's cars.
    private static final EntityDataAccessor<String> CONSIST_ID =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.STRING);

    // True for the furnace car of a train.
    private static final EntityDataAccessor<Boolean> FURNACE =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.BOOLEAN);

    // True while the furnace car burns fuel.
    private static final EntityDataAccessor<Boolean> FURNACE_LIT =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.BOOLEAN);

    // True on every car of a train whose furnace burns fuel, so the train glows.
    private static final EntityDataAccessor<Boolean> TRAIN_LIT =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.BOOLEAN);

    // True when the car body faces against the path, after the train turned around.
    private static final EntityDataAccessor<Boolean> FLIPPED =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.BOOLEAN);

    // Train speed in blocks per tick, for the speedometer.
    private static final EntityDataAccessor<Float> SPEED =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    // Top speed of the train in blocks per tick, from the server config, for the speedometer.
    private static final EntityDataAccessor<Float> MAX_SPEED =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    // True when the car shows its line colour instead of plain white.
    private static final EntityDataAccessor<Boolean> TINTED =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.BOOLEAN);

    // Path position carried through the DataTracker, which the client drives the body from.
    private static final EntityDataAccessor<Float> POS_X =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    private static final EntityDataAccessor<Float> POS_Y =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    private static final EntityDataAccessor<Float> POS_Z =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    // Previous tracked orientation for client-side interpolation.
    private float prevPathYaw;
    private float prevPathPitch;

    // The arc seen on the client last tick.
    private float lastClientArc;
    // Arc length the car is drawn at, smoothed against uneven server updates.
    private double shownArc = Double.NaN;
    // Smoothed per-tick arc advance used to carry the car between server updates.
    private double shownStep;
    // Last synced position the smoother saw.
    private Vec3 seenPos;
    // Unit direction of travel at the last synced position.
    private Vec3 travelDir = Vec3.ZERO;
    // Share of the arc error corrected on each server update.
    private static final double SMOOTH_POSITION = 0.5;
    // Share of the arc error folded into the per-tick advance on each server update.
    private static final double SMOOTH_STEP = 0.25;
    // Ticks the car keeps coasting without a server update before it holds still.
    private static final int COAST_TICKS = 3;
    // Furthest the drawn car may sit from the synced position along the track.
    private static final double MAX_LEAD = 0.75;
    // Ticks since the last server update.
    private int staleTicks;
    // Synced arc length at the last server update the smoother saw.
    private double lastSmoothedArc;

    // An arc step larger than this between ticks snaps the car to its new pose.
    private static final float ARC_DISCONTINUITY = 8.0f;

    // The id of the train this car is a view of.
    private UUID consistId = UUID.randomUUID();

    // The rail and heading an older version saved, read only to migrate the car into a saved train.
    private BlockPos pathOrigin;

    private Direction pathInitialDir;

    private boolean spawnedView;

    public MetroCarEntity(EntityType<? extends MetroCarEntity> type, Level world) {
        super(type, world);
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ARC_LENGTH, 0.0f);
        builder.define(CAR_INDEX, 0);
        builder.define(CAR_COUNT, 0);
        builder.define(PATH_YAW, 0.0f);
        builder.define(PATH_PITCH, 0.0f);
        builder.define(HUD_LINE, "");
        builder.define(HUD_DIRECTION, "");
        builder.define(HUD_NEXT_STATION, "");
        builder.define(HUD_ANNOUNCEMENT, "");
        builder.define(HUD_WAITING, false);
        builder.define(HUD_LINE_COLOR, 0xFFF5A623);
        builder.define(HUD_ARRIVING, false);
        builder.define(HUD_STALL, "");
        builder.define(CONSIST_ID, "");
        builder.define(FURNACE, false);
        builder.define(FURNACE_LIT, false);
        builder.define(TRAIN_LIT, false);
        builder.define(FLIPPED, false);
        builder.define(SPEED, 0.0f);
        builder.define(MAX_SPEED, 0.0f);
        builder.define(TINTED, false);
        builder.define(POS_X, 0.0f);
        builder.define(POS_Y, 0.0f);
        builder.define(POS_Z, 0.0f);
    }

    // Publishes this tick's path position onto the DataTracker.
    public void setTrackedPos(double x, double y, double z) {
        this.entityData.set(POS_X, (float) x);
        this.entityData.set(POS_Y, (float) y);
        this.entityData.set(POS_Z, (float) z);
    }

    // True once the server has published a path position, so the car is never pulled toward the origin before it arrives.
    private boolean hasTrackedPos() {
        return this.entityData.get(POS_X) != 0.0f || this.entityData.get(POS_Y) != 0.0f || this.entityData.get(POS_Z) != 0.0f;
    }

    private Vec3 trackedPos() {
        return new Vec3(this.entityData.get(POS_X), this.entityData.get(POS_Y), this.entityData.get(POS_Z));
    }

    // Mirrors the synced train id onto the client.
    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> data) {
        super.onSyncedDataUpdated(data);
        if (CONSIST_ID.equals(data)) {
            String synced = this.entityData.get(CONSIST_ID);
            if (!synced.isEmpty()) {
                try {
                    this.consistId = UUID.fromString(synced);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        if (this.tickCount == 0) {
            this.prevPathYaw = this.getPathYaw();
            this.prevPathPitch = this.getPathPitch();
            this.lastClientArc = this.getArcLength();
        }
    }

    public String getHudLine() {
        return this.entityData.get(HUD_LINE);
    }

    public String getHudDirection() {
        return this.entityData.get(HUD_DIRECTION);
    }

    public String getHudNextStation() {
        return this.entityData.get(HUD_NEXT_STATION);
    }

    public String getHudAnnouncement() {
        return this.entityData.get(HUD_ANNOUNCEMENT);
    }

    public boolean isHudWaiting() {
        return this.entityData.get(HUD_WAITING);
    }

    public int getHudLineColor() {
        return this.entityData.get(HUD_LINE_COLOR);
    }

    public boolean isHudArriving() {
        return this.entityData.get(HUD_ARRIVING);
    }

    // Sets the shared onboard readout.
    public void setHudInfo(String line, String direction, String nextStation, boolean waiting, int lineColor, boolean arriving) {
        if (!this.entityData.get(HUD_LINE).equals(line)) {
            this.entityData.set(HUD_LINE, line);
        }
        if (!this.entityData.get(HUD_DIRECTION).equals(direction)) {
            this.entityData.set(HUD_DIRECTION, direction);
        }
        if (!this.entityData.get(HUD_NEXT_STATION).equals(nextStation)) {
            this.entityData.set(HUD_NEXT_STATION, nextStation);
        }
        if (this.entityData.get(HUD_WAITING) != waiting) {
            this.entityData.set(HUD_WAITING, waiting);
        }
        if (this.entityData.get(HUD_LINE_COLOR) != lineColor) {
            this.entityData.set(HUD_LINE_COLOR, lineColor);
        }
        if (this.entityData.get(HUD_ARRIVING) != arriving) {
            this.entityData.set(HUD_ARRIVING, arriving);
        }
    }

    public void setHudAnnouncement(String announcement) {
        if (!this.entityData.get(HUD_ANNOUNCEMENT).equals(announcement)) {
            this.entityData.set(HUD_ANNOUNCEMENT, announcement);
        }
    }

    public String getHudStall() {
        return this.entityData.get(HUD_STALL);
    }

    public void setHudStall(String stall) {
        if (!this.entityData.get(HUD_STALL).equals(stall)) {
            this.entityData.set(HUD_STALL, stall);
        }
    }

    public boolean isFurnace() {
        return this.entityData.get(FURNACE);
    }

    public void setFurnace(boolean value) {
        if (this.entityData.get(FURNACE) != value) {
            this.entityData.set(FURNACE, value);
        }
    }

    public boolean isTrainLit() {
        return this.entityData.get(TRAIN_LIT);
    }

    public void setTrainLit(boolean value) {
        if (this.entityData.get(TRAIN_LIT) != value) {
            this.entityData.set(TRAIN_LIT, value);
        }
    }

    public boolean isFlipped() {
        return this.entityData.get(FLIPPED);
    }

    public void setFlipped(boolean value) {
        if (this.entityData.get(FLIPPED) != value) {
            this.entityData.set(FLIPPED, value);
        }
    }

    public boolean isFurnaceLit() {
        return this.entityData.get(FURNACE_LIT);
    }

    public void setFurnaceLit(boolean value) {
        if (this.entityData.get(FURNACE_LIT) != value) {
            this.entityData.set(FURNACE_LIT, value);
        }
    }

    // Train speed in blocks per tick.
    public float getSpeed() {
        return this.entityData.get(SPEED);
    }

    public void setSpeed(float value) {
        if (this.entityData.get(SPEED) != value) {
            this.entityData.set(SPEED, value);
        }
    }

    // Top speed of the train in blocks per tick.
    public float getMaxSpeed() {
        return this.entityData.get(MAX_SPEED);
    }

    public void setMaxSpeed(float value) {
        if (this.entityData.get(MAX_SPEED) != value) {
            this.entityData.set(MAX_SPEED, value);
        }
    }

    public boolean isTinted() {
        return this.entityData.get(TINTED);
    }

    public void setTinted(boolean value) {
        if (this.entityData.get(TINTED) != value) {
            this.entityData.set(TINTED, value);
        }
    }

    public float getArcLength() {
        return this.entityData.get(ARC_LENGTH);
    }

    public void setArcLength(float value) {
        this.entityData.set(ARC_LENGTH, value);
    }

    public float getPathYaw() {
        return this.entityData.get(PATH_YAW);
    }

    public void setPathYaw(float value) {
        this.entityData.set(PATH_YAW, value);
    }

    public float getPathPitch() {
        return this.entityData.get(PATH_PITCH);
    }

    public void setPathPitch(float value) {
        this.entityData.set(PATH_PITCH, value);
    }

    // Interpolated orientation for rendering, snapping across a jump too large to be motion.
    public float getLerpedPathYaw(float tickDelta) {
        float target = this.getPathYaw();
        if (Math.abs(Mth.degreesDifference(this.prevPathYaw, target)) > 135.0f) {
            return target;
        }
        return Mth.rotLerp(tickDelta, this.prevPathYaw, target);
    }

    public float getLerpedPathPitch(float tickDelta) {
        return Mth.lerp(tickDelta, this.prevPathPitch, this.getPathPitch());
    }

    // Height of the chimney top above the car origin.
    private static final double CHIMNEY_TOP = 1.5;
    // One-in-N chance of a smoke puff per tick.
    private static final int CHIMNEY_SMOKE_ODDS = 4;
    // Upward speed of a smoke puff.
    private static final double CHIMNEY_SMOKE_RISE = 0.03;

    // Friction per block per tick of speed lost, so a normal station brake grinds at about a third.
    private static final double BRAKE_GRIND = 3.0;
    // Speed lost per tick that counts as a full brake to the ear, and the speed below which its sound fades.
    private static final double FULL_BRAKE = 0.03;
    private static final double BRAKE_FADE_SPEED = 0.1;
    // Friction of a full curve on the outer wheels, and the share of it the inner wheels feel.
    private static final double CURVE_GRIND = 0.5;
    private static final double INNER_SHARE = 0.35;
    // Degrees turned in one tick that count as a full curve or a full change of slope.
    private static final double FULL_BEND = 45.0;
    // Friction of the knock where the track changes slope.
    private static final double CREST_GRIND = 0.25;
    // Speed in blocks per tick at which full friction throws one spark per wheel per tick.
    private static final double GRIND_SPEED = 1.5;
    // Speed in blocks per tick below which the wheels throw no sparks.
    private static final double GRIND_MIN_SPEED = 0.15;
    // Share of the wheel heat a still car keeps each tick, less the faster it moves, and the heat below which a wheel is cold.
    private static final double HEAT_KEPT = 0.75;
    private static final double HEAT_CUTOFF = 0.02;
    // Where the wheels meet the rail, from the car origin.
    private static final double WHEEL_SIDE = 0.55;
    private static final double WHEEL_HEIGHT = 0.15;
    private static final double WHEEL_END = 0.4;
    // Speed sparks leave the wheel at, outward and upward.
    private static final double SPARK_OUT = 0.5;
    private static final double SPARK_UP = 0.49;
    // Share of the car's own motion the sparks keep.
    private static final double SPARK_CARRY = 0.75;
    // Sparks each wheel on the left and right throws per tick.
    private double leftHeat;
    private double rightHeat;
    // How hard the brakes sound, from 0 to 1.
    private double brakeGrind;
    // Speed the client saw last tick.
    private float lastSpeed;

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide() && hasTrackedPos()) {
            snapOnDiscontinuity();
            this.moveOrInterpolateTo(smoothedPos(), this.getYRot(), this.getXRot());
            this.getInterpolation().interpolate();
            emitSmoke();
            emitSparks();
        }
        this.prevPathYaw = this.getPathYaw();
        this.prevPathPitch = this.getPathPitch();
    }

    // Puffs campfire-style smoke from the chimney top while the furnace burns.
    private void emitSmoke() {
        if (!this.isFurnaceLit() || this.random.nextInt(CHIMNEY_SMOKE_ODDS) != 0) {
            return;
        }
        this.level().addParticle(
            ParticleTypes.CAMPFIRE_COSY_SMOKE,
            this.getX(),
            this.getY() + CHIMNEY_TOP,
            this.getZ(),
            0.0,
            CHIMNEY_SMOKE_RISE,
            0.0);
    }

    // Heats the wheels by how hard they grind on the rail this tick and throws sparks to match.
    private void emitSparks() {
        double speed = Math.max(this.lastSpeed, this.getSpeed());
        double lost = Math.max(0.0, this.lastSpeed - this.getSpeed());
        double braking = Math.min(1.0, lost * BRAKE_GRIND);
        this.brakeGrind = Math.min(1.0, lost / FULL_BRAKE) * Math.min(1.0, this.getSpeed() / BRAKE_FADE_SPEED);
        this.lastSpeed = this.getSpeed();
        Vec3 motion = this.position().subtract(this.oldPosition());
        double kept = HEAT_KEPT / (1.0 + motion.length());
        this.leftHeat *= kept;
        this.rightHeat *= kept;
        if (speed >= GRIND_MIN_SPEED && motion.length() <= ARC_DISCONTINUITY) {
            float turn = Mth.degreesDifference(this.prevPathYaw, this.getPathYaw());
            double curve = Math.abs(turn) > 135.0f ? 0.0 : bend(turn) * CURVE_GRIND;
            double shared = braking + slopeGrind();
            double scale = speed / GRIND_SPEED;
            this.leftHeat = Math.max(this.leftHeat, (shared + curve * (turn > 0.0f ? 1.0 : INNER_SHARE)) * scale);
            this.rightHeat = Math.max(this.rightHeat, (shared + curve * (turn < 0.0f ? 1.0 : INNER_SHARE)) * scale);
        }
        spraySide(-1, this.leftHeat, motion);
        spraySide(1, this.rightHeat, motion);
    }

    // Heat of the hottest wheels, in sparks per wheel per tick.
    public double getGrindHeat() {
        return Math.max(this.leftHeat, this.rightHeat);
    }

    // How hard the brakes sound, from 0 to 1, whatever the train's speed.
    public double getBrakeGrind() {
        return this.brakeGrind;
    }

    // Where the hottest wheels touch the rail.
    public Vec3 getGrindPos() {
        int side = Double.compare(this.rightHeat, this.leftHeat);
        Vec3 across = Vec3.directionFromRotation(0.0f, this.getPathYaw() + 90.0f);
        return this.position().add(across.scale(side * WHEEL_SIDE)).add(0.0, WHEEL_HEIGHT, 0.0);
    }

    // Share of a full bend that a change of angle in one tick makes.
    private static double bend(float degrees) {
        return Math.min(1.0, Math.abs(degrees) / FULL_BEND);
    }

    // Friction from the track changing slope, none along a steady climb or descent.
    private double slopeGrind() {
        return bend(this.getPathPitch() - this.prevPathPitch) * CREST_GRIND;
    }

    // Sprays sparks outward from the two wheels on one side, spread along the track covered this tick.
    private void spraySide(int side, double heat, Vec3 motion) {
        if (heat < HEAT_CUTOFF) {
            return;
        }
        Vec3 ahead = Vec3.directionFromRotation(this.getPathPitch(), this.getPathYaw());
        Vec3 across = Vec3.directionFromRotation(0.0f, this.getPathYaw() + 90.0f);
        Vec3 up = across.cross(ahead);
        Vec3 velocity = across.scale(side * SPARK_OUT)
            .add(up.scale(SPARK_UP))
            .add(motion.scale(SPARK_CARRY));
        for (int end = -1; end <= 1; end += 2) {
            Vec3 wheel = this.position()
                .add(across.scale(side * WHEEL_SIDE))
                .add(up.scale(WHEEL_HEIGHT))
                .add(ahead.scale(end * WHEEL_END));
            int sparks = Mth.floor(heat + this.random.nextDouble());
            for (int i = 0; i < sparks; i++) {
                Vec3 from = wheel.subtract(motion.scale(this.random.nextDouble()));
                this.level().addParticle(
                    ModParticles.WHEEL_SPARK,
                    from.x,
                    from.y,
                    from.z,
                    velocity.x,
                    velocity.y,
                    velocity.z);
            }
        }
    }

    // Clears the interpolator and orientation baseline when the arc jumps.
    private void snapOnDiscontinuity() {
        float arc = this.getArcLength();
        if (Math.abs(arc - this.lastClientArc) > ARC_DISCONTINUITY) {
            this.getInterpolation().cancel();
            this.snapTo(trackedPos(), this.getYRot(), this.getXRot());
            this.shownArc = Double.NaN;
            this.prevPathYaw = this.getPathYaw();
            this.prevPathPitch = this.getPathPitch();
        }
        this.lastClientArc = arc;
    }

    // Next drawn position: the synced position slid along the direction of travel by the smoothed arc offset.
    private Vec3 smoothedPos() {
        Vec3 target = trackedPos();
        double arc = this.getArcLength();
        if (Double.isNaN(this.shownArc)) {
            this.shownArc = arc;
            this.shownStep = 0.0;
            this.seenPos = target;
            this.travelDir = Vec3.ZERO;
            this.lastSmoothedArc = arc;
            this.staleTicks = 0;
            return target;
        }
        double predicted = this.shownArc + this.shownStep;
        if (!target.equals(this.seenPos)) {
            Vec3 moved = target.subtract(this.seenPos);
            if (moved.lengthSqr() > 1.0e-8) {
                this.travelDir = moved.normalize().scale(Math.signum(arc - this.lastSmoothedArc));
            }
            double error = arc - predicted;
            this.shownArc = predicted + error * SMOOTH_POSITION;
            this.shownStep += error * SMOOTH_STEP;
            this.seenPos = target;
            this.lastSmoothedArc = arc;
            this.staleTicks = 0;
        } else if (this.getSpeed() > 0.0f && this.staleTicks < COAST_TICKS) {
            this.shownArc = predicted;
            this.staleTicks++;
        } else {
            this.shownArc += (arc - this.shownArc) * SMOOTH_POSITION;
            this.shownStep = 0.0;
        }
        double lead = Mth.clamp(this.shownArc - arc, -MAX_LEAD, MAX_LEAD);
        this.shownArc = arc + lead;
        return target.add(this.travelDir.scale(lead));
    }

    // Smooths the car's position between per-tick teleports.
    @Override
    protected InterpolationHandler createInterpolationHandler() {
        return LinearInterpolationHandler.create(this, 1);
    }

    public UUID getConsistId() {
        return this.consistId;
    }

    public void setConsistId(UUID value) {
        this.consistId = value;
        this.entityData.set(CONSIST_ID, value.toString());
    }

    public int getCarIndex() {
        return this.entityData.get(CAR_INDEX);
    }

    public void setCarIndex(int value) {
        this.entityData.set(CAR_INDEX, value);
    }

    public int getCarCount() {
        return this.entityData.get(CAR_COUNT);
    }

    public void setCarCount(int value) {
        if (this.entityData.get(CAR_COUNT) != value) {
            this.entityData.set(CAR_COUNT, value);
        }
    }

    public BlockPos getPathOrigin() {
        return this.pathOrigin;
    }

    public Direction getPathInitialDir() {
        return this.pathInitialDir;
    }

    // True for the entities the saved train spawns, false for cars an older version saved.
    public boolean isView() {
        return this.spawnedView;
    }

    public void markView() {
        this.spawnedView = true;
    }

    @Override
    protected void readAdditionalSaveData(ValueInput view) {
        this.setArcLength(view.getFloatOr("ArcLength", 0.0f));
        this.setCarIndex(view.getIntOr("CarIndex", 0));
        this.setPathYaw(view.getFloatOr("PathYaw", 0.0f));
        this.setPathPitch(view.getFloatOr("PathPitch", 0.0f));
        this.prevPathYaw = this.getPathYaw();
        this.prevPathPitch = this.getPathPitch();
        String stored = view.getStringOr("ConsistId", "");
        if (!stored.isEmpty()) {
            try {
                this.setConsistId(UUID.fromString(stored));
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (view.getIntOr("PathOriginSet", 0) != 0) {
            this.pathOrigin = new BlockPos(
                view.getIntOr("PathOriginX", 0), view.getIntOr("PathOriginY", 0), view.getIntOr("PathOriginZ", 0));
        }
        this.pathInitialDir = parseHorizontalDir(view.getStringOr("PathInitialDir", ""));
    }

    // The horizontal direction a saved name spells, or null.
    private static Direction parseHorizontalDir(String name) {
        return switch (name) {
            case "north" -> Direction.NORTH;
            case "south" -> Direction.SOUTH;
            case "east" -> Direction.EAST;
            case "west" -> Direction.WEST;
            default -> null;
        };
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput view) {
    }

    // Never saved with the chunk or a rider.
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean save(ValueOutput view) {
        return false;
    }

    // Seat slots as {forward, lateral} offsets in blocks, back row against the rear wall first.
    private static final double[][] SEAT_SLOTS = {
        {-0.3, 0.0},
        {-0.3, -0.3}, {-0.3, 0.3},
        {0.2, -0.3}, {0.2, 0.3},
    };
    private static final int MAX_PASSENGERS = SEAT_SLOTS.length;
    private static final double SEAT_HEIGHT = 0.35;

    // Most a rider sinks to keep their head under a low ceiling.
    private static final double MAX_DUCK = 0.3;

    // Gap kept between a ducking rider's eyes and the ceiling.
    private static final double DUCK_CLEARANCE = 0.05;

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
        if (this.level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (this.isFurnace() && ConsistManager.useFurnace((ServerLevel) this.level(), this, player, hand)) {
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive() || this.isFurnace()) {
            return InteractionResult.PASS;
        }
        if (this.isVehicle()) {
            return InteractionResult.PASS;
        }
        if (ConsistManager.isOutOfService((ServerLevel) this.level(), this)) {
            player.sendOverlayMessage(Component.translatable("message.mms_metro.out_of_service"));
            return InteractionResult.FAIL;
        }

        boolean hop = player.getVehicle() instanceof MetroCarEntity && player.getVehicle() != this;
        return player.startRiding(this, hop, false) ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    public void putOffPassengers() {
        for (Entity passenger : List.copyOf(this.getPassengers())) {
            passenger.stopRiding();
            Vec3 platform = passenger instanceof LivingEntity rider ? platformBeside(rider) : null;
            if (platform != null) {
                passenger.teleportTo(platform.x, platform.y, platform.z);
            }
        }
    }

    private Vec3 platformBeside(LivingEntity rider) {
        Direction right = Direction.fromYRot(this.getPathYaw()).getClockWise();
        for (int dy : new int[]{0, 1, -1}) {
            for (Direction side : new Direction[]{right, right.getOpposite()}) {
                BlockPos pos = this.blockPosition().relative(side).above(dy);
                double floor = this.level().getBlockFloorHeight(pos);
                if (!DismountHelper.isBlockFloorValid(floor)) {
                    continue;
                }

                Vec3 spot = Vec3.upFromBottomCenterOf(pos, floor);
                if (DismountHelper.canDismountTo(this.level(), spot, rider, Pose.STANDING)) {
                    return spot;
                }
            }
        }

        return null;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return !this.isFurnace() && this.getPassengers().size() < MAX_PASSENGERS;
    }

    // Seats each rider at a distinct slot rotated by the car's path heading and slope.
    @Override
    public Vec3 getPassengerRidingPosition(Entity passenger) {
        int index = this.getPassengers().indexOf(passenger);
        if (index < 0 || index >= SEAT_SLOTS.length) {
            index = 0;
        }
        double lateral = SEAT_SLOTS[index][1];
        // Tilt the seat's forward offset and height with the car body on a slope.
        double pitchRad = Math.toRadians(this.isFlipped() ? -this.getPathPitch() : this.getPathPitch());
        double tiltSin = Math.sin(pitchRad);
        double tiltCos = Math.cos(pitchRad);
        double forward = SEAT_SLOTS[index][0] * tiltCos + SEAT_HEIGHT * tiltSin;
        double height = SEAT_HEIGHT * tiltCos - SEAT_SLOTS[index][0] * tiltSin;

        double yawRad = Math.toRadians(this.getSeatYaw());
        double sin = Math.sin(yawRad);
        double cos = Math.cos(yawRad);
        double dx = -sin * forward + cos * lateral;
        double dz = cos * forward + sin * lateral;
        Vec3 seat = this.position().add(dx, height, dz);
        return seat.subtract(0.0, duck(seat, passenger), 0.0);
    }

    // How far a rider sinks so the eye box, which spans neighbouring columns on turns, clears a ceiling a little above them, or 0.
    private double duck(Vec3 seat, Entity passenger) {
        double eye = seat.y + passenger.getEyeHeight();
        double half = passenger.getBbWidth() * 0.4;
        int ceilingY = Mth.floor(eye);
        boolean blocked = false;
        for (int x = Mth.floor(seat.x - half); x <= Mth.floor(seat.x + half); x++) {
            for (int z = Mth.floor(seat.z - half); z <= Mth.floor(seat.z + half); z++) {
                BlockPos ceiling = new BlockPos(x, ceilingY, z);
                if (this.level().getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
                    return 0.0;
                }
                if (this.level().getBlockState(ceiling).isSuffocating(this.level(), ceiling)) {
                    blocked = true;
                }
            }
        }
        if (!blocked) {
            return 0.0;
        }
        double duck = eye - ceilingY + DUCK_CLEARANCE;
        return duck <= MAX_DUCK ? duck : 0.0;
    }

    // Heading the seats face, which stays with the car body when the train turns around.
    public float getSeatYaw() {
        return this.getPathYaw() + (this.isFlipped() ? 180.0f : 0.0f);
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction moveFunction) {
        super.positionRider(passenger, moveFunction);
        clampRotation(passenger);
    }

    @Override
    public void onPassengerTurned(Entity passenger) {
        clampRotation(passenger);
    }

    // Turns the rider's body to the seat heading and leaves the camera free to look all the way round.
    private void clampRotation(Entity passenger) {
        passenger.setYBodyRot(this.getSeatYaw());
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return true;
    }

    // Lets the attack raycast hit the car.
    @Override
    public boolean isPickable() {
        return !this.isRemoved();
    }

    @Override
    public boolean hurtServer(ServerLevel world, DamageSource source, float amount) {
        if (source.getEntity() instanceof Player player && !this.isRemoved()) {
            ConsistManager.breakCar(world, this, player);
        }
        return false;
    }
}
