package info.mudbourn.mmsmetro.client;

import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

// One looping rail sound per car, silent while parked and swelling with speed.
public class RollingSound extends AbstractTickableSoundInstance {

    // Fallback top speed, in blocks per tick, for a car that has not synced its own.
    private static final float FULL_SPEED = 0.4f;

    // Volume and pitch range of the rolling loop.
    private static final float MAX_VOLUME = 0.6f;
    private static final float MIN_PITCH = 0.8f;
    private static final float MAX_PITCH = 1.1f;

    // Distance in blocks at which the loop fades out, matching the sound engine's cutoff.
    private static final double RANGE = 16.0;

    private final MetroCarEntity car;

    public RollingSound(MetroCarEntity car) {
        super(SoundEvents.MINECART_RIDING, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.car = car;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.0f;
        this.x = car.getX();
        this.y = car.getY();
        this.z = car.getZ();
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
        this.x = this.car.getX();
        this.y = this.car.getY();
        this.z = this.car.getZ();
        float ratio = Mth.clamp(this.car.getSpeed() / topSpeed(), 0.0f, 1.0f);
        this.volume = ratio * MAX_VOLUME * falloff();
        this.pitch = Mth.lerp(ratio, MIN_PITCH, MAX_PITCH);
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

    // The train's top speed, at which the loop reaches full volume and pitch.
    private float topSpeed() {
        float top = this.car.getMaxSpeed();
        return top > 0.0f ? top : FULL_SPEED;
    }
}
