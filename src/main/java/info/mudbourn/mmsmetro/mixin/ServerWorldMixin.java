package info.mudbourn.mmsmetro.mixin;

import info.mudbourn.mmsmetro.train.ConsistManager;
import info.mudbourn.mmsmetro.train.MetroState;
import info.mudbourn.mmsmetro.world.SpawnGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProgressListener;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Tells the saved train state when a block that shapes a baked path changes.
@Mixin(ServerLevel.class)
public abstract class ServerWorldMixin {

    // Dismounts non-player riders from the views before the world saves, since views are never written.
    @Inject(method = "save", at = @At("HEAD"))
    private void mmsMetro$dismountMobs(ProgressListener progress, boolean flush, boolean savingDisabled, CallbackInfo ci) {
        ConsistManager.dismountMobs((ServerLevel) (Object) this);
    }

    // Marks the paths through the changed block for rebake and drops a removed marker from the spawn guard.
    @Inject(method = "updatePOIOnBlockStateChange", at = @At("HEAD"))
    private void mmsMetro$markPathsDirty(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
        MetroState.onBlockChanged((ServerLevel) (Object) this, pos, oldState, newState);
        SpawnGuard.onBlockChanged((ServerLevel) (Object) this, pos, oldState, newState);
    }
}
