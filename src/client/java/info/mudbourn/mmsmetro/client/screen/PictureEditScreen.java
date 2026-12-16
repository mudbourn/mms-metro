package info.mudbourn.mmsmetro.client.screen;

import info.mudbourn.mmsmetro.network.PictureNetworking;
import info.mudbourn.mmsmetro.picture.PictureSize;
import info.mudbourn.mmsmetro.picture.Pictures;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class PictureEditScreen extends Screen {

    private static final int FIELD_WIDTH = 220;
    private static final int FIELD_HEIGHT = 20;
    private static final int HALF_WIDTH = FIELD_WIDTH / 2 - 2;
    private static final int ROW_HEIGHT = 14;
    private static final int LIST_TOP = 40;
    private static final int LIST_BOTTOM_GAP = 60;

    private static final int WHITE = 0xFFFFFFFF;

    private static final Component METRO_MAP = Component.literal("Metro map");
    private static final Component HINT = Component.literal("PNG or JPG files from the " + Pictures.FOLDER_NAME + " folder");

    private final PictureNetworking.OpenPictureScreen data;
    private String picture;
    private PictureSize size;
    private CycleButton<PictureSize> sizeButton;

    public PictureEditScreen(PictureNetworking.OpenPictureScreen data) {
        super(Component.literal("Choose Picture"));

        this.data = data;
        this.picture = data.picture();
        this.size = data.size();
    }

    @Override
    protected void init() {
        int left = (this.width - FIELD_WIDTH) / 2;
        int listBottom = this.height - LIST_BOTTOM_GAP;

        this.addCentered(this.title, 10);
        this.addCentered(HINT, 24);

        this.sizeButton = CycleButton.builder((PictureSize value) -> Component.literal(value.getSerializedName()), this.size)
            .withValues(PictureSize.values())
            .create(
                left,
                listBottom + 8,
                FIELD_WIDTH,
                FIELD_HEIGHT,
                Component.literal("Size"),
                (button, value) -> this.size = value
            );

        this.addRenderableWidget(new PictureList(listBottom - LIST_TOP));
        this.addRenderableWidget(this.sizeButton);
        this.addRenderableWidget(
            Button.builder(Component.literal("Done"), button -> this.save())
                .bounds(
                    left,
                    listBottom + 32,
                    HALF_WIDTH,
                    FIELD_HEIGHT
                )
                .build()
        );
        this.addRenderableWidget(
            Button.builder(Component.literal("Cancel"), button -> this.onClose())
                .bounds(
                    left + FIELD_WIDTH - HALF_WIDTH,
                    listBottom + 32,
                    HALF_WIDTH,
                    FIELD_HEIGHT
                )
                .build()
        );
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void addCentered(Component text, int y) {
        int textWidth = this.font.width(text);

        this.addRenderableWidget(
            new StringWidget(
                (this.width - textWidth) / 2,
                y,
                textWidth,
                9,
                text,
                this.font
            )
        );
    }

    private void choose(String name) {
        this.picture = name;
        this.sizeButton.active = !name.isEmpty();

        if (name.isEmpty()) {
            this.size = PictureSize.SQUARE;
            this.sizeButton.setValue(this.size);
        }
    }

    private void save() {
        ClientPlayNetworking.send(
            new PictureNetworking.PictureEdit(
                this.data.pos(),
                this.picture,
                this.size
            )
        );
        this.onClose();
    }

    private final class PictureList extends ObjectSelectionList<PictureEntry> {

        private PictureList(int height) {
            super(
                Minecraft.getInstance(),
                PictureEditScreen.this.width,
                height,
                LIST_TOP,
                ROW_HEIGHT
            );

            List<String> names = new ArrayList<>(PictureEditScreen.this.data.pictures());
            if (!names.contains(PictureEditScreen.this.picture)) {
                names.addFirst(PictureEditScreen.this.picture);
            }

            names.remove("");
            names.addFirst("");

            for (String name : names) {
                PictureEntry entry = new PictureEntry(name);
                this.addEntry(entry);

                if (name.equals(PictureEditScreen.this.picture)) {
                    this.setSelected(entry);
                    this.centerScrollOn(entry);
                }
            }
        }

        @Override
        public void setSelected(PictureEntry entry) {
            super.setSelected(entry);

            if (entry != null) {
                PictureEditScreen.this.choose(entry.name);
            }
        }

        @Override
        public int getRowWidth() {
            return FIELD_WIDTH;
        }
    }

    private static final class PictureEntry extends ObjectSelectionList.Entry<PictureEntry> {

        private final String name;
        private final Component label;

        private PictureEntry(String name) {
            this.name = name;
            this.label = name.isEmpty() ? METRO_MAP : Component.literal(name);
        }

        @Override
        public Component getNarration() {
            return this.label;
        }

        @Override
        public void extractContent(
            GuiGraphicsExtractor graphics,
            int mouseX,
            int mouseY,
            boolean hovered,
            float partialTick
        ) {
            Font font = Minecraft.getInstance().font;

            graphics.text(
                font,
                font.plainSubstrByWidth(this.label.getString(), FIELD_WIDTH - 8),
                this.getContentX() + 2,
                this.getContentYMiddle() - 4,
                WHITE
            );
        }
    }
}
