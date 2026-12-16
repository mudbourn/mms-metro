package info.mudbourn.mmsmetro.client;

import info.mudbourn.mmsmetro.client.compat.SoundPhysicsCompat;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// One looping rail sound per train, heard from its car nearest the listener, silent while parked and swelling with speed.
public class RollingSound extends AbstractTickableSoundInstance {

    // Speed in blocks per tick from which the loop is at full volume, and the top speed of a car that has not synced its own.
    private static final float FULL_SPEED = 0.4f;

    // Volume and pitch range of the rolling loop.
    private static final float MAX_VOLUME = 0.6f;
    private static final float MIN_PITCH = 0.8f;
    private static final float MAX_PITCH = 1.1f;

    // Distance in blocks at which the loop fades out.
    private static final double RANGE = 64.0;

    // Quietest volume worth starting a loop at.
    private static final float START_VOLUME = 0.01f;
    // Silent ticks before a loop stops itself.
    private static final int SILENT_STOP = 20;

    // Playing loop of each train, by train id.
    private static final Map<UUID, RollingSound> PLAYING = new HashMap<>();

    private MetroCarEntity car;
    private int silentTicks;

    // Moves each train's loop to its car nearest the player, and starts one for an audible train that has none, at its audible volume so sound mods that drop silent sounds keep it.
    public static void tick(Minecraft client) {
        if (client.level == null || client.player == null) {
            PLAYING.clear();
            return;
        }
        PLAYING.values().removeIf(sound -> !client.getSoundManager().isActive(sound));
        Map<UUID, MetroCarEntity> nearest = new HashMap<>();
        for (Entity entity : client.level.entitiesForRendering()) {
            if (!(entity instanceof MetroCarEntity car) || car.getConsistId() == null) {
                continue;
            }
            MetroCarEntity best = nearest.get(car.getConsistId());
            if (best == null || client.player.distanceToSqr(car) < client.player.distanceToSqr(best)) {
                nearest.put(car.getConsistId(), car);
            }
        }
        for (Map.Entry<UUID, MetroCarEntity> entry : nearest.entrySet()) {
            RollingSound playing = PLAYING.get(entry.getKey());
            if (playing != null) {
                playing.car = entry.getValue();
                SoundPhysicsCompat.refresh(client, playing);
                continue;
            }
            RollingSound sound = new RollingSound(entry.getValue());
            sound.tick();
            if (sound.volume >= START_VOLUME) {
                PLAYING.put(entry.getKey(), sound);
                client.getSoundManager().play(sound);
            }
        }
    }

    private RollingSound(MetroCarEntity car) {
        super(SoundEvents.MINECART_RIDING, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.car = car;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.0f;
        this.attenuation = SoundInstance.Attenuation.NONE;
        this.x = car.getX();
        this.y = car.getY();
        this.z = car.getZ();
    }

    @Override
    public boolean canPlaySound() {
        return !this.car.isSilent();
    }

    @Override
    public void tick() {
        if (this.car.isRemoved()) {
            stop();
            return;
        }
        this.x = this.car.getX();
        this.y = this.car.getY();
        this.z = this.car.getZ();
        float loudness = Mth.clamp(this.car.getSpeed() / Math.min(FULL_SPEED, topSpeed()), 0.0f, 1.0f);
        float ratio = Mth.clamp(this.car.getSpeed() / topSpeed(), 0.0f, 1.0f);
        this.volume = loudness * MAX_VOLUME * falloff();
        this.pitch = Mth.lerp(ratio, MIN_PITCH, MAX_PITCH);
        this.silentTicks = this.volume < START_VOLUME ? this.silentTicks + 1 : 0;
        if (this.silentTicks > SILENT_STOP) {
            stop();
        }
    }

    // Volume share left at the listener's distance, zero for a rider who hears the cabin loop instead.
    private float falloff() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.getVehicle() instanceof MetroCarEntity) {
            return 0.0f;
        }
        double near = 1.0 - Math.min(1.0, player.distanceTo(this.car) / RANGE);
        return (float) (near * near);
    }

    // The train's top speed, at which the loop reaches full pitch.
    private float topSpeed() {
        float top = this.car.getMaxSpeed();
        return top > 0.0f ? top : FULL_SPEED;
    }
}
