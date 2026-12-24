package info.mudbourn.mmsmetro.client.screen;

import info.mudbourn.mmsmetro.network.MetroNetworking;
import info.mudbourn.mmsrendercommon.client.panel.Dropdown;
import info.mudbourn.mmsrendercommon.client.panel.RowList;
import info.mudbourn.mmsrendercommon.client.panel.SettingRow;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class BumpEditScreen extends EditScreen {
    private final MetroNetworking.OpenBumpScreen data;
    private String stationKey;

    public BumpEditScreen(MetroNetworking.OpenBumpScreen data) {
        super(Component.translatable("gui.mms_metro.bump.title"));
        this.data = data;
        stationKey = data.stationKey();
    }

    @Override
    protected List<RowList.Row> content() {
        return List.of(new SettingRow(
            Component.translatable("gui.mms_metro.bump.tether"),
            Component.translatable("gui.mms_metro.bump.tether.detail"),
            null,
            new Dropdown<>(
                this,
                FIELD_WIDTH,
                this::stationKeys,
                () -> stationKey,
                key -> key.isEmpty() ? Component.translatable("gui.mms_metro.bump.none") : Component.literal(key),
                key -> stationKey = key
            )
        ));
    }

    @Override
    protected CustomPacketPayload edit() {
        return new MetroNetworking.BumpEdit(
            data.pos(),
            stationKey
        );
    }

    private List<String> stationKeys() {
        Set<String> keys = new LinkedHashSet<>();
        keys.add("");
        keys.addAll(data.stationKeys());
        keys.add(data.stationKey());

        return List.copyOf(keys);
    }
}
