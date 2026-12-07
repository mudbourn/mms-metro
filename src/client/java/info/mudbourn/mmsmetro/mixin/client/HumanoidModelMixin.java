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

// Poses a metro rider sitting upright with legs straight out along the car floor.
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {

    // Leg pitch straight forward and the small outward splay of each leg, in radians.
    @Unique
    private static final float LEG_PITCH = (float) (-Math.PI / 2.0);
    @Unique
    private static final float LEG_SPLAY = (float) Math.toRadians(5.0);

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
    }
}
