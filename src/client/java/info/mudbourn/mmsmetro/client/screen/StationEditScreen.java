package info.mudbourn.mmsmetro.client.screen;

import info.mudbourn.mmsmetro.block.entity.StationBlockEntity;
import info.mudbourn.mmsmetro.block.entity.TerminusMode;
import info.mudbourn.mmsmetro.network.MetroNetworking;
import info.mudbourn.mmsrendercommon.client.panel.Dropdown;
import info.mudbourn.mmsrendercommon.client.panel.HeaderRow;
import info.mudbourn.mmsrendercommon.client.panel.LiveButton;
import info.mudbourn.mmsrendercommon.client.panel.RowList;
import info.mudbourn.mmsrendercommon.client.panel.SettingRow;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.DyeColor;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.IntStream;

public class StationEditScreen extends EditScreen {
    private static final int TEXT_LENGTH = 64;
    private static final int DWELL_LENGTH = 6;
    private static final int VALID = 0xFFE0E0E0;
    private static final int INVALID = 0xFFFF5555;
    private static final List<String> DIRECTIONS = List.of(
        "",
        "NORTHBOUND",
        "EASTBOUND",
        "SOUTHBOUND",
        "WESTBOUND"
    );
    private static final List<String> EXIT_SIDES = List.of(
        "",
        "left",
        "right",
        "both"
    );

    private final MetroNetworking.OpenStationScreen data;
    private String name;
    private String line;
    private DyeColor color;
    private String direction;
    private String next;
    private String transfer;
    private String exit;
    private boolean hub;
    private String dwell;
    private TerminusChoice terminus;
    private int decommissionEvery;

    public StationEditScreen(MetroNetworking.OpenStationScreen data) {
        super(Component.translatable("gui.mms_metro.station.title"));
        this.data = data;
        name = data.name();
        line = data.line();
        color = DyeColor.byName(
            data.color(),
            DyeColor.WHITE
        );
        direction = data.direction().toUpperCase(Locale.ROOT);
        next = data.next();
        transfer = data.transfer();
        exit = data.exit();
        hub = data.hub();
        dwell = Integer.toString(data.dwell());
        terminus = choice(
            data.terminus(),
            data.turnedHeading()
        );
        decommissionEvery = data.decommissionEvery();
    }

    @Override
    protected List<RowList.Row> content() {
        List<RowList.Row> rows = new ArrayList<>();

        rows.add(new HeaderRow(Component.translatable("gui.mms_metro.station.sign")));
        rows.add(textRow(
            "name",
            name,
            text -> name = text
        ));
        rows.add(textRow(
            "line",
            line,
            text -> line = text
        ));
        rows.add(row(
            Component.translatable("gui.mms_metro.station.color"),
            new Dropdown<>(
                this,
                FIELD_WIDTH,
                () -> List.of(DyeColor.values()),
                () -> color,
                dye -> Component.translatable("color.minecraft." + dye.getName()),
                dye -> color = dye
            )
        ));
        rows.add(row(
            Component.translatable("gui.mms_metro.station.hub"),
            LiveButton.toggle(
                TOGGLE_WIDTH,
                () -> hub,
                value -> hub = value
            )
        ));

        rows.add(new HeaderRow(Component.translatable("gui.mms_metro.station.route")));
        rows.add(row(
            Component.translatable("gui.mms_metro.station.direction"),
            new Dropdown<>(
                this,
                FIELD_WIDTH,
                () -> withCurrent(
                    DIRECTIONS,
                    direction
                ),
                () -> direction,
                option -> option.isEmpty()
                    ? Component.translatable("gui.mms_metro.station.direction.compass")
                    : Component.literal(option),
                option -> direction = option
            )
        ));
        rows.add(textRow(
            "next",
            next,
            text -> next = text
        ));
        rows.add(textRow(
            "transfer",
            transfer,
            text -> transfer = text
        ));
        rows.add(row(
            Component.translatable("gui.mms_metro.station.exit"),
            new Dropdown<>(
                this,
                FIELD_WIDTH,
                () -> withCurrent(
                    EXIT_SIDES,
                    exit
                ),
                () -> exit,
                StationEditScreen::exitLabel,
                option -> exit = option
            )
        ));

        rows.add(new HeaderRow(Component.translatable("gui.mms_metro.station.trains")));
        rows.add(dwellRow());
        rows.add(new SettingRow(
            Component.translatable("gui.mms_metro.station.terminus"),
            terminusHelp(),
            null,
            new Dropdown<>(
                this,
                FIELD_WIDTH,
                this::terminusChoices,
                () -> terminus,
                StationEditScreen::terminusLabel,
                option -> {
                    terminus = option;
                    showRows(true);
                }
            )
        ));
        rows.add(new SettingRow(
            Component.translatable("gui.mms_metro.station.decommission"),
            data.decommissionStatus().isBlank() ? null : Component.literal(data.decommissionStatus()),
            Component.translatable("gui.mms_metro.station.decommission.tooltip"),
            new Dropdown<>(
                this,
                FIELD_WIDTH,
                () -> IntStream.rangeClosed(
                    0,
                    StationBlockEntity.MAX_DECOMMISSION
                ).boxed().toList(),
                () -> decommissionEvery,
                StationEditScreen::decommissionLabel,
                every -> decommissionEvery = every
            )
        ));

        return rows;
    }

