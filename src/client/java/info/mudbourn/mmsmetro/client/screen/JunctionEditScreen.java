package info.mudbourn.mmsmetro.client.screen;

import info.mudbourn.mmsmetro.block.entity.JunctionBlockEntity;
import info.mudbourn.mmsmetro.block.entity.JunctionType;
import info.mudbourn.mmsmetro.client.render.JunctionPreviewRenderer;
import info.mudbourn.mmsmetro.client.render.JunctionRailModels;
import info.mudbourn.mmsmetro.network.MetroNetworking;
import info.mudbourn.mmsrendercommon.client.panel.Dropdown;
import info.mudbourn.mmsrendercommon.client.panel.HeaderRow;
import info.mudbourn.mmsrendercommon.client.panel.LiveButton;
import info.mudbourn.mmsrendercommon.client.panel.NavButton;
import info.mudbourn.mmsrendercommon.client.panel.NavRow;
import info.mudbourn.mmsrendercommon.client.panel.RowList;
import info.mudbourn.mmsrendercommon.client.panel.SettingRow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

public class JunctionEditScreen extends EditScreen {
    private static final int DIRECTION_WIDTH = 80;
    private static final int PREVIEW_HEIGHT = 90;
    private static final int PREVIEW_BACKGROUND = 0xA0101010;
    private static final int LETTER_COLOR = 0xFFFFFFFF;
    private static final List<Direction> HEADINGS = List.of(
        Direction.NORTH,
        Direction.EAST,
        Direction.SOUTH,
        Direction.WEST
    );

    private final MetroNetworking.OpenJunctionScreen data;
    private final List<JunctionType> types;
    private final Direction view;
    private JunctionType type;
    private Direction direction;
    private int yieldingHeadings;

    public JunctionEditScreen(MetroNetworking.OpenJunctionScreen data) {
        super(Component.translatable("gui.mms_metro.junction.title"));
        this.data = data;
        type = data.rail();
        direction = data.direction();
        yieldingHeadings = data.yieldingHeadings();
        view = Minecraft.getInstance().player.getDirection();
        types = new ArrayList<>(JunctionType.choices());

        if (type == JunctionType.CUSTOM) {
            types.add(JunctionType.CUSTOM);
        }
    }

    @Override
    protected List<NavRow> navigation() {
        return types.stream()
            .map(option -> new NavRow(new NavButton(
                Component.literal(option.label()),
                FIELD_WIDTH,
                false,
                () -> option == type,
                () -> {
                    type = option;
                    showRows(true);
                }
            )))
            .toList();
    }

    @Override
    protected List<RowList.Row> content() {
        List<RowList.Row> rows = new ArrayList<>();

        rows.add(new PreviewRow());
        rows.add(note(description()));

        if (type.directional()) {
            rows.add(row(
                Component.translatable("gui.mms_metro.junction.direction"),
                new Dropdown<>(
                    this,
                    DIRECTION_WIDTH,
                    () -> HEADINGS,
                    () -> direction,
                    JunctionEditScreen::capitalName,
                    heading -> {
                        direction = heading;
                        showRows(true);
                    }
                )
            ));
        }

        rows.add(new HeaderRow(Component.translatable("gui.mms_metro.junction.yield")));

        for (Direction heading : HEADINGS) {
            int bit = JunctionBlockEntity.headingBit(heading);

            rows.add(new SettingRow(
                Component.translatable(
                    "gui.mms_metro.junction.yield.heading",
                    name(heading)
                ),
                null,
                Component.translatable(
                    "gui.mms_metro.junction.yield.tooltip",
                    name(heading)
                ),
                new LiveButton(
                    TOGGLE_WIDTH,
                    () -> Component.translatable((yieldingHeadings & bit) != 0
                        ? "gui.mms_metro.junction.yield.yes"
                        : "gui.mms_metro.junction.yield.no"),
                    () -> yieldingHeadings ^= bit
                )
            ));
        }

        return rows;
    }

    @Override
    protected CustomPacketPayload edit() {
        return new MetroNetworking.JunctionEdit(
            data.pos(),
            type,
            direction,
            yieldingHeadings
        );
    }

    private Component description() {
        Component ahead = name(direction);
        Component back = name(direction.getOpposite());
        Component right = name(direction.getClockWise());
        Component left = name(direction.getCounterClockWise());

        return switch (type) {
            case SPLIT_LEFT -> split(
                ahead,
                left,
                back
            );
            case SPLIT_RIGHT -> split(
                ahead,
                right,
                back
            );
            case MERGE_LEFT -> split(
                right,
                ahead,
                ahead
            );
            case MERGE_RIGHT -> split(
                left,
                ahead,
                ahead
            );
            case CROSSING -> Component.translatable("gui.mms_metro.junction.crossing");
            case FOLLOW -> Component.translatable("gui.mms_metro.junction.follow");
            case CUSTOM -> Component.translatable("gui.mms_metro.junction.custom");
        };
    }

    private static Component split(Component turning, Component turned, Component straight) {
        return Component.translatable(
            "gui.mms_metro.junction.turns",
            turning,
            turned,
            straight
        );
    }

    private static Component name(Direction direction) {
        return Component.translatable("gui.mms_metro.direction." + direction.getName());
    }

    private static Component capitalName(Direction direction) {
        return Component.translatable("gui.mms_metro.direction." + direction.getName() + ".capital");
    }

    private static Component letter(Direction direction) {
        return Component.translatable("gui.mms_metro.direction." + direction.getName() + ".letter");
    }

    private final class PreviewRow extends RowList.Row {
        @Override
        protected int measure(int width) {
            return PREVIEW_HEIGHT;
        }

        @Override
        protected void paint(
            GuiGraphicsExtractor graphics,
            int mouseX,
            int mouseY,
            boolean hovered
        ) {
            Font font = Minecraft.getInstance().font;
            int top = getContentY();
            int bottom = getContentBottom();
            int size = bottom - top;
            int centerX = (getContentX() + getContentRight()) / 2;
            int centerY = (top + bottom) / 2;
            int side = size / 2 + 12;
            BlockStateModel model = JunctionRailModels.model(
                type,
                JunctionRailModels.quartersBetween(
                    view,
                    direction
                )
            );

            graphics.fill(
                getContentX(),
                top,
                getContentRight(),
                bottom,
                PREVIEW_BACKGROUND
            );

            if (model != null) {
                JunctionPreviewRenderer.submit(
                    graphics,
                    model,
                    centerX - size / 2,
                    top,
                    size
                );
            }

            graphics.centeredText(
                font,
                letter(view),
                centerX,
                top + 3,
                LETTER_COLOR
            );
            graphics.centeredText(
                font,
                letter(view.getOpposite()),
                centerX,
                bottom - 11,
                LETTER_COLOR
            );
            graphics.centeredText(
                font,
                letter(view.getClockWise()),
                centerX + side,
                centerY - 4,
                LETTER_COLOR
            );
            graphics.centeredText(
                font,
                letter(view.getCounterClockWise()),
                centerX - side,
                centerY - 4,
                LETTER_COLOR
            );
        }
    }
}
