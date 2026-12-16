package info.mudbourn.mmsmetro.client.screen;

import info.mudbourn.mmsmetro.network.MetroNetworking;
import info.mudbourn.mmsmetro.station.CirculationIndex;
import info.mudbourn.mmsmetro.train.Dispatcher;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

// The circulation block settings: its name, how many trains it keeps running and, for operators, free supply.
public class CirculationEditScreen extends Screen {

    private static final int FIELD_WIDTH = 220;
    private static final int FIELD_HEIGHT = 20;

    private final MetroNetworking.OpenCirculationScreen data;
    private String name;
    private int target;
    private boolean free;
    private StringWidget count;

    public CirculationEditScreen(MetroNetworking.OpenCirculationScreen data) {
        super(Component.literal("Edit Circulation Block"));
        this.data = data;
        this.name = data.name();
        this.target = data.target();
        this.free = data.free();
    }

    @Override
    protected void init() {
        int left = this.width / 2 - FIELD_WIDTH / 2;
        int y = this.height / 2 - 70;

        addCentered(y - 24, this.title);
        addCentered(y - 8, Component.literal("Trains running: " + this.data.running()));
        addCentered(y + 4, this.data.report());

        this.addRenderableWidget(new StringWidget(left, y + 18, FIELD_WIDTH, 9, Component.literal("Name"), this.font));
        EditBox box = new EditBox(this.font, left, y + 28, FIELD_WIDTH, FIELD_HEIGHT, Component.literal("Name"));
        box.setMaxLength(CirculationIndex.MAX_NAME);
        box.setValue(this.name);
        box.setResponder(value -> this.name = value);
        this.addRenderableWidget(box);

        this.addRenderableWidget(Button.builder(Component.literal("-"), b -> step(-1))
            .bounds(left, y + 56, 20, FIELD_HEIGHT).build());
        this.addRenderableWidget(Button.builder(Component.literal("+"), b -> step(1))
            .bounds(left + FIELD_WIDTH - 20, y + 56, 20, FIELD_HEIGHT).build());
        this.count = new StringWidget(left + 30, y + 62, FIELD_WIDTH - 60, 9, Component.empty(), this.font);
        this.addRenderableWidget(this.count);
        step(0);

        if (this.data.operator()) {
            this.addRenderableWidget(CycleButton.onOffBuilder(this.free)
                .create(left, y + 84, FIELD_WIDTH, FIELD_HEIGHT, Component.literal("Free supply"),
                    (button, value) -> this.free = value));
        }

        this.addRenderableWidget(Button.builder(Component.literal("Done"), b -> save())
            .bounds(left, y + 114, FIELD_WIDTH / 2 - 2, FIELD_HEIGHT).build());
        this.addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> this.onClose())
            .bounds(left + FIELD_WIDTH / 2 + 2, y + 114, FIELD_WIDTH / 2 - 2, FIELD_HEIGHT).build());
    }

    private void addCentered(int y, Component text) {
        int textWidth = this.font.width(text);
        this.addRenderableWidget(new StringWidget((this.width - textWidth) / 2, y, textWidth, 9, text, this.font));
    }

    // Changes how many trains to keep running and shows the new number.
    private void step(int by) {
        this.target = Math.clamp(this.target + by, Dispatcher.AUTOMATIC, Dispatcher.MAX_TRAINS);
        this.count.setMessage(Component.literal(switch (this.target) {
            case 0 -> "Release no trains";
            case Dispatcher.AUTOMATIC -> "Trains to keep running: auto" + (this.data.automatic() > 0 ? " (" + this.data.automatic() + ")" : "");
            default -> "Trains to keep running: " + this.target;
        }));
    }

    private void save() {
        ClientPlayNetworking.send(new MetroNetworking.CirculationEdit(
            this.data.pos(),
            this.name,
            this.target,
            this.free
        ));
        this.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