    @Override
    protected CustomPacketPayload edit() {
        return new MetroNetworking.StationEdit(
            data.pos(),
            name,
            line,
            color.getName(),
            direction,
            next,
            exit,
            transfer,
            hub,
            terminus.mode(),
            terminus.heading() == null ? data.turnedHeading() : terminus.heading(),
            isDwell(dwell) ? Integer.parseInt(dwell.strip()) : data.dwell(),
            decommissionEvery
        );
    }

    private RowList.Row textRow(String key, String value, Consumer<String> onChange) {
        Component label = Component.translatable("gui.mms_metro.station." + key);
        EditBox box = field(
            label,
            Component.translatable("gui.mms_metro.station." + key + ".hint"),
            TEXT_LENGTH,
            value
        );
        box.setResponder(onChange);

        return row(
            label,
            box
        );
    }

    private RowList.Row dwellRow() {
        Component label = Component.translatable("gui.mms_metro.station.dwell");
        EditBox box = field(
            label,
            Component.translatable("gui.mms_metro.station.dwell.hint"),
            DWELL_LENGTH,
            dwell
        );
        box.setResponder(text -> {
            dwell = text;
            box.setTextColor(isDwell(text) ? VALID : INVALID);
        });
        box.setTextColor(isDwell(dwell) ? VALID : INVALID);

        return row(
            label,
            box
        );
    }

    private List<TerminusChoice> terminusChoices() {
        Set<TerminusChoice> choices = new LinkedHashSet<>();
        choices.add(choice(
            TerminusMode.NONE,
            null
        ));
        data.headings().forEach(heading -> choices.add(choice(
            TerminusMode.ONE_WAY,
            heading
        )));
        choices.add(choice(
            TerminusMode.TURNBACK,
            null
        ));
        choices.add(terminus);

        return List.copyOf(choices);
    }

    private Component terminusHelp() {
        return switch (terminus.mode()) {
            case NONE -> Component.translatable("gui.mms_metro.station.terminus.none.help");
            case ONE_WAY -> Component.translatable(
                "gui.mms_metro.station.terminus.one_way.help",
                heading(terminus)
            );
            case TURNBACK -> Component.translatable("gui.mms_metro.station.terminus.turnback.help");
        };
    }

    private static Component terminusLabel(TerminusChoice choice) {
        return switch (choice.mode()) {
            case NONE -> Component.translatable("gui.mms_metro.station.terminus.none");
            case ONE_WAY -> Component.translatable(
                "gui.mms_metro.station.terminus.one_way",
                heading(choice)
            );
            case TURNBACK -> Component.translatable("gui.mms_metro.station.terminus.turnback");
        };
    }

    private static Component heading(TerminusChoice choice) {
        return Component.translatable("gui.mms_metro.direction." + choice.heading().getName());
    }

    private static Component exitLabel(String side) {
        if (side.isEmpty()) {
            return Component.translatable("gui.mms_metro.station.exit.unset");
        }

        return EXIT_SIDES.contains(side)
            ? Component.translatable("gui.mms_metro.station.exit." + side)
            : Component.literal(side);
    }

    private static Component decommissionLabel(int every) {
        return switch (every) {
            case 0 -> Component.translatable("gui.mms_metro.station.decommission.never");
            case 1 -> Component.translatable("gui.mms_metro.station.decommission.every");
            default -> Component.translatable(
                "gui.mms_metro.station.decommission.one_in",
                every
            );
        };
    }

    private static TerminusChoice choice(TerminusMode mode, Direction heading) {
        return new TerminusChoice(
            mode,
            mode == TerminusMode.ONE_WAY ? heading : null
        );
    }

    private static List<String> withCurrent(List<String> options, String current) {
        Set<String> all = new LinkedHashSet<>(options);
        all.add(current);

        return List.copyOf(all);
    }

    private static boolean isDwell(String text) {
        return text.strip().matches("\\d+");
    }

    private record TerminusChoice(TerminusMode mode, Direction heading) {
    }
}
