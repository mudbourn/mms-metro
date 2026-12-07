package info.mudbourn.mmsmetro.client;

import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

// One looping rail sound per car, silent while parked and swelling with speed.
public class RollingSound extends AbstractTickableSoundInstance {

    // Speed in blocks per tick at which the sound reaches full volume.
    private static final float FULL_SPEED = 0.4f;

    // Volume and pitch range of the rolling loop.
    private static final float MAX_VOLUME = 0.6f;
    private static final float MIN_PITCH = 0.8f;
    private static final float MAX_PITCH = 1.1f;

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
        float ratio = Mth.clamp(this.car.getSpeed() / FULL_SPEED, 0.0f, 1.0f);
        this.volume = ratio * MAX_VOLUME;
        this.pitch = Mth.lerp(ratio, MIN_PITCH, MAX_PITCH);
    }
}
