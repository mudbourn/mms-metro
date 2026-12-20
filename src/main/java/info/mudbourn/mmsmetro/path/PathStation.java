package info.mudbourn.mmsmetro.path;

import info.mudbourn.mmsmetro.block.entity.StationBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public record PathStation(
    double arc,
    int dwellTicks,
    int decommissionEvery,
    BlockPos pos,
    boolean terminus,
    boolean through,
    String name,
    String line,
    String direction,
    String nextStation,
    String exitDirection,
    boolean hub,
    String transferLine,
    String lineColor,
    BlockPos speaker) {

    public CompoundTag toNbt() {
        CompoundTag nbt = new CompoundTag();
        nbt.putDouble("Arc", this.arc);
        nbt.putInt("Dwell", this.dwellTicks);
        nbt.putInt("Decommission", this.decommissionEvery);
        nbt.putLong("Pos", this.pos.asLong());
        nbt.putBoolean("Terminus", this.terminus);
        nbt.putBoolean("Through", this.through);
        nbt.putString("Name", this.name);
        nbt.putString("Line", this.line);
        nbt.putString("Direction", this.direction);
        nbt.putString("Next", this.nextStation);
        nbt.putString("Exit", this.exitDirection);
        nbt.putBoolean("Hub", this.hub);
        nbt.putString("Transfer", this.transferLine);
        nbt.putString("Color", this.lineColor);
        if (this.speaker != null) {
            nbt.putLong("Speaker", this.speaker.asLong());
        }
        return nbt;
    }

    public static PathStation fromNbt(CompoundTag nbt) {
        return new PathStation(
            nbt.getDoubleOr("Arc", 0.0),
            nbt.getIntOr("Dwell", 0),
            nbt.getIntOr("Decommission", StationBlockEntity.DEFAULT_DECOMMISSION),
            BlockPos.of(nbt.getLongOr("Pos", 0L)),
            nbt.getBooleanOr("Terminus", false),
            nbt.getBooleanOr("Through", false),
            nbt.getStringOr("Name", ""),
            nbt.getStringOr("Line", ""),
            nbt.getStringOr("Direction", ""),
            nbt.getStringOr("Next", ""),
            nbt.getStringOr("Exit", ""),
            nbt.getBooleanOr("Hub", false),
            nbt.getStringOr("Transfer", ""),
            nbt.getStringOr("Color", "white"),
            nbt.getLong("Speaker").map(BlockPos::of).orElse(null)
        );
    }
}
