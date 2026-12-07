package info.mudbourn.mmsmetro.client;

import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import net.minecraft.client.Minecraft;

// Speed readings shown on the experience bar while the player rides a metro car.
public final class Speedometer {

    private static final float TICKS_PER_SECOND = 20.0f;

    private Speedometer() {
    }

    // The car the local player is riding, or null when on foot or in another vehicle.
    private static MetroCarEntity car() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || !(client.player.getVehicle() instanceof MetroCarEntity car)) {
            return null;
        }
        return car;
    }

    // Bar fill from 0 to 1, or the given fallback when not riding.
    public static float progress(float fallback) {
        MetroCarEntity car = car();
        if (car == null) {
            return fallback;
        }
        double top = Math.max(1.0e-3, car.getMaxSpeed());
        return (float) Math.max(0.0, Math.min(1.0, car.getSpeed() / top));
    }

    // Speed in blocks per second as the level number, or the given fallback when not riding.
    public static int level(int fallback) {
        MetroCarEntity car = car();
        if (car == null) {
            return fallback;
        }
        return Math.round(car.getSpeed() * TICKS_PER_SECOND);
    }
}
