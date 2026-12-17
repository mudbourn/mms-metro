package info.mudbourn.mmsmetro.mixin.client;

import info.mudbourn.mmsmetro.client.NetherAmbience;
import info.mudbourn.mmsmetro.client.render.VeilScan;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {

    @Redirect(
        method = "doAnimateTick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/attribute/EnvironmentAttributeSystem;getValue(Lnet/minecraft/world/attribute/EnvironmentAttribute;Lnet/minecraft/core/BlockPos;)Ljava/lang/Object;"
        )
    )
    private Object mmsMetro$muteParticles(EnvironmentAttributeSystem system, EnvironmentAttribute<?> attribute, BlockPos pos) {
        if (attribute == EnvironmentAttributes.AMBIENT_PARTICLES && NetherAmbience.muted(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)) {
            return List.of();
        }

        return system.getValue(
            attribute,
            pos
        );
    }

    @Inject(
        method = "setBlocksDirty",
        at = @At("HEAD")
    )
    private void mmsMetro$trackVeils(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo info) {
        VeilScan.blockChanged(
            (ClientLevel) (Object) this,
            pos,
            oldState,
            newState
        );
    }
}
