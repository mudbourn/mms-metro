package info.mudbourn.mmsmetro.client.screen;

import info.mudbourn.mmsmetro.network.PictureNetworking;
import info.mudbourn.mmsmetro.picture.PictureSize;
import info.mudbourn.mmsmetro.picture.Pictures;
import info.mudbourn.mmsrendercommon.client.panel.Dropdown;
import info.mudbourn.mmsrendercommon.client.panel.HeaderRow;
import info.mudbourn.mmsrendercommon.client.panel.NavButton;
import info.mudbourn.mmsrendercommon.client.panel.NavRow;
import info.mudbourn.mmsrendercommon.client.panel.RowList;
import info.mudbourn.mmsrendercommon.client.panel.SettingRow;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class PictureEditScreen extends EditScreen {
    private static final int SEARCH_WIDTH = 120;
    private static final int SIZE_WIDTH = 80;

    private final PictureNetworking.OpenPictureScreen data;
    private String picture;
    private PictureSize size;

    public PictureEditScreen(PictureNetworking.OpenPictureScreen data) {
        super(Component.translatable("gui.mms_metro.picture.title"));
        this.data = data;
        picture = data.picture();
        size = data.size();
    }

    @Override
    protected int buildHeader() {
        addSearch(
            width - SEARCH_WIDTH - GAP,
            GAP,
            SEARCH_WIDTH
        );

        return super.buildHeader();
    }

    @Override
    protected List<RowList.Row> content() {
        List<RowList.Row> rows = new ArrayList<>();

        rows.add(new SettingRow(
            label(picture),
            Component.translatable("gui.mms_metro.picture.size"),
            null,
            new Dropdown<>(
                this,
                SIZE_WIDTH,
                () -> List.of(PictureSize.values()),
                () -> size,
                option -> Component.literal(option.getSerializedName()),
                option -> size = option
            ).enabledWhen(() -> !picture.isEmpty())
        ));

        rows.add(new HeaderRow(Component.translatable("gui.mms_metro.picture.list")));
        rows.add(new SettingRow(
            Component.translatable(
                "gui.mms_metro.picture.folder",
                Pictures.FOLDER_NAME
            ),
            null,
            null
        ));

        for (String name : pictures()) {
            rows.add(new NavRow(new NavButton(
                label(name),
                FIELD_WIDTH,
                false,
                () -> name.equals(picture),
                () -> choose(name)
            )));
        }

        return rows;
    }

    @Override
    protected CustomPacketPayload edit() {
        return new PictureNetworking.PictureEdit(
            data.pos(),
            picture,
            size
        );
    }

    private List<String> pictures() {
        Set<String> names = new LinkedHashSet<>();
        names.add("");
        names.add(data.picture());
        names.addAll(data.pictures());

        return names.stream()
            .filter(name -> label(name).getString().toLowerCase(Locale.ROOT).contains(query()))
            .toList();
    }

    private void choose(String name) {
        picture = name;

        if (name.isEmpty()) {
            size = PictureSize.SQUARE;
        }

        showRows(true);
    }

    private static Component label(String name) {
        return name.isEmpty() ? Component.translatable("gui.mms_metro.picture.metro_map") : Component.literal(name);
    }
}
