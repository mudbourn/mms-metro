package info.mudbourn.mmsmetro.train;

import com.mojang.serialization.Codec;
import info.mudbourn.mmsmetro.MetroAdvancements;
import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import info.mudbourn.mmsmetro.path.PathStation;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.StatFormatter;
import net.minecraft.stats.Stats;

public final class RideMilestones {

    private static final int KILOMETER = 100000;
    private static final int STATIONS_GOAL = 10;
    private static final Identifier RIDE_ONE_CM = Identifier.fromNamespaceAndPath(
        MmsMetro.MOD_ID,
        "ride_one_cm"
    );
    private static final AttachmentType<List<String>> VISITED = AttachmentRegistry.create(
        Identifier.fromNamespaceAndPath(
            MmsMetro.MOD_ID,
            "visited_stations"
        ),
        builder -> builder
            .persistent(Codec.STRING.listOf())
            .copyOnDeath()
    );

    private RideMilestones() {}

    public static void register() {
        Registry.register(
            BuiltInRegistries.CUSTOM_STAT,
            RIDE_ONE_CM,
            RIDE_ONE_CM
        );

        Stats.CUSTOM.get(
            RIDE_ONE_CM,
            StatFormatter.DISTANCE
        );
    }

    static void rode(
        MetroCarEntity[] cars,
        double speed
    ) {
        int distance = (int) Math.round(speed * 100.0);

        if (distance <= 0) return;

        for (ServerPlayer rider : riders(cars)) {
            rider.awardStat(
                RIDE_ONE_CM,
                distance
            );

            int total = rider.getStats().getValue(Stats.CUSTOM.get(RIDE_ONE_CM));

            if (crossed(total, distance, KILOMETER)) MetroAdvancements.METRO_1KM.grant(rider);

            if (crossed(total, distance, KILOMETER * 10)) MetroAdvancements.METRO_10KM.grant(rider);

            if (crossed(total, distance, KILOMETER * 100)) MetroAdvancements.METRO_100KM.grant(rider);
        }
    }

    static void arrived(
        MetroCarEntity[] cars,
        PathStation station
    ) {
        String key = station.name().isEmpty() ? station.pos().toShortString() : station.name();

        for (ServerPlayer rider : riders(cars)) {
            List<String> visited = rider.getAttachedOrElse(
                VISITED,
                List.of()
            );

            if (visited.size() >= STATIONS_GOAL || visited.contains(key)) continue;

            List<String> updated = new ArrayList<>(visited);

            updated.add(key);

            rider.setAttached(
                VISITED,
                List.copyOf(updated)
            );

            if (updated.size() >= STATIONS_GOAL) MetroAdvancements.METRO_STATIONS.grant(rider);
        }
    }

    private static boolean crossed(
        int total,
        int distance,
        int goal
    ) {
        return total >= goal && total - distance < goal;
    }

    private static List<ServerPlayer> riders(MetroCarEntity[] cars) {
        List<ServerPlayer> riders = new ArrayList<>();

        for (MetroCarEntity car : cars) {
            if (car == null) continue;

            for (var passenger : car.getPassengers()) {
                if (passenger instanceof ServerPlayer rider) riders.add(rider);
            }
        }

        return riders;
    }
}
