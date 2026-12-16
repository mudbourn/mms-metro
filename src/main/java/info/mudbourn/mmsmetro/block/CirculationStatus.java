package info.mudbourn.mmsmetro.block;

import net.minecraft.util.StringRepresentable;

// What the front of a circulation block shows: idle, waiting to release a train, or releasing one.
public enum CirculationStatus implements StringRepresentable {
    IDLE("idle"),
    WAITING("waiting"),
    RELEASING("releasing");

    private final String name;

    CirculationStatus(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return this.name;
    }
}
