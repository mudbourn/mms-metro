package info.mudbourn.mmsmetro.client.screen;

import info.mudbourn.mmsrendercommon.client.panel.LiveButton;
import info.mudbourn.mmsrendercommon.client.panel.NavRow;
import info.mudbourn.mmsrendercommon.client.panel.PanelScreen;
import info.mudbourn.mmsrendercommon.client.panel.RowList;
import info.mudbourn.mmsrendercommon.client.panel.SettingRow;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

abstract class EditScreen extends PanelScreen {
    protected static final int FIELD_WIDTH = 150;
    protected static final int TOGGLE_WIDTH = 50;

    protected EditScreen(Component title) {
        super(
            title,
            null
        );
    }

    protected abstract CustomPacketPayload edit();

    @Override
    protected int buildHeader() {
        StringWidget heading = new StringWidget(
            title,
            font
        );
        heading.setPosition(
            GAP * 2,
            10
        );
        addRenderableOnly(heading);

        return BAR_HEIGHT;
    }

    @Override
    protected List<NavRow> navigation() {
        return List.of();
    }

    @Override
    protected List<AbstractWidget> footer() {
        return List.of(
            new LiveButton(
                100,
                () -> CommonComponents.GUI_DONE,
                this::save
            ),
            new LiveButton(
                100,
                () -> CommonComponents.GUI_CANCEL,
                this::onClose
            )
        );
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    protected final EditBox field(
        Component label,
        Component hint,
        int maxLength,
        String value
    ) {
        EditBox box = new EditBox(
            font,
            0,
            0,
            FIELD_WIDTH,
            20,
            label
        );
        box.setMaxLength(maxLength);
        box.setHint(hint);
        box.setValue(value);
        box.moveCursorToStart(false);

        return box;
    }

    protected static RowList.Row row(Component label, AbstractWidget control) {
        return new SettingRow(
            label,
            null,
            null,
            control
        );
    }

    protected static RowList.Row note(Component message) {
        return new SettingRow(
            message,
            null,
            null
        );
    }

    private void save() {
        ClientPlayNetworking.send(edit());
        onClose();
    }
}
