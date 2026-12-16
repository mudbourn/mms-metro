package info.mudbourn.mmsmetro.mixin.client;

import info.mudbourn.mmsmetro.client.NetherAmbience;
import net.minecraft.client.resources.sounds.BiomeAmbientSoundsHandler;
import net.minecraft.world.attribute.AmbientSounds;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Silences the biome loop, mood and additions while the player is inside the metro spawn guard; the loop fades out as usual.
@Mixin(BiomeAmbientSoundsHandler.class)
public abstract class BiomeAmbientSoundsHandlerMixin {

    @Redirect(method = "tick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/attribute/EnvironmentAttributeSystem;getValue(Lnet/minecraft/world/attribute/EnvironmentAttribute;Lnet/minecraft/world/phys/Vec3;)Ljava/lang/Object;"))
    private Object mmsMetro$muteSounds(EnvironmentAttributeSystem system, EnvironmentAttribute<?> attribute, Vec3 pos) {
        if (attribute == EnvironmentAttributes.AMBIENT_SOUNDS && NetherAmbience.muted(pos.x, pos.y, pos.z)) {
            return AmbientSounds.EMPTY;
        }
        return system.getValue(attribute, pos);
    }
}
