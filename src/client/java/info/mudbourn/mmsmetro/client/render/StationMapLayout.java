package info.mudbourn.mmsmetro.client.render;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import info.mudbourn.mmsmetro.MmsMetro;
import java.io.IOException;
import java.io.Reader;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jetbrains.annotations.Nullable;

public final class StationMapLayout implements ResourceManagerReloadListener {

    public static final Identifier ID = Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "station_map");

    private static final Identifier FILE = ID.withPath("station_map/stations.json");
    private static final Layout EMPTY = new Layout(1600, List.of());

    private static Layout layout = EMPTY;

    public static int size() {
        return layout.size();
    }

    @Nullable
    public static Station find(String stationName) {
        String wanted = stationName.strip().toLowerCase(Locale.ROOT);

        return layout.stations().stream()
            .filter(station -> station.matches(wanted))
            .max(Comparator.comparingInt(station -> station.name().length()))
            .orElse(null);
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        try (Reader reader = manager.openAsReader(FILE)) {
            layout = new Gson().fromJson(reader, Layout.class);
        } catch (IOException | JsonParseException e) {
            layout = EMPTY;
            MmsMetro.LOGGER.error("Could not read the station map layout {}", FILE, e);
        }
    }

    public record Station(
        String name,
        int x,
        int y,
        int radius,
        @SerializedName("label_x") int labelX,
        @SerializedName("label_y") int labelY
    ) {

        private boolean matches(String wanted) {
            String own = this.name.toLowerCase(Locale.ROOT);

            return wanted.equals(own) || wanted.startsWith(own + " ");
        }
    }

    private record Layout(int size, List<Station> stations) {
    }
}
