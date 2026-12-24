package info.mudbourn.mmsmetro.client.screen;

import info.mudbourn.mmsmetro.network.MetroNetworking;
import info.mudbourn.mmsmetro.station.CirculationIndex;
import info.mudbourn.mmsmetro.train.Dispatcher;
import info.mudbourn.mmsrendercommon.client.panel.Dropdown;
import info.mudbourn.mmsrendercommon.client.panel.HeaderRow;
import info.mudbourn.mmsrendercommon.client.panel.LiveButton;
import info.mudbourn.mmsrendercommon.client.panel.RowList;
import info.mudbourn.mmsrendercommon.client.panel.SettingRow;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

public class CirculationEditScreen extends EditScreen {
    private final MetroNetworking.OpenCirculationScreen data;
    private String name;
    private int target;
    private boolean free;

    public CirculationEditScreen(MetroNetworking.OpenCirculationScreen data) {
        super(Component.translatable("gui.mms_metro.circulation.title"));
        this.data = data;
        name = data.name();
        target = data.target();
        free = data.free();
    }

    @Override
    protected List<RowList.Row> content() {
        List<RowList.Row> rows = new ArrayList<>();
        Component nameLabel = Component.translatable("gui.mms_metro.circulation.name");
        EditBox nameBox = field(
            nameLabel,
            Component.empty(),
            CirculationIndex.MAX_NAME,
            name
        );
        nameBox.setResponder(text -> name = text);

        rows.add(new HeaderRow(Component.translatable("gui.mms_metro.circulation.status")));
        rows.add(new SettingRow(
            Component.translatable(
                "gui.mms_metro.circulation.running",
                data.running()
            ),
            data.report(),
            null
        ));

        rows.add(new HeaderRow(Component.translatable("gui.mms_metro.circulation.settings")));
        rows.add(row(
            nameLabel,
            nameBox
        ));
        rows.add(row(
            Component.translatable("gui.mms_metro.circulation.target"),
            new Dropdown<>(
                this,
                FIELD_WIDTH,
                () -> IntStream.rangeClosed(
                    Dispatcher.AUTOMATIC,
                    Dispatcher.MAX_TRAINS
                ).boxed().toList(),
                () -> target,
                this::targetLabel,
                count -> target = count
            )
        ));

        if (data.operator()) {
            rows.add(row(
                Component.translatable("gui.mms_metro.circulation.free"),
                LiveButton.toggle(
                    TOGGLE_WIDTH,
                    () -> free,
                    value -> free = value
                )
            ));
        }

        return rows;
    }

    @Override
    protected CustomPacketPayload edit() {
        return new MetroNetworking.CirculationEdit(
            data.pos(),
            name,
            target,
            free
        );
    }

    private Component targetLabel(int count) {
        if (count == 0) {
            return Component.translatable("gui.mms_metro.circulation.target.none");
        }

        if (count != Dispatcher.AUTOMATIC) {
            return Component.literal(Integer.toString(count));
        }

        return data.automatic() > 0
            ? Component.translatable(
                "gui.mms_metro.circulation.target.auto_count",
                data.automatic()
            )
            : Component.translatable("gui.mms_metro.circulation.target.auto");
    }
}
