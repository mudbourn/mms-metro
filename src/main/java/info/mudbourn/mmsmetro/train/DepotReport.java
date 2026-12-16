package info.mudbourn.mmsmetro.train;

import info.mudbourn.mmsmetro.block.CirculationStatus;
import net.minecraft.network.chat.Component;

// Why a circulation block is doing what it does, with the front that goes with it.
public enum DepotReport {
    OFF("off", CirculationStatus.IDLE),
    FULL("full", CirculationStatus.IDLE),
    LINE_FULL("line_full", CirculationStatus.IDLE),
    NO_RAIL("no_rail", CirculationStatus.IDLE),
    NO_ITEMS("no_items", CirculationStatus.IDLE),
    GATHERING("gathering", CirculationStatus.WAITING),
    PREPARING("preparing", CirculationStatus.WAITING),
    SINGLE_TRACK("single_track", CirculationStatus.IDLE),
    SPACING("spacing", CirculationStatus.WAITING),
    NO_ROOM("no_room", CirculationStatus.WAITING),
    RELEASING("releasing", CirculationStatus.RELEASING);

    private final String key;

    private final CirculationStatus status;

    DepotReport(String key, CirculationStatus status) {
        this.key = key;
        this.status = status;
    }

    public CirculationStatus status() {
        return this.status;
    }

    public Component text() {
        return Component.translatable("message.mms_metro.depot_" + this.key);
    }
}
