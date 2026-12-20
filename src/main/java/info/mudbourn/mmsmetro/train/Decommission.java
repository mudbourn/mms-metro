package info.mudbourn.mmsmetro.train;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.entity.StationBlockEntity;
import info.mudbourn.mmsmetro.path.PathStation;
import info.mudbourn.mmsmetro.path.RailPath;
import info.mudbourn.mmsmetro.station.CirculationIndex;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

public final class Decommission {

    private static final double REACH = 512.0;

    public record Status(
        boolean active,
        String text) {
    }

    record Route(
        BlockPos depot,
        double turnArc,
        String problem) {
    }

    private Decommission() {
    }

    static Route beyond(ServerLevel world, RailPath path, int terminal, double trainLength, Consist train) {
        if (path.isLoop()) {
            return blocked("the line is a loop");
        }

        List<PathStation> stations = path.stations();
        PathStation from = stations.get(terminal);
        String refusal = "";
        for (int i = terminal + 1; i < stations.size(); i++) {
            PathStation stop = stations.get(i);
            if (stop.arc() - from.arc() > REACH) {
                break;
            }

            boolean sameLine = stop.line().isEmpty()
                || from.line().isEmpty()
                || stop.line().equalsIgnoreCase(from.line());
            if (!sameLine) {
                return blocked("the next stop is on line " + stop.line());
            }

            List<BlockPos> near = CirculationIndex.near(
                world,
                stop.pos(),
                Dispatcher.RETURN_REACH
            );
            BlockPos depot = near.isEmpty() ? null : near.get(0);
            if (depot != null && train != null) {
                depot = Dispatcher.depotFor(
                    world,
                    train,
                    stop.pos()
                );
                refusal = depot == null ? Dispatcher.refusal(world, train, near.get(0)) : refusal;
            }

            if (depot != null) {
                double turn = path.stopArc(
                    stations.subList(i, stations.size()).stream()
                        .filter(PathStation::terminus)
                        .findFirst()
                        .orElse(stations.get(stations.size() - 1)),
                    trainLength
                );

                return path.turnsAt(turn)
                    ? new Route(
                        depot,
                        turn,
                        ""
                    )
                    : blocked("trains cannot turn around at the depot stop");
            }

            if (stop.terminus()) {
                break;
            }
        }

        return blocked(refusal.isEmpty() ? "no stop beside a circulation block follows it" : refusal);
    }

    public static Status status(ServerLevel world, StationBlockEntity station) {
        BlockPos pos = station.getBlockPos();
        List<BlockPos> depots = CirculationIndex.near(
            world,
            pos,
            Dispatcher.RETURN_REACH
        );
        if (!depots.isEmpty()) {
            return inactive("Depot stop: " + CirculationIndex.name(world, depots.get(0)) + " collects trains here.");
        }

        if (!station.isTerminus()) {
            return inactive("Not a decommissioning track: this stop is not a terminus.");
        }

        int every = station.getDecommissionEvery();
        if (every == 0) {
            return inactive("Not a decommissioning track: decommissioning is off.");
        }

        MetroState state = MetroState.of(world);
        double trainLength = (MmsMetro.config().trainCars() - 1) * Consist.CAR_SPACING;
        String problem = "no known route turns around here";
        for (RailPath path : state.paths()) {
            List<PathStation> stations = path.stations();
            for (int i = 0; i < stations.size(); i++) {
                if (!stations.get(i).pos().equals(pos) || !stations.get(i).terminus()) {
                    continue;
                }

                Route route = beyond(
                    world,
                    path,
                    i,
                    trainLength,
                    null
                );
                if (route.depot() != null) {
                    return active(
                        state,
                        pos,
                        every,
                        CirculationIndex.name(world, route.depot())
                    );
                }
                problem = route.problem();
            }
        }

        return inactive("Not a decommissioning track: " + problem + ".");
    }

    public static Status request(ServerLevel world, StationBlockEntity station) {
        Status status = status(world, station);
        if (!status.active()) {
            return status;
        }

        MetroState.of(world).callForDecommission(
            station.getBlockPos(),
            station.getDecommissionEvery()
        );

        return status(world, station);
    }

    private static Status active(MetroState state, BlockPos pos, int every, String depot) {
        int remaining = Math.max(1, every - state.arrivals(pos));
        String refusal = state.refusal(pos);

        return new Status(
            true,
            "Decommissioning track to " + depot + ": "
                + (remaining == 1 ? "the next train goes." : "the train after " + (remaining - 1) + " more goes.")
                + (refusal.isEmpty() ? "" : " The last one due could not: " + refusal + ".")
        );
    }

    private static Status inactive(String text) {
        return new Status(
            false,
            text
        );
    }

    private static Route blocked(String problem) {
        return new Route(
            null,
            0.0,
            problem
        );
    }
}
