package info.mudbourn.mmsmetro.mixin;

import info.mudbourn.mmsmetro.world.SpawnGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Rejects natural spawn spots the metro spawn guard covers.
@Mixin(NaturalSpawner.class)
public abstract class NaturalSpawnerMixin {

    // Fails the spawn spot check near a metro marker above the Nether roof.
    @Inject(method = "isValidSpawnPostitionForType", at = @At("HEAD"), cancellable = true)
    private static void mmsMetro$guardRoof(ServerLevel world, MobCategory category, StructureManager structures, ChunkGenerator generator,
                                           MobSpawnSettings.SpawnerData data, BlockPos.MutableBlockPos pos, double distance,
                                           CallbackInfoReturnable<Boolean> cir) {
        if (SpawnGuard.blocks(world, pos)) {
            cir.setReturnValue(false);
        }
    }
}
