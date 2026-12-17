package info.mudbourn.mmsmetro.mixin.client;

import com.mojang.renderpearl.api.commands.RenderPass;
import info.mudbourn.mmsmetro.client.render.VeilRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {

    @Inject(
        method = "executeSolid",
        at = @At("TAIL")
    )
    private void mmsMetro$drawVeils(
        ChunkSectionsToRender sections,
        FeatureRenderDispatcher.PreparedFrame frame,
        RenderPass pass,
        CallbackInfo info
    ) {
        VeilRenderer.draw(pass);
    }
}
