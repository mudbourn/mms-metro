package info.mudbourn.mmsmetro.client;

import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

// The cabin loop a rider hears from inside a moving metro car.
public class RidingSound extends AbstractTickableSoundInstance {

    // Speed in blocks per tick from which the loop is at full volume, and the top speed of a car that has not synced its own.
    private static final float FULL_SPEED = 0.4f;

    // Volume and pitch range of the cabin loop.
    private static final float MAX_VOLUME = 0.75f;
    private static final float MIN_PITCH = 0.8f;
    private static final float MAX_PITCH = 1.1f;

    // Quietest volume worth starting the loop at.
    private static final float START_VOLUME = 0.01f;
    // Silent ticks before the loop stops itself.
    private static final int SILENT_STOP = 20;

    private static RidingSound current;

    private int silentTicks;

    private final LocalPlayer player;
    private final MetroCarEntity car;

    private RidingSound(LocalPlayer player, MetroCarEntity car) {
        super(SoundEvents.MINECART_INSIDE, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.player = player;
        this.car = car;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.0f;
        this.relative = true;
        this.attenuation = SoundInstance.Attenuation.NONE;
    }

    // Starts the cabin loop while the local player rides a moving metro car, at its audible volume so sound mods that drop silent sounds keep it.
    public static void tick(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || !(player.getVehicle() instanceof MetroCarEntity car)) {
            return;
        }
        if (current != null && client.getSoundManager().isActive(current) && current.car == car) {
            return;
        }
        RidingSound sound = new RidingSound(player, car);
        sound.tick();
        if (sound.volume >= START_VOLUME) {
            current = sound;
            client.getSoundManager().play(sound);
        }
    }

    @Override
    public void tick() {
        if (this.car.isRemoved() || this.player.isRemoved() || this.player.getVehicle() != this.car) {
            stop();
            return;
        }
        float loudness = Mth.clamp(this.car.getSpeed() / Math.min(FULL_SPEED, topSpeed()), 0.0f, 1.0f);
        float ratio = Mth.clamp(this.car.getSpeed() / topSpeed(), 0.0f, 1.0f);
        this.volume = loudness * MAX_VOLUME;
        this.pitch = Mth.lerp(ratio, MIN_PITCH, MAX_PITCH);
        this.silentTicks = this.volume < START_VOLUME ? this.silentTicks + 1 : 0;
        if (this.silentTicks > SILENT_STOP) {
            stop();
        }
    }

    // The train's top speed, at which the loop reaches full pitch.
    private float topSpeed() {
        float top = this.car.getMaxSpeed();
        return top > 0.0f ? top : FULL_SPEED;
    }
}
