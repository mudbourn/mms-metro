package info.mudbourn.mmsmetro.train;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

// Where each train's cars were at the start of the tick, bucketed into 16-block cells, so a train asks only about trains near it instead of every train in the dimension.
final class TrainGrid {

    private static final int CELL_SHIFT = 4;

    private final Long2ObjectOpenHashMap<List<Consist>> cells = new Long2ObjectOpenHashMap<>();
    private final Object2IntOpenHashMap<String> lineCounts = new Object2IntOpenHashMap<>();
    // Furthest any train can move in one tick, padded onto every query because the grid is built before trains move.
    private double drift;

    void rebuild(Collection<Consist> trains) {
        this.cells.clear();
        this.lineCounts.clear();
        double fastest = 0.0;
        for (Consist train : trains) {
            long last = Long.MIN_VALUE;
            for (int i = 0; i < train.carCountForGrid(); i++) {
                Vec3 pos = train.carPosForGrid(i);
                long key = SectionPos.asLong(Mth.floor(pos.x) >> CELL_SHIFT, Mth.floor(pos.y) >> CELL_SHIFT, Mth.floor(pos.z) >> CELL_SHIFT);
                if (key == last) {
                    continue;
                }
                last = key;
                List<Consist> cell = this.cells.computeIfAbsent(key, k -> new ArrayList<>(2));
                if (!cell.contains(train)) {
                    cell.add(train);
                }
            }
            this.lineCounts.addTo(train.lineName().toLowerCase(Locale.ROOT), 1);
            fastest = Math.max(fastest, train.speedForGrid());
        }
        this.drift = fastest + Consist.CAR_SPACING + 1.0;
    }

    // Trains other than self with a car within radius of the point (cell-coarse: callers still do their exact checks).
    List<Consist> near(Vec3 point, double radius, Consist self) {
        double r = radius + this.drift;
        int x0 = Mth.floor(point.x - r) >> CELL_SHIFT, x1 = Mth.floor(point.x + r) >> CELL_SHIFT;
        int y0 = Mth.floor(point.y - r) >> CELL_SHIFT, y1 = Mth.floor(point.y + r) >> CELL_SHIFT;
        int z0 = Mth.floor(point.z - r) >> CELL_SHIFT, z1 = Mth.floor(point.z + r) >> CELL_SHIFT;
        List<Consist> found = new ArrayList<>(4);
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    List<Consist> cell = this.cells.get(SectionPos.asLong(x, y, z));
                    if (cell == null) {
                        continue;
                    }
                    for (Consist train : cell) {
                        if (train != self && !found.contains(train)) {
                            found.add(train);
                        }
                    }
                }
            }
        }
        return found;
    }

    // Trains on the line, counted at the start of the tick.
    int onLine(String line) {
        return this.lineCounts.getInt(line.toLowerCase(Locale.ROOT));
    }
}
