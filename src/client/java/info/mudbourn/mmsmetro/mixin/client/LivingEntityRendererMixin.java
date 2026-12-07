package info.mudbourn.mmsmetro.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import info.mudbourn.mmsmetro.client.MetroSeated;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Flags humanoids riding a metro car for the seated pose and tilts them with the car's slope.
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    // Records whether the entity's vehicle is a metro car and that car's body pitch.
    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
        at = @At("TAIL"))
    private void mmsMetro$seated(LivingEntity entity, LivingEntityRenderState state, float partialTick, CallbackInfo ci) {
        if (!(state instanceof MetroSeated seated)) {
            return;
        }
        if (entity.getVehicle() instanceof MetroCarEntity car) {
            float pitch = car.getLerpedPathPitch(partialTick);
            seated.mmsMetro$setSeated(true);
            seated.mmsMetro$setPitch(car.isFlipped() ? -pitch : pitch);
        } else {
            seated.mmsMetro$setSeated(false);
        }
    }

    // Pitches a seated rider about their body's side axis to match the car on a slope.
    @Inject(
        method = "setupRotations",
        at = @At("TAIL"))
    private void mmsMetro$slope(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float scale, CallbackInfo ci) {
        if (state instanceof MetroSeated seated && seated.mmsMetro$isSeated()) {
            poseStack.rotateDegrees(Axis.XP, -seated.mmsMetro$getPitch());
        }
    }
}
