package info.mudbourn.mmsmetro.path;

import net.minecraft.nbt.CompoundTag;

// A point where a train turns around and the baked path it continues on.
public record PathReverse(double arc, PathKey key) {

    public CompoundTag toNbt() {
        CompoundTag nbt = new CompoundTag();
        nbt.putDouble("Arc", this.arc);
        nbt.put("Key", this.key.toNbt());
        return nbt;
    }

    public static PathReverse fromNbt(CompoundTag nbt) {
        return new PathReverse(
            nbt.getDoubleOr("Arc", 0.0),
            PathKey.fromNbt(nbt.getCompoundOrEmpty("Key"))
        );
    }
}
