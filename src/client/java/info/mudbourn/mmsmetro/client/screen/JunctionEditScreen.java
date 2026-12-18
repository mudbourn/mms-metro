package info.mudbourn.mmsmetro.client.screen;

import info.mudbourn.mmsmetro.block.entity.JunctionBlockEntity;
import info.mudbourn.mmsmetro.block.entity.JunctionType;
import info.mudbourn.mmsmetro.client.render.JunctionPreviewRenderer;
import info.mudbourn.mmsmetro.client.render.JunctionRailModels;
import info.mudbourn.mmsmetro.network.MetroNetworking;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

// The junction editor: a list of junction rails beside a preview of the picked one, drawn the way the player looks at it.
public class JunctionEditScreen extends Screen {

    private static final int PANEL_WIDTH = 270;
    private static final int LIST_WIDTH = 124;
    private static final int ROW_HEIGHT = 22;
    private static final int BUTTON_HEIGHT = 20;
    private static final int PREVIEW_LEFT = LIST_WIDTH + 8;
    private static final int PREVIEW_WIDTH = PANEL_WIDTH - PREVIEW_LEFT;
    private static final int PREVIEW_BACKGROUND = 0xA0101010;
    private static final int LABEL_COLOR = 0xFFFFFFFF;

    private final MetroNetworking.OpenJunctionScreen data;
    private final List<JunctionType> types;
    // World direction at the top of the preview.
    private final Direction view;
    private JunctionType type;
    private Direction direction;
    private int yieldingHeadings;
    private Button directionButton;
    private MultiLineTextWidget description;

    public JunctionEditScreen(MetroNetworking.OpenJunctionScreen data) {
        super(Component.literal("Edit Junction"));
        this.data = data;
        this.type = data.rail();
        this.direction = data.direction();
        this.yieldingHeadings = data.yieldingHeadings();
        this.view = Minecraft.getInstance().player.getDirection();
        this.types = new ArrayList<>(JunctionType.choices());
        if (data.rail() == JunctionType.CUSTOM) {
            this.types.add(JunctionType.CUSTOM);
        }
    }

