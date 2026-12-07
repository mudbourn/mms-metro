package info.mudbourn.mmsmetro.train;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.config.MetroConfig;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import info.mudbourn.mmsmetro.path.PathKey;
import info.mudbourn.mmsmetro.path.RailPath;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

// Turns car entities saved by older versions into saved trains and discards them.
final class LegacyCars {

    private static final Map<ServerLevel, List<MetroCarEntity>> PENDING = new HashMap<>();

    // Trains created from a non-lead car.
    private static final Set<UUID> APPROXIMATE = new HashSet<>();

    private LegacyCars() {
    }

    static boolean hasPending(ServerLevel world) {
        return PENDING.containsKey(world);
    }

    static void clear() {
        PENDING.clear();
        APPROXIMATE.clear();
    }

    // Queues a saved car that loads with its chunk.
    static void onLoad(Entity entity, ServerLevel world) {
        if (entity instanceof MetroCarEntity car && !car.isView()) {
            PENDING.computeIfAbsent(world, w -> new ArrayList<>()).add(car);
        }
    }

    // Adopts the queued cars of a world into its state, then discards them.
    static void migrate(ServerLevel world, MetroState state) {
        List<MetroCarEntity> cars = PENDING.remove(world);
        if (cars == null) {
            return;
        }
        for (MetroCarEntity car : cars) {
            if (!car.isRemoved()) {
                adopt(world, state, car);
                car.discard();
            }
        }
    }

    private static void adopt(ServerLevel world, MetroState state, MetroCarEntity car) {
        Consist existing = state.train(car.getConsistId());
        if (existing != null) {
            existing.ensureCars(car.getCarIndex() + 1);
            if (car.getCarIndex() == 0 && APPROXIMATE.remove(existing.id())) {
                existing.setHeadArc(car.getArcLength());
            }
            return;
        }

        MetroConfig config = MmsMetro.config();
        RailPath path = null;
        double carArc = 0.0;
        BlockPos origin = car.getPathOrigin();
        Direction dir = car.getPathInitialDir();
        if (origin != null && dir != null) {
            path = state.pathFor(new PathKey(origin, dir));
            carArc = car.getArcLength();
        }
        if (path == null) {
            BlockPos rail = ConsistManager.findRail(world, car.blockPosition());
            if (rail == null) {
                return;
            }
            path = state.pathFor(new PathKey(rail, Direction.fromYRot(car.getPathYaw())));
            if (path == null) {
                return;
            }
            List<Double> arcs = path.arcsOnTrack(rail);
            carArc = arcs.isEmpty() ? 0.0 : arcs.get(0);
        }

        double headArc = Math.min(carArc + car.getCarIndex() * Consist.CAR_SPACING, path.length());
        Consist train = new Consist(car.getConsistId(), config, path, headArc, car.getCarIndex() + 1);
        state.addTrain(train);
        if (car.getCarIndex() != 0) {
            APPROXIMATE.add(train.id());
        }
    }
}
