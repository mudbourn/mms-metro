package info.mudbourn.mmsmetro.mixin.client;

import info.mudbourn.mmsmetro.client.MetroSeated;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Flags humanoids riding a metro car so their model takes the metro seated pose.
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    // Records whether the entity's vehicle is a metro car.
    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
        at = @At("TAIL"))
    private void mmsMetro$seated(LivingEntity entity, LivingEntityRenderState state, float partialTick, CallbackInfo ci) {
        if (state instanceof MetroSeated seated) {
            seated.mmsMetro$setSeated(entity.getVehicle() instanceof MetroCarEntity);
        }
    }
}