    @Override
    protected void init() {
        int left = left();
        int top = top();
        int titleWidth = this.font.width(this.title);
        this.addRenderableWidget(new StringWidget((this.width - titleWidth) / 2, top - 14, titleWidth, 9, this.title, this.font));

        for (int i = 0; i < this.types.size(); i++) {
            JunctionType row = this.types.get(i);
            Button button = Button.builder(Component.literal(row.label()), b -> {
                this.type = row;
                refresh();
            }).bounds(left, top + i * ROW_HEIGHT, LIST_WIDTH, BUTTON_HEIGHT).build();
            button.setOverrideRenderHighlightedSprite(() -> this.type == row || button.isHoveredOrFocused());
            this.addRenderableWidget(button);
        }

        int listBottom = top + this.types.size() * ROW_HEIGHT;
        this.directionButton = this.addRenderableWidget(Button.builder(Component.empty(), b -> {
            this.direction = this.direction.getClockWise();
            refresh();
        }).bounds(left + PREVIEW_LEFT, listBottom - ROW_HEIGHT, PREVIEW_WIDTH, BUTTON_HEIGHT).build());

        this.description = this.addRenderableWidget(
            new MultiLineTextWidget(left, listBottom + 4, Component.empty(), this.font).setMaxWidth(PANEL_WIDTH));

        addYieldButtons(
            left,
            listBottom + 28
        );

        int buttons = listBottom + 28 + ROW_HEIGHT;
        this.addRenderableWidget(Button.builder(Component.literal("Done"), b -> save())
            .bounds(left, buttons, PANEL_WIDTH / 2 - 2, BUTTON_HEIGHT).build());
        this.addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> this.onClose())
            .bounds(left + PANEL_WIDTH / 2 + 2, buttons, PANEL_WIDTH / 2 - 2, BUTTON_HEIGHT).build());
        refresh();
    }

    private void addYieldButtons(
        int left,
        int y
    ) {
        Direction[] headings = {
            Direction.NORTH,
            Direction.EAST,
            Direction.SOUTH,
            Direction.WEST
        };

        int step = (PANEL_WIDTH + 2) / headings.length;

        for (int i = 0; i < headings.length; i++) {
            Direction heading = headings[i];

            Button button = Button.builder(
                yieldLabel(heading),
                b -> {
                    this.yieldingHeadings ^= JunctionBlockEntity.headingBit(heading);
                    b.setMessage(yieldLabel(heading));
                }
            ).bounds(
                left + i * step,
                y,
                step - 2,
                BUTTON_HEIGHT
            ).tooltip(
                Tooltip.create(Component.literal("Whether trains heading " + name(heading) + " give way to trains from other sides."))
            ).build();

            this.addRenderableWidget(button);
        }
    }

    private Component yieldLabel(Direction heading) {
        boolean yields = (this.yieldingHeadings & JunctionBlockEntity.headingBit(heading)) != 0;

        return Component.literal(letter(heading) + name(heading).substring(1) + (yields ? ": yield" : ": go"));
    }

    // Left edge of the panel.
    private int left() {
        return (this.width - PANEL_WIDTH) / 2;
    }

    private int top() {
        return (this.height - this.types.size() * ROW_HEIGHT - 48 - ROW_HEIGHT) / 2 + 7;
    }

    // Updates the direction button and description for the picked rail.
    private void refresh() {
        this.directionButton.active = this.type.directional();
        this.directionButton.setMessage(Component.literal(
            this.type.directional() ? "Direction: " + name(this.direction) : "Same in every direction"));
        this.description.setMessage(Component.literal(describe()));
    }

    // What trains do on the picked rail, in world directions.
    private String describe() {
        String ahead = name(this.direction);
        String back = name(this.direction.getOpposite());
        String right = name(this.direction.getClockWise());
        String left = name(this.direction.getCounterClockWise());
        return switch (this.type) {
            case SPLIT_LEFT -> "Trains heading " + ahead + " turn " + left + ". Trains heading " + back + " go straight.";
            case SPLIT_RIGHT -> "Trains heading " + ahead + " turn " + right + ". Trains heading " + back + " go straight.";
            case MERGE_LEFT -> "Trains heading " + right + " turn " + ahead + ". Trains heading " + ahead + " go straight.";
            case MERGE_RIGHT -> "Trains heading " + left + " turn " + ahead + ". Trains heading " + ahead + " go straight.";
            case CROSSING -> "Every train goes straight.";
            case FOLLOW -> "Trains follow the rail as it is laid.";
            case CUSTOM -> "This junction has its own routes. Picking a rail replaces them.";
        };
    }

    private static String name(Direction direction) {
        return direction.getName();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        int x = left() + PREVIEW_LEFT;
        int y = top();
        int height = (this.types.size() - 1) * ROW_HEIGHT - 2;
        int centerX = x + PREVIEW_WIDTH / 2;
        int centerY = y + height / 2;
        graphics.fill(x, y, x + PREVIEW_WIDTH, y + height, PREVIEW_BACKGROUND);

        BlockStateModel model = JunctionRailModels.model(this.type, JunctionRailModels.quartersBetween(this.view, this.direction));
        if (model != null) {
            JunctionPreviewRenderer.submit(graphics, model, centerX - height / 2, y, height);
        }

        graphics.centeredText(this.font, letter(this.view), centerX, y + 3, LABEL_COLOR);
        graphics.centeredText(this.font, letter(this.view.getOpposite()), centerX, y + height - 11, LABEL_COLOR);
        graphics.centeredText(this.font, letter(this.view.getClockWise()), x + PREVIEW_WIDTH - 8, centerY - 4, LABEL_COLOR);
        graphics.centeredText(this.font, letter(this.view.getCounterClockWise()), x + 8, centerY - 4, LABEL_COLOR);
    }

    // The compass letter of a direction.
    private static String letter(Direction direction) {
        return name(direction).substring(0, 1).toUpperCase(Locale.ROOT);
    }

    private void save() {
        ClientPlayNetworking.send(
            new MetroNetworking.JunctionEdit(
                this.data.pos(),
                this.type,
                this.direction,
                this.yieldingHeadings
            )
        );

        this.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
