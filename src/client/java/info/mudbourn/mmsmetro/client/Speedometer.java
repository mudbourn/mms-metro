package info.mudbourn.mmsmetro.client;

import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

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

    // Orange fill sprite for the bar while riding.
    private static final Identifier FILL = Identifier.fromNamespaceAndPath("mms_metro", "hud/speedometer_progress");
    // Colour of the speed readout.
    private static final int ORANGE = 0xFFFF8C1A;
    // Colour of the readout's outline.
    private static final int OUTLINE = 0xFF000000;

    // True while the local player rides a metro car.
    public static boolean riding() {
        return car() != null;
    }

    // The orange fill sprite while riding, else the given vanilla sprite.
    public static Identifier fillSprite(Identifier fallback) {
        return riding() ? FILL : fallback;
    }

    // Draws the speed above the bar with a "B/s" unit line under it.
    public static void drawSpeed(GuiGraphicsExtractor graphics, Font font) {
        MetroCarEntity car = car();
        int speed = car == null ? 0 : Math.round(car.getSpeed() * TICKS_PER_SECOND);
        int y = graphics.guiHeight() - 24 - font.lineHeight - 2;
        outlined(graphics, font, Component.literal(Integer.toString(speed)), y);
        outlined(graphics, font, Component.literal("B/s"), y + font.lineHeight);
    }

    // Draws centred orange text with a black outline at the given height.
    private static void outlined(GuiGraphicsExtractor graphics, Font font, Component text, int y) {
        int x = (graphics.guiWidth() - font.width(text)) / 2;
        graphics.text(font, text, x + 1, y, OUTLINE, false);
        graphics.text(font, text, x - 1, y, OUTLINE, false);
        graphics.text(font, text, x, y + 1, OUTLINE, false);
        graphics.text(font, text, x, y - 1, OUTLINE, false);
        graphics.text(font, text, x, y, ORANGE, false);
    }
}
