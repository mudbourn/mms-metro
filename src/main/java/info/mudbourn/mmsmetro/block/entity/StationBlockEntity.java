package info.mudbourn.mmsmetro.block.entity;

import info.mudbourn.mmsmetro.block.FacingMarkerBlock;
import info.mudbourn.mmsmetro.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// Holds a station's editable identity: name, line, and dwell time.
public class StationBlockEntity extends BlockEntity {

    public static final int DEFAULT_DECOMMISSION = 3;

    public static final int MAX_DECOMMISSION = 10;

    private String stationName = "";

    private String lineName = "";

    // The line's colour, stored as a DyeColor name (e.g. "red"); tints the line on the onboard HUD.
    private String lineColor = "white";

    // Direction label for this stop (e.g. "Northbound"), shown verbatim on the HUD leaving here; otherwise the train shows its compass heading of travel.
    private String lineDirection = "";

    // Name of the next station down the line, for the HUD "Next stop" readout.
    private String nextStation = "";

    // Which way riders leave the train at this stop, e.g. "left" or "right".
    private String exitDirection = "";

    // A transfer hub: the announcement adds a "Transfer for <line>" footnote.
    private boolean hub = false;

    private String transferLine = "";

    private int dwellTicks = 100;

    private int decommissionEvery = DEFAULT_DECOMMISSION;

    private TerminusMode terminusMode = TerminusMode.NONE;

    public StationBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.STATION, pos, state);
    }

    public String getLineDirection() {
        return this.lineDirection;
    }

    // Stored upper-case so a direction label is always all-caps (e.g. "NORTHBOUND") whatever the source.
    public void setLineDirection(String value) {
        this.lineDirection = value.toUpperCase(java.util.Locale.ROOT);
        this.setChanged();
    }

    public String getNextStation() {
        return this.nextStation;
    }

    public void setNextStation(String value) {
        this.nextStation = value;
        this.setChanged();
    }

    public String getExitDirection() {
        return this.exitDirection;
    }

    public void setExitDirection(String value) {
        this.exitDirection = value;
        this.setChanged();
    }

    public boolean isHub() {
        return this.hub;
    }

    public void setHub(boolean value) {
        this.hub = value;
        this.setChanged();
    }

    public String getTransferLine() {
        return this.transferLine;
    }

    public void setTransferLine(String value) {
        this.transferLine = value;
        this.setChanged();
    }

    public boolean isTerminus() {
        return this.terminusMode != TerminusMode.NONE;
    }

    public TerminusMode getTerminusMode() {
        return this.terminusMode;
    }

    public Direction getTurnedHeading() {
        return this.getBlockState().getValue(FacingMarkerBlock.FACING);
    }

    public void setTerminus(TerminusMode mode, Direction turnedHeading) {
        this.terminusMode = mode;
        if (mode == TerminusMode.ONE_WAY && turnedHeading != getTurnedHeading()) {
            BlockState state = this.getBlockState().setValue(FacingMarkerBlock.FACING, turnedHeading);
            this.level.setBlock(this.worldPosition, state, Block.UPDATE_CLIENTS);
        }
        this.setChanged();
    }

    public String getStationName() {
        return this.stationName;
    }

    public void setStationName(String value) {
        this.stationName = value;
        this.setChanged();
    }

    public String getLineName() {
        return this.lineName;
    }

    public void setLineName(String value) {
        this.lineName = value;
        this.setChanged();
    }

    public String getLineColor() {
        return this.lineColor;
    }

    public void setLineColor(String value) {
        this.lineColor = value;
        this.setChanged();
    }

    public int getDwellTicks() {
        return this.dwellTicks;
    }

    public void setDwellTicks(int value) {
        this.dwellTicks = value;
        this.setChanged();
    }

    public int getDecommissionEvery() {
        return this.decommissionEvery;
    }

    public void setDecommissionEvery(int value) {
        this.decommissionEvery = Math.clamp(
            value,
            0,
            MAX_DECOMMISSION
        );
        this.setChanged();
    }

    @Override
    protected void loadAdditional(ValueInput view) {
        super.loadAdditional(view);
        this.stationName = view.getStringOr("StationName", "");
        this.lineName = view.getStringOr("LineName", "");
        this.lineColor = view.getStringOr("LineColor", "white");
        this.lineDirection = view.getStringOr("LineDirection", "");
        this.nextStation = view.getStringOr("NextStation", "");
        this.exitDirection = view.getStringOr("ExitDirection", "");
        this.hub = view.getBooleanOr("Hub", false);
        this.transferLine = view.getStringOr("TransferLine", "");
        this.dwellTicks = view.getIntOr("DwellTicks", 100);
        this.decommissionEvery = view.getIntOr("DecommissionEvery", DEFAULT_DECOMMISSION);
        this.terminusMode = view.getString("TerminusMode")
            .map(TerminusMode::byName)
            .orElse(view.getBooleanOr("Terminus", false) ? TerminusMode.TURNBACK : TerminusMode.NONE);
    }

    @Override
    protected void saveAdditional(ValueOutput view) {
        super.saveAdditional(view);
        view.putString("StationName", this.stationName);
        view.putString("LineName", this.lineName);
        view.putString("LineColor", this.lineColor);
        view.putString("LineDirection", this.lineDirection);
        view.putString("NextStation", this.nextStation);
        view.putString("ExitDirection", this.exitDirection);
        view.putBoolean("Hub", this.hub);
        view.putString("TransferLine", this.transferLine);
        view.putInt("DwellTicks", this.dwellTicks);
        view.putInt("DecommissionEvery", this.decommissionEvery);
        view.putString("TerminusMode", this.terminusMode.name());
    }
}
