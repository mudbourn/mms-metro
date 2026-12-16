package info.mudbourn.mmsmetro.train;

import info.mudbourn.mmsmetro.path.PathKey;
import net.minecraft.nbt.CompoundTag;

// The path a circulation block releases trains onto and the number of trains it is set to, known while the block is unloaded.
record HeldLine(PathKey path, int target) {

    CompoundTag toNbt() {
        CompoundTag nbt = new CompoundTag();
        nbt.put("Path", this.path.toNbt());
        nbt.putInt("Target", this.target);
        return nbt;
    }

    static HeldLine fromNbt(CompoundTag nbt) {
        return new HeldLine(
            PathKey.fromNbt(nbt.getCompoundOrEmpty("Path")),
            nbt.getIntOr("Target", 1)
        );
    }
}
