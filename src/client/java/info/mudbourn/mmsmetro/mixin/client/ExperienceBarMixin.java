package info.mudbourn.mmsmetro.mixin.client;

import info.mudbourn.mmsmetro.client.Speedometer;
import net.minecraft.client.gui.contextualbar.ExperienceBar;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Fills the experience bar with the train's speed while riding.
@Mixin(ExperienceBar.class)
public abstract class ExperienceBarMixin {

    // Replaces the experience progress read with speed over top speed.
    @Redirect(
        method = "extractBackground",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/player/LocalPlayer;experienceProgress:F"))
    private float mmsMetro$progress(LocalPlayer player) {
        return Speedometer.progress(player.experienceProgress);
    }

    // Keeps the bar drawn while riding even at experience level zero.
    @Redirect(
        method = "extractBackground",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getXpNeededForNextLevel()I"))
    private int mmsMetro$needed(LocalPlayer player) {
        return Math.max(1, player.getXpNeededForNextLevel());
    }
}
