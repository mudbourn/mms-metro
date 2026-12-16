package info.mudbourn.mmsmetro.picture;

import net.minecraft.util.StringRepresentable;

public enum PictureSize implements StringRepresentable {
    SQUARE("3x3", 3, 3),
    WIDE("3x2", 3, 2),
    TALL("1x3", 1, 3);

    private final String label;
    private final int width;
    private final int height;

    PictureSize(
        String label,
        int width,
        int height
    ) {
        this.label = label;
        this.width = width;
        this.height = height;
    }

    public int width() {
        return this.width;
    }

    public int height() {
        return this.height;
    }

    @Override
    public String getSerializedName() {
        return this.label;
    }
}
