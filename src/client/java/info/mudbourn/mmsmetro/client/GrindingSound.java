package info.mudbourn.mmsmetro.client;

import info.mudbourn.mmsmetro.client.compat.SoundPhysicsCompat;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import info.mudbourn.mmsmetro.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Steady metal grind of one train, heard from its loudest car, swelling with the wheels' heat and cutting off soon after it.
public class GrindingSound extends AbstractTickableSoundInstance {

    // Wheel heat, in sparks per wheel per tick, at which the grind is loudest.
    private static final double FULL_HEAT = 1.5;

    // Level of a full brake, so a train slowing into a station is heard at any speed.
    private static final double BRAKE_LEVEL = 0.6;

    // Volume of the hardest grind.
    private static final float MAX_VOLUME = 0.3f;

    // Distance in blocks at which the grind fades out.
    private static final double RANGE = 32.0;

    // Share of the gap to a harder grind closed each tick.
    private static final float ATTACK = 0.8f;
    // Share of the gap to a softer grind closed each tick.
    private static final float RELEASE = 0.5f;
    // Ticks the hardest grind is held, so the gaps between bends and rails do not pulse.
    private static final int HOLD_TICKS = 2;
    // Level below which a grind is over.
    private static final float SILENT_LEVEL = 0.03f;

    // Playing grind of each train, by train id.
    private static final Map<UUID, GrindingSound> PLAYING = new HashMap<>();

    private MetroCarEntity car;
    private float level;
    private float peak;
    private int holdTicks;

    // Follows the loudest car of each grinding train and starts a grind for each one that has none.
    public static void tick(Minecraft client) {
        if (client.level == null || client.player == null) {
            PLAYING.clear();
            return;
        }
        PLAYING.values().removeIf(sound -> !client.getSoundManager().isActive(sound));
        Map<UUID, MetroCarEntity> loudest = new HashMap<>();
        for (Entity entity : client.level.entitiesForRendering()) {
            if (!(entity instanceof MetroCarEntity car) || car.getConsistId() == null || loudness(car) <= 0.0f) {
                continue;
            }
            MetroCarEntity best = loudest.get(car.getConsistId());
            if (best == null || loudness(car) > loudness(best)) {
                loudest.put(car.getConsistId(), car);
            }
        }
        for (Map.Entry<UUID, MetroCarEntity> entry : loudest.entrySet()) {
            GrindingSound playing = PLAYING.get(entry.getKey());
            if (playing != null) {
                playing.car = entry.getValue();
                SoundPhysicsCompat.refresh(client, playing);
                continue;
            }
            GrindingSound sound = new GrindingSound(entry.getValue());
            PLAYING.put(entry.getKey(), sound);
            client.getSoundManager().play(sound);
        }
    }

    private GrindingSound(MetroCarEntity car) {
        super(ModSounds.GRIND, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.car = car;
        this.looping = true;
        this.delay = 0;
        this.attenuation = SoundInstance.Attenuation.NONE;
        follow();
    }

    @Override
    public boolean canPlaySound() {
        return !this.car.isSilent();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        if (this.car.isRemoved()) {
            stop();
            return;
        }
        follow();
        if (this.level < SILENT_LEVEL && this.holdTicks == 0) {
            stop();
        }
    }

    // Moves the grind to the hottest wheels and eases its volume toward the hardest grind of the last few ticks.
    private void follow() {
        Vec3 wheels = this.car.getGrindPos();
        this.x = wheels.x;
        this.y = wheels.y;
        this.z = wheels.z;
        float heat = intensity(this.car);
        if (heat >= this.peak) {
            this.peak = heat;
            this.holdTicks = HOLD_TICKS;
        } else if (this.holdTicks > 0) {
            this.holdTicks--;
        } else {
            this.peak = heat;
        }
        float gap = this.peak - this.level;
        this.level += gap * (gap > 0.0f ? ATTACK : RELEASE);
        this.volume = this.level * MAX_VOLUME * nearness(this.car);
    }

    // How hard the car's wheels or brakes grind, from 0 to 1, rooted so a light grind is still heard.
    private static float intensity(MetroCarEntity car) {
        double wheels = Math.sqrt(Math.min(1.0, car.getGrindHeat() / FULL_HEAT));
        double brakes = Math.sqrt(car.getBrakeGrind()) * BRAKE_LEVEL;
        return (float) Math.max(wheels, brakes);
    }

    // Share of the volume left at the listener's distance from the car.
    private static float nearness(MetroCarEntity car) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return 0.0f;
        }
        double near = 1.0 - Math.min(1.0, player.distanceTo(car) / RANGE);
        return (float) (near * near);
    }

    // How loud the car's grinding is to the listener, from 0 to 1.
    private static float loudness(MetroCarEntity car) {
        return intensity(car) * nearness(car);
    }
}
