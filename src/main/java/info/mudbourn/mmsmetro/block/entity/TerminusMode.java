package info.mudbourn.mmsmetro.block.entity;

public enum TerminusMode {

    NONE("no"),
    ONE_WAY("one way"),
    TURNBACK("turnback");

    private final String label;

    TerminusMode(String label) {
        this.label = label;
    }

    public String label() {
        return this.label;
    }

    static TerminusMode byName(String name) {
        for (TerminusMode mode : values()) {
            if (mode.name().equals(name)) {
                return mode;
            }
        }
        return NONE;
    }
}
