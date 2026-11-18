package info.mudbourn.mmsmetro.client.screen;

import info.mudbourn.mmsmetro.network.MetroNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;

// The speed-bump editor: a direction that must match the stop it heralds, plus an exact station tether picked from the stops reachable down the line.
public class BumpEditScreen extends Screen {

    private static final int FIELD_WIDTH = 220;
    private static final int FIELD_HEIGHT = 20;

    // Dropdown entry that clears the tether and falls back to direction matching.
    private static final String NONE = "(none)";

    private final MetroNetworking.OpenBumpScreen data;
    private String direction;
    private String stationKey;

    public BumpEditScreen(MetroNetworking.OpenBumpScreen data) {
        super(Component.literal("Edit Speed Bump"));
        this.data = data;
        this.stationKey = data.stationKey();
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int top = this.height / 2 - 20;

        int titleWidth = this.font.width(this.title);
        this.addRenderableWidget(new StringWidget((this.width - titleWidth) / 2, top - 34, titleWidth, 9,
            this.title, this.font));
        this.addRenderableWidget(new StringWidget(cx - FIELD_WIDTH / 2, top - 10, FIELD_WIDTH, 9,
            Component.literal("Direction"), this.font));

        this.direction = this.data.direction();
        this.addRenderableWidget(CycleButton.builder((String d) -> Component.literal(d.isEmpty() ? "Any" : d), this.direction)
            .withValues(directionOptions(this.direction))
            .displayOnlyValue()
            .create(cx - FIELD_WIDTH / 2, top, FIELD_WIDTH, FIELD_HEIGHT, Component.literal("Direction"),
                (button, value) -> this.direction = value));

        // Exact station tether: overrides direction matching, picked from the stops reachable from this bump.
        this.addRenderableWidget(new StringWidget(cx - FIELD_WIDTH / 2, top + 26, FIELD_WIDTH, 9,
            Component.literal("Station tether"), this.font));
        List<String> options = buildOptions();
        String initial = this.stationKey.isEmpty() ? NONE : this.stationKey;
        this.addRenderableWidget(CycleButton.builder((String s) -> Component.literal(s), initial)
            .withValues(options)
            .displayOnlyValue()
            .create(cx - FIELD_WIDTH / 2, top + 36, FIELD_WIDTH, FIELD_HEIGHT, Component.literal("Station tether"),
                (button, value) -> this.stationKey = value.equals(NONE) ? "" : value));

        this.addRenderableWidget(Button.builder(Component.literal("Done"), b -> save())
            .bounds(cx - FIELD_WIDTH / 2, top + 70, FIELD_WIDTH / 2 - 2, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> this.onClose())
            .bounds(cx + 2, top + 70, FIELD_WIDTH / 2 - 2, 20).build());
    }

    // The dropdown values: "(none)" first, then the reachable stops' keys, and the stored key when it is not among them so an unloaded target is not lost.
    private List<String> buildOptions() {
        List<String> options = new ArrayList<>();
        options.add(NONE);
        for (String key : this.data.stationKeys()) {
            if (!options.contains(key)) {
                options.add(key);
            }
        }
        if (!this.stationKey.isEmpty() && !options.contains(this.stationKey)) {
            options.add(this.stationKey);
        }
        return options;
    }

    // Blank for any, the four bounds, their terminus forms, and the stored value when it is none of them.
    private static List<String> directionOptions(String current) {
        List<String> options = new ArrayList<>(List.of(
            "",
            "Northbound",
            "Eastbound",
            "Southbound",
            "Westbound",
            "T_Northbound",
            "T_Eastbound",
            "T_Southbound",
            "T_Westbound"));
        if (!options.contains(current)) {
            options.add(current);
        }
        return options;
    }

    private void save() {
        ClientPlayNetworking.send(new MetroNetworking.BumpEdit(this.data.pos(),
            this.direction, this.stationKey));
        this.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
