package info.mudbourn.mmsmetro.path;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

// A junction rail node resolved onto the path, with the nearest station block that decides priority there (null when none).
public record PathJunction(
    double arc,
    BlockPos rail,
    BlockPos station) {

    public CompoundTag toNbt() {
        CompoundTag nbt = new CompoundTag();
        nbt.putDouble("Arc", this.arc);
        nbt.putLong("Rail", this.rail.asLong());
        if (this.station != null) {
            nbt.putLong("Station", this.station.asLong());
        }
        return nbt;
    }

    public static PathJunction fromNbt(CompoundTag nbt) {
        return new PathJunction(
            nbt.getDoubleOr("Arc", 0.0),
            BlockPos.of(nbt.getLongOr("Rail", 0L)),
            nbt.getLong("Station").map(BlockPos::of).orElse(null)
        );
    }
}
