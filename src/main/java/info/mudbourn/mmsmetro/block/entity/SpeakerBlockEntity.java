package info.mudbourn.mmsmetro.block.entity;

import info.mudbourn.mmsmetro.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// A station speaker's stored identity. For now it just remembers an
// announcement label; the authoring/playback system is not built yet.
public class SpeakerBlockEntity extends BlockEntity {

    private String announcement = "";

    public SpeakerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SPEAKER, pos, state);
    }

    public String getAnnouncement() {
        return this.announcement;
    }

    public void setAnnouncement(String value) {
        this.announcement = value;
        this.setChanged();
    }

    @Override
    protected void loadAdditional(ValueInput view) {
        super.loadAdditional(view);
        this.announcement = view.getStringOr("Announcement", "");
    }

    @Override
    protected void saveAdditional(ValueOutput view) {
        super.saveAdditional(view);
        view.putString("Announcement", this.announcement);
    }
}
