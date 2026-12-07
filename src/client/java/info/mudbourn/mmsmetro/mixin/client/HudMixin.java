package info.mudbourn.mmsmetro.mixin.client;

import info.mudbourn.mmsmetro.client.Speedometer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.contextualbar.ContextualBar;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Shows the train's speed in blocks per second as the experience level number while riding.
@Mixin(Hud.class)
public abstract class HudMixin {

    // Keeps the level number drawn while riding, even at zero speed.
    @Redirect(
        method = "extractHotbarAndDecorations",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/player/LocalPlayer;experienceLevel:I"))
    private int mmsMetro$level(LocalPlayer player) {
        return Speedometer.riding() ? 1 : player.experienceLevel;
    }

    // Draws the speed in blocks per second in orange while riding, else the vanilla level.
    @Redirect(
        method = "extractHotbarAndDecorations",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractExperienceLevel(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;I)V"))
    private void mmsMetro$drawLevel(GuiGraphicsExtractor graphics, Font font, int level) {
        if (!Speedometer.riding()) {
            ContextualBar.extractExperienceLevel(graphics, font, level);
            return;
        }
        Speedometer.drawSpeed(graphics, font);
    }
}
