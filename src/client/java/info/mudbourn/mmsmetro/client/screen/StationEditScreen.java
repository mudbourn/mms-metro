package info.mudbourn.mmsmetro.client.screen;

import info.mudbourn.mmsmetro.block.entity.StationBlockEntity;
import info.mudbourn.mmsmetro.block.entity.TerminusMode;
import info.mudbourn.mmsmetro.network.MetroNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

// The station editor: one field per station property, applied all at once when Done is pressed.
public class StationEditScreen extends Screen {

    private static final int FIELD_WIDTH = 220;
    private static final int FIELD_HEIGHT = 18;
    private static final int ROW_SPACING = 30;
    private static final int HUB_WIDTH = 64;
    private static final int TERMINUS_WIDTH = FIELD_WIDTH - HUB_WIDTH - 8;

    private record TerminusChoice(TerminusMode mode, Direction heading) {
    }

    private final MetroNetworking.OpenStationScreen data;

    private EditBox nameField;
    private EditBox lineField;
    private String direction;
    private EditBox nextField;
    private EditBox exitField;
    private EditBox transferField;
    private EditBox dwellField;
    private boolean hub;
    private TerminusChoice terminus;
    private Button hubButton;
    private DyeColor lineColor = DyeColor.WHITE;
    private int decommissionEvery;

    public StationEditScreen(MetroNetworking.OpenStationScreen data) {
        super(Component.literal("Edit Station"));
        this.data = data;
        this.hub = data.hub();
        this.terminus = choice(data.terminus(), data.turnedHeading());
        this.decommissionEvery = data.decommissionEvery();
    }

    @Override
    protected void init() {
        int leftX = this.width / 2 - FIELD_WIDTH - 8;
        int rightX = this.width / 2 + 8;
        int contentHeight = ROW_SPACING * 5 + 40;
        int top = Math.max(30, (this.height - contentHeight) / 2 + 10);

        int titleWidth = this.font.width(this.title);
        this.addRenderableWidget(new StringWidget((this.width - titleWidth) / 2, top - 24, titleWidth, 9,
            this.title, this.font));

        this.nameField = labeledField(leftX, top, "Station name", this.data.name(), 64, "e.g. Central");
        this.lineField = labeledField(leftX, top + ROW_SPACING, "Line", this.data.line(), 64, "e.g. Red Line");
        this.direction = this.data.direction().toUpperCase(java.util.Locale.ROOT);
        this.addRenderableWidget(new StringWidget(leftX, top + ROW_SPACING * 2 - 10, FIELD_WIDTH, 9,
            Component.literal("Direction"), this.font));
        this.addRenderableWidget(CycleButton.builder(
                (String d) -> Component.literal(d.isEmpty() ? "Compass heading" : d), this.direction)
            .withValues(directionOptions(this.direction))
            .displayOnlyValue()
            .create(leftX, top + ROW_SPACING * 2, FIELD_WIDTH, FIELD_HEIGHT, Component.literal("Direction"),
                (button, value) -> this.direction = value));
        this.nextField = labeledField(leftX, top + ROW_SPACING * 3, "Next stop", this.data.next(), 64, "next station name");

        this.exitField = labeledField(rightX, top, "Exit side (left/right/both)", this.data.exit(), 32, "left / right / both");
        this.transferField = labeledField(rightX, top + ROW_SPACING, "Transfer line", this.data.transfer(), 64, "line to transfer to");
        this.dwellField = labeledField(rightX, top + ROW_SPACING * 2, "Dwell (ticks)", Integer.toString(this.data.dwell()), 6, "e.g. 60");

        int toggleY = top + ROW_SPACING * 3;
        this.hubButton = Button.builder(hubMessage(), b -> {
            this.hub = !this.hub;
            b.setMessage(hubMessage());
        }).bounds(rightX, toggleY, HUB_WIDTH, FIELD_HEIGHT).build();
        this.addRenderableWidget(this.hubButton);

        this.addRenderableWidget(CycleButton.builder(StationEditScreen::terminusMessage, this.terminus)
            .withValues(terminusChoices())
            .withTooltip(choice -> Tooltip.create(terminusHelp(choice)))
            .displayOnlyValue()
            .create(
                rightX + FIELD_WIDTH - TERMINUS_WIDTH,
                toggleY,
                TERMINUS_WIDTH,
                FIELD_HEIGHT,
                Component.literal("Terminus"),
                (button, value) -> this.terminus = value));

        this.lineColor = DyeColor.byName(this.data.color(), DyeColor.WHITE);
        int colorY = top + ROW_SPACING * 4;
        this.addRenderableWidget(CycleButton.builder(
                (DyeColor dye) -> Component.literal("Line color: " + prettyName(dye)), this.lineColor)
            .withValues(DyeColor.values())
            .displayOnlyValue()
            .create(
                leftX,
                colorY,
                FIELD_WIDTH,
                FIELD_HEIGHT,
                Component.literal("Line color"),
                (button, value) -> this.lineColor = value));

        this.addRenderableWidget(CycleButton.builder(
                StationEditScreen::decommissionMessage,
                this.decommissionEvery)
            .withValues(IntStream.rangeClosed(0, StationBlockEntity.MAX_DECOMMISSION).boxed().toList())
            .withTooltip(every -> Tooltip.create(Component.literal(
                "At a terminus with a circulation block further along, how often a train goes on to it.")))
            .displayOnlyValue()
            .create(
                rightX,
                colorY,
                FIELD_WIDTH,
                FIELD_HEIGHT,
                Component.literal("Decommission"),
                (button, value) -> this.decommissionEvery = value));

        this.addRenderableWidget(new MultiLineTextWidget(
                leftX,
                colorY + FIELD_HEIGHT + 5,
                Component.literal(this.data.decommissionStatus()),
                this.font)
            .setMaxWidth(FIELD_WIDTH * 2 + 16)
            .setMaxRows(2));

        int bottom = top + ROW_SPACING * 5 + 20;
        this.addRenderableWidget(Button.builder(Component.literal("Done"), b -> save())
            .bounds(this.width / 2 - 154, bottom, 150, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> this.onClose())
            .bounds(this.width / 2 + 4, bottom, 150, 20).build());
    }

