package info.mudbourn.mmsmetro.block.entity;

import info.mudbourn.mmsmetro.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// Holds a bump's station tether, the one stop it heralds.
public class SpeedBumpBlockEntity extends BlockEntity {

    // Exact tether key of the station this bump heralds (e.g. "FortKelvin_S"); a bump without one heralds nothing.
    private String stationKey = "";

    public SpeedBumpBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SPEED_BUMP, pos, state);
    }

    public String getStationKey() {
        return this.stationKey;
    }

    public void setStationKey(String value) {
        this.stationKey = value;
        this.setChanged();
    }

    @Override
    protected void loadAdditional(ValueInput view) {
        super.loadAdditional(view);
        this.stationKey = view.getStringOr("StationKey", "");
    }

    @Override
    protected void saveAdditional(ValueOutput view) {
        super.saveAdditional(view);
        view.putString("StationKey", this.stationKey);
    }
}
