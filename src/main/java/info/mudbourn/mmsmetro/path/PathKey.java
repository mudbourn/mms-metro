package info.mudbourn.mmsmetro.path;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

// The rail and heading a path is walked from, which identifies one baked path.
public record PathKey(BlockPos origin, Direction dir) {

    public CompoundTag toNbt() {
        CompoundTag nbt = new CompoundTag();
        nbt.putLong("Origin", this.origin.asLong());
        nbt.putInt("Dir", this.dir.get3DDataValue());
        return nbt;
    }

    public static PathKey fromNbt(CompoundTag nbt) {
        return new PathKey(
            BlockPos.of(nbt.getLongOr("Origin", 0L)),
            Direction.from3DDataValue(nbt.getIntOr("Dir", Direction.NORTH.get3DDataValue()))
        );
    }
}