    // Blank for the compass heading, the four bounds, and the stored label when it is none of them.
    private static java.util.List<String> directionOptions(String current) {
        java.util.List<String> options = new java.util.ArrayList<>(java.util.List.of(
            "",
            "NORTHBOUND",
            "EASTBOUND",
            "SOUTHBOUND",
            "WESTBOUND"));
        if (!options.contains(current)) {
            options.add(current);
        }
        return options;
    }

    private EditBox labeledField(int x, int y, String label, String value, int maxLength, String placeholder) {
        this.addRenderableWidget(new StringWidget(x, y - 10, FIELD_WIDTH, 9, Component.literal(label), this.font));
        EditBox field = new EditBox(this.font, x, y, FIELD_WIDTH, FIELD_HEIGHT, Component.empty());
        field.setMaxLength(maxLength);
        field.setHint(Component.literal(placeholder));
        field.setValue(value);
        this.addRenderableWidget(field);
        return field;
    }

    // Turns a DyeColor's snake_case name into a spaced, capitalised label.
    private static String prettyName(DyeColor dye) {
        String[] parts = dye.getName().split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    private static Component decommissionMessage(int every) {
        return Component.literal("Decommission: " + switch (every) {
            case 0 -> "never";
            case 1 -> "every train";
            default -> "1 in " + every + " trains";
        });
    }

    private Component hubMessage() {
        return Component.literal("Hub: " + (this.hub ? "yes" : "no"));
    }

    private static TerminusChoice choice(TerminusMode mode, Direction heading) {
        return new TerminusChoice(mode, mode == TerminusMode.ONE_WAY ? heading : null);
    }

    private List<TerminusChoice> terminusChoices() {
        List<TerminusChoice> choices = new ArrayList<>();
        choices.add(choice(TerminusMode.NONE, null));
        for (Direction heading : this.data.headings()) {
            choices.add(choice(TerminusMode.ONE_WAY, heading));
        }
        choices.add(choice(TerminusMode.TURNBACK, null));
        if (!choices.contains(this.terminus)) {
            choices.add(this.terminus);
        }
        return choices;
    }

    private static Component terminusMessage(TerminusChoice choice) {
        return Component.literal(switch (choice.mode()) {
            case NONE -> "Terminus: no";
            case ONE_WAY -> "Terminus: " + choice.heading().getName() + "bound";
            case TURNBACK -> "Turnback";
        });
    }

    private static Component terminusHelp(TerminusChoice choice) {
        return Component.literal(switch (choice.mode()) {
            case NONE -> "Trains stop here and carry on.";
            case ONE_WAY -> "Trains heading " + choice.heading().getName()
                + " turn around here. Trains heading the other way pull fully past this block, stop and carry on.";
            case TURNBACK -> "Trains from both directions turn around here.";
        });
    }

    private void save() {
        int dwell;
        try {
            dwell = Math.max(0, Integer.parseInt(this.dwellField.getValue().trim()));
        } catch (NumberFormatException e) {
            dwell = this.data.dwell();
        }
        Direction heading = this.terminus.heading() == null
            ? this.data.turnedHeading()
            : this.terminus.heading();
        ClientPlayNetworking.send(new MetroNetworking.StationEdit(
            this.data.pos(),
            this.nameField.getValue(),
            this.lineField.getValue(),
            this.lineColor.getName(),
            this.direction,
            this.nextField.getValue(),
            this.exitField.getValue(),
            this.transferField.getValue(),
            this.hub,
            this.terminus.mode(),
            heading,
            dwell,
            this.decommissionEvery));
        this.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
