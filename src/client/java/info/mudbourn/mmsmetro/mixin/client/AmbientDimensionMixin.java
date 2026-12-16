package info.mudbourn.mmsmetro.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import info.mudbourn.mmsmetro.client.NetherAmbience;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

// Mutes the optional AmbientSounds mod, which plays its own Nether loop, while the player is inside the metro spawn guard.
@Pseudo
@Mixin(targets = "team.creative.ambientsounds.dimension.AmbientDimension", remap = false)
public abstract class AmbientDimensionMixin {

    @ModifyExpressionValue(method = "manipulateEnviroment", require = 0, at = @At(value = "FIELD",
        target = "Lteam/creative/ambientsounds/dimension/AmbientDimension;mute:Z"))
    private boolean mmsMetro$muteRoof(boolean mute) {
        return mute || NetherAmbience.mutedAtPlayer();
    }
}
