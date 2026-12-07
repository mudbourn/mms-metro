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

    // Speed in blocks per tick at which the cabin loop reaches full volume.
    private static final float FULL_SPEED = 0.4f;

    private static final float MAX_VOLUME = 0.75f;

    private static RidingSound current;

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

    // Starts the cabin loop when the local player boards a metro car.
    public static void tick(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || !(player.getVehicle() instanceof MetroCarEntity car)) {
            return;
        }
        if (current != null && !current.isStopped() && current.car == car) {
            return;
        }
        current = new RidingSound(player, car);
        client.getSoundManager().play(current);
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        if (this.car.isRemoved() || this.player.isRemoved() || this.player.getVehicle() != this.car) {
            stop();
            return;
        }
        float ratio = Mth.clamp(this.car.getSpeed() / FULL_SPEED, 0.0f, 1.0f);
        this.volume = ratio * MAX_VOLUME;
    }
}
