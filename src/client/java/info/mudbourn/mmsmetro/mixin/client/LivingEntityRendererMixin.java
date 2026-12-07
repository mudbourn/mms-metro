package info.mudbourn.mmsmetro.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import info.mudbourn.mmsmetro.client.MetroSeated;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Flags humanoids riding a metro car for the seated pose and tilts them with the car's slope.
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    // Furthest the drawn head turns from the seat heading, in degrees.
    @Unique
    private static final float HEAD_TURN = 60.0f;

    // How quickly the drawn head eases toward its capped turn, per second.
    @Unique
    private static final float HEAD_EASE_RATE = 10.0f;

    // Each seated entity's drawn head turn and the time it was last eased.
    @Unique
    private static final Map<LivingEntity, double[]> HEAD_EASE = new WeakHashMap<>();

    // Height of the hip joint above the feet, the point a seated rider pivots on, in blocks.
    @Unique
    private static final float HIP_HEIGHT = 0.75f;

    // Records whether the entity's vehicle is a metro car, that car's pitch and heading, and caps the drawn head turn.
    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
        at = @At("TAIL"))
    private void mmsMetro$seated(LivingEntity entity, LivingEntityRenderState state, float partialTick, CallbackInfo ci) {
        if (!(state instanceof MetroSeated seated)) {
            return;
        }
        if (entity.getVehicle() instanceof MetroCarEntity car) {
            float pitch = car.getLerpedPathPitch(partialTick);
            float seatYaw = car.getLerpedPathYaw(partialTick) + (car.isFlipped() ? 180.0f : 0.0f);
            seated.mmsMetro$setSeated(true);
            seated.mmsMetro$setPitch(car.isFlipped() ? -pitch : pitch);
            float yawOffset = Mth.wrapDegrees(seatYaw - state.bodyRot);
            seated.mmsMetro$setYawOffset(yawOffset);
            float target = Mth.clamp(Mth.wrapDegrees(state.yRot - yawOffset), -HEAD_TURN, HEAD_TURN);
            state.yRot = yawOffset + mmsMetro$easeHead(entity, target);
        } else {
            seated.mmsMetro$setSeated(false);
            HEAD_EASE.remove(entity);
        }
    }

    // Moves the drawn head toward its capped turn at a steady rate so it swings across instead of snapping.
    @Unique
    private static float mmsMetro$easeHead(LivingEntity entity, float target) {
        long now = Util.getMillis();
        double[] ease = HEAD_EASE.computeIfAbsent(entity, key -> new double[] {target, now});
        double seconds = Math.min((now - ease[1]) / 1000.0, 0.25);
        ease[0] += (target - ease[0]) * (1.0 - Math.exp(-HEAD_EASE_RATE * seconds));
        ease[1] = now;
        return (float) ease[0];
    }

    // Pitches a seated rider about their hips on the car's side axis to match the car on a slope.
    @Inject(
        method = "setupRotations",
        at = @At("TAIL"))
    private void mmsMetro$slope(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float scale, CallbackInfo ci) {
        if (state instanceof MetroSeated seated && seated.mmsMetro$isSeated()) {
            float yawOffset = seated.mmsMetro$getYawOffset();
            float hip = HIP_HEIGHT * state.scale;
            poseStack.translate(0.0f, hip, 0.0f);
            poseStack.rotateDegrees(Axis.YP, -yawOffset);
            poseStack.rotateDegrees(Axis.XP, -seated.mmsMetro$getPitch());
            poseStack.rotateDegrees(Axis.YP, yawOffset);
            poseStack.translate(0.0f, -hip, 0.0f);
        }
    }
}
