package info.mudbourn.mmsmetro.entity;

import info.mudbourn.mmsmetro.MetroAdvancements;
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
import net.minecraft.server.level.ServerPlayer;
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

public class MetroCarEntity extends Entity {

    private static final EntityDataAccessor<Float> ARC_LENGTH =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    private static final EntityDataAccessor<Integer> CAR_INDEX =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.INT);

    private static final EntityDataAccessor<Float> PATH_YAW =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    private static final EntityDataAccessor<Float> PATH_PITCH =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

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

    private static final EntityDataAccessor<Integer> HUD_LINE_COLOR =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.INT);

    public static final String STALL_CLEARED = "cleared";

    private static final EntityDataAccessor<String> HUD_STALL =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.STRING);

    private static final EntityDataAccessor<Boolean> HUD_ARRIVING =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Integer> CAR_COUNT =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.INT);

    private static final EntityDataAccessor<String> CONSIST_ID =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.STRING);

    private static final EntityDataAccessor<Boolean> FURNACE =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Boolean> FURNACE_LIT =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Boolean> TRAIN_LIT =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Boolean> FLIPPED =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Float> SPEED =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    private static final EntityDataAccessor<Float> MAX_SPEED =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    private static final EntityDataAccessor<Boolean> TINTED =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Float> POS_X =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    private static final EntityDataAccessor<Float> POS_Y =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    private static final EntityDataAccessor<Float> POS_Z =
        SynchedEntityData.defineId(MetroCarEntity.class, EntityDataSerializers.FLOAT);

    private float prevPathYaw;
    private float prevPathPitch;

    private float lastClientArc;
    private double shownArc = Double.NaN;
    private double shownStep;
    private Vec3 seenPos;
    private Vec3 travelDir = Vec3.ZERO;
    private static final double SMOOTH_POSITION = 0.5;
    private static final double SMOOTH_STEP = 0.25;
    private static final int COAST_TICKS = 3;
    private static final double MAX_LEAD = 0.75;
    private int staleTicks;
    private double lastSmoothedArc;

    private static final float ARC_DISCONTINUITY = 8.0f;

    private UUID consistId = UUID.randomUUID();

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

    public void setTrackedPos(double x, double y, double z) {
        this.entityData.set(POS_X, (float) x);
        this.entityData.set(POS_Y, (float) y);
        this.entityData.set(POS_Z, (float) z);
    }

    private boolean hasTrackedPos() {
        return this.entityData.get(POS_X) != 0.0f || this.entityData.get(POS_Y) != 0.0f || this.entityData.get(POS_Z) != 0.0f;
    }

    private Vec3 trackedPos() {
        return new Vec3(this.entityData.get(POS_X), this.entityData.get(POS_Y), this.entityData.get(POS_Z));
    }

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

    public float getSpeed() {
        return this.entityData.get(SPEED);
    }

    public void setSpeed(float value) {
        if (this.entityData.get(SPEED) != value) {
            this.entityData.set(SPEED, value);
        }
    }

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

    private static final double CHIMNEY_TOP = 1.5;
    private static final int CHIMNEY_SMOKE_ODDS = 4;
    private static final double CHIMNEY_SMOKE_RISE = 0.03;

    private static final double BRAKE_GRIND = 3.0;
    private static final double FULL_BRAKE = 0.03;
    private static final double BRAKE_FADE_SPEED = 0.1;
    private static final double CURVE_GRIND = 0.5;
    private static final double INNER_SHARE = 0.35;
    private static final double FULL_BEND = 45.0;
    private static final double CREST_GRIND = 0.25;
    private static final double GRIND_SPEED = 1.5;
    private static final double GRIND_MIN_SPEED = 0.15;
    private static final double HEAT_KEPT = 0.75;
    private static final double HEAT_CUTOFF = 0.02;
    private static final double WHEEL_SIDE = 0.55;
    private static final double WHEEL_HEIGHT = 0.15;
    private static final double WHEEL_END = 0.4;
    private static final double SPARK_OUT = 0.5;
    private static final double SPARK_UP = 0.49;
    private static final double SPARK_CARRY = 0.75;
    private double leftHeat;
    private double rightHeat;
    private double brakeGrind;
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

    public double getGrindHeat() {
        return Math.max(this.leftHeat, this.rightHeat);
    }

    public double getBrakeGrind() {
        return this.brakeGrind;
    }

    public Vec3 getGrindPos() {
        int side = Double.compare(this.rightHeat, this.leftHeat);
        Vec3 across = Vec3.directionFromRotation(0.0f, this.getPathYaw() + 90.0f);
        return this.position().add(across.scale(side * WHEEL_SIDE)).add(0.0, WHEEL_HEIGHT, 0.0);
    }

    private static double bend(float degrees) {
        return Math.min(1.0, Math.abs(degrees) / FULL_BEND);
    }

    private double slopeGrind() {
        return bend(this.getPathPitch() - this.prevPathPitch) * CREST_GRIND;
    }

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

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean save(ValueOutput view) {
        return false;
    }

    private static final double[][] SEAT_SLOTS = {
        {-0.3, 0.0},
        {-0.3, -0.3}, {-0.3, 0.3},
        {0.2, -0.3}, {0.2, 0.3},
    };
    private static final int MAX_PASSENGERS = SEAT_SLOTS.length;
    private static final double SEAT_HEIGHT = 0.35;

    private static final double MAX_DUCK = 0.3;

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

        if (!player.startRiding(this, hop, false)) return InteractionResult.PASS;

        if (player instanceof ServerPlayer rider) MetroAdvancements.METRO_BOARD.grant(rider);

        return InteractionResult.SUCCESS;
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

    @Override
    public Vec3 getPassengerRidingPosition(Entity passenger) {
        int index = this.getPassengers().indexOf(passenger);
        if (index < 0 || index >= SEAT_SLOTS.length) {
            index = 0;
        }
        double lateral = SEAT_SLOTS[index][1];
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

    private void clampRotation(Entity passenger) {
        passenger.setYBodyRot(this.getSeatYaw());
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return true;
    }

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
