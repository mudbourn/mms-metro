package info.mudbourn.mmsmetro.path;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

// A trackside announcement trigger resolved onto the path, carrying the upcoming station's details and its speaker position (null when none).
public record PathBump(
    double arc,
    BlockPos stationPos,
    String stationName,
    String exitDirection,
    boolean hub,
    String transferLine,
    boolean terminal,
    BlockPos speaker) {

    public CompoundTag toNbt() {
        CompoundTag nbt = new CompoundTag();
        nbt.putDouble("Arc", this.arc);
        nbt.putLong("Station", this.stationPos.asLong());
        nbt.putString("Name", this.stationName);
        nbt.putString("Exit", this.exitDirection);
        nbt.putBoolean("Hub", this.hub);
        nbt.putString("Transfer", this.transferLine);
        nbt.putBoolean("Terminal", this.terminal);
        if (this.speaker != null) {
            nbt.putLong("Speaker", this.speaker.asLong());
        }
        return nbt;
    }

    public static PathBump fromNbt(CompoundTag nbt) {
        return new PathBump(
            nbt.getDoubleOr("Arc", 0.0),
            BlockPos.of(nbt.getLongOr("Station", 0L)),
            nbt.getStringOr("Name", ""),
            nbt.getStringOr("Exit", ""),
            nbt.getBooleanOr("Hub", false),
            nbt.getStringOr("Transfer", ""),
            nbt.getBooleanOr("Terminal", false),
            nbt.getLong("Speaker").map(BlockPos::of).orElse(null)
        );
    }
}
