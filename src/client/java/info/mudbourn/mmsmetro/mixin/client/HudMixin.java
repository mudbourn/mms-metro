package info.mudbourn.mmsmetro.mixin.client;

import info.mudbourn.mmsmetro.client.Speedometer;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Shows the train's speed in blocks per second as the experience level number while riding.
@Mixin(Hud.class)
public abstract class HudMixin {

    // Replaces the experience level read with the rounded speed.
    @Redirect(
        method = "extractHotbarAndDecorations",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/player/LocalPlayer;experienceLevel:I"))
    private int mmsMetro$level(LocalPlayer player) {
        return Speedometer.level(player.experienceLevel);
    }
}
