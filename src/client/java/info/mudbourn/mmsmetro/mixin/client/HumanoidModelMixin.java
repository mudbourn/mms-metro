package info.mudbourn.mmsmetro.mixin.client;

import info.mudbourn.mmsmetro.client.MetroSeated;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Poses a metro rider sitting upright with legs straight out and arms resting on the car's sides.
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {

    // Leg pitch straight forward and the small outward splay of each leg, in radians.
    @Unique
    private static final float LEG_PITCH = (float) (-Math.PI / 2.0);
    @Unique
    private static final float LEG_SPLAY = (float) Math.toRadians(5.0);

    // Forward reach and slight outward lift of each resting arm, in radians.
    @Unique
    private static final float ARM_REACH = (float) Math.toRadians(-70.0);
    @Unique
    private static final float ARM_REST = (float) Math.toRadians(15.0);

    @Shadow
    @Final
    public ModelPart rightArm;

    @Shadow
    @Final
    public ModelPart leftArm;

    @Shadow
    @Final
    public ModelPart rightLeg;

    @Shadow
    @Final
    public ModelPart leftLeg;

    // Replaces the vanilla riding legs with the metro seated legs.
    @Inject(
        method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V",
        at = @At("TAIL"))
    private void mmsMetro$seatedPose(HumanoidRenderState state, CallbackInfo ci) {
        if (!(state instanceof MetroSeated seated) || !seated.mmsMetro$isSeated()) {
            return;
        }
        this.rightLeg.xRot = LEG_PITCH;
        this.rightLeg.yRot = LEG_SPLAY;
        this.rightLeg.zRot = 0.0f;
        this.leftLeg.xRot = LEG_PITCH;
        this.leftLeg.yRot = -LEG_SPLAY;
        this.leftLeg.zRot = 0.0f;
        if (state.isUsingItem || state.swingAnimation > 0.0f) {
            return;
        }
        this.rightArm.xRot = ARM_REACH;
        this.rightArm.yRot = 0.0f;
        this.rightArm.zRot = ARM_REST;
        this.leftArm.xRot = ARM_REACH;
        this.leftArm.yRot = 0.0f;
        this.leftArm.zRot = -ARM_REST;
    }
}
