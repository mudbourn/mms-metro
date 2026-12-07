package info.mudbourn.mmsmetro.mixin.client;

import info.mudbourn.mmsmetro.client.MetroSeated;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

// Carries whether a humanoid sits in a metro car from render state extraction to the model.
@Mixin(HumanoidRenderState.class)
public abstract class HumanoidRenderStateMixin implements MetroSeated {

    @Unique
    private boolean mmsMetro$seated;

    @Override
    public boolean mmsMetro$isSeated() {
        return this.mmsMetro$seated;
    }

    @Override
    public void mmsMetro$setSeated(boolean seated) {
        this.mmsMetro$seated = seated;
    }
}
