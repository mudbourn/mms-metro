package info.mudbourn.mmsmetro.block.entity;

import info.mudbourn.mmsmetro.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// Holds a bump's editable direction, matched against the track's heading of travel so a bump only heralds stops on its own side of the track.
public class SpeedBumpBlockEntity extends BlockEntity {

    private String direction = "";

    // Exact tether key of the station this bump heralds (e.g. "FortKelvin_S"); when set it overrides direction matching and binds the bump to that one station.
    private String stationKey = "";

    public SpeedBumpBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SPEED_BUMP, pos, state);
    }

    public String getDirection() {
        return this.direction;
    }

    public void setDirection(String value) {
        this.direction = value;
        this.setChanged();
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
        this.direction = view.getStringOr("Direction", "");
        this.stationKey = view.getStringOr("StationKey", "");
    }

    @Override
    protected void saveAdditional(ValueOutput view) {
        super.saveAdditional(view);
        view.putString("Direction", this.direction);
        view.putString("StationKey", this.stationKey);
    }
}
