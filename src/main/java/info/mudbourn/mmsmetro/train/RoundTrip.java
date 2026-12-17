package info.mudbourn.mmsmetro.train;

import info.mudbourn.mmsmetro.path.PathKey;
import info.mudbourn.mmsmetro.path.PathReverse;
import info.mudbourn.mmsmetro.path.PathStation;
import info.mudbourn.mmsmetro.path.RailPath;
import java.util.ArrayList;
import java.util.List;

// The runs a train makes from a point on the line, and the ones among them it then repeats for good.
record RoundTrip(List<Leg> legs, List<Leg> cycle) {

    // How far past a terminus a train may have stopped and still turn around there.
    private static final double STOP_SLACK = 1.0e-3;

    // One run to the next turn-around, and the path the train continues on from there.
    record Leg(RailPath path, double from, double to, PathKey next) {

        // The named stations on the run other than the one it starts from.
        List<PathStation> stops() {
            List<PathStation> stops = Circulation.stopsAhead(this.path, this.from, terminal());
            stops.removeIf(stop -> stop.arc() > this.to + STOP_SLACK);
            return stops;
        }

        // The station at or behind the start of the run, or an empty name.
        private String terminal() {
            String name = "";
            for (PathStation station : this.path.stations()) {
                if (station.arc() <= this.from + STOP_SLACK) {
                    name = station.name();
                }
            }
            return name;
        }

        int spots() {
            int count = 1;
            for (PathStation stop : stops()) {
                if (!stop.terminus()) {
                    count++;
                }
            }
            return count;
        }

        double length() {
            return this.to - this.from;
        }

        // True when the run links two stations instead of only bringing a train to its first one.
        boolean servesLine() {
            return stops().size() >= (terminal().isEmpty() ? 2 : 1);
        }
    }

    // Follows the baked turn-arounds from an arc until a path repeats.
    static RoundTrip from(MetroState state, RailPath path, double arc, int cars) {
        List<Leg> legs = new ArrayList<>();
        RailPath walk = path;
        double from = arc;
        while (walk != null) {
            Leg leg = legFrom(walk, from);
            legs.add(leg);
            for (int i = 0; i < legs.size(); i++) {
                if (legs.get(i).path().key().equals(leg.next())) {
                    return new RoundTrip(legs, legs.subList(i, legs.size()));
                }
            }
            walk = leg.next() == null ? null : state.bakedPath(leg.next());
            from = walk == null ? 0.0 : Math.min((cars - 1) * Consist.CAR_SPACING, walk.length());
        }
        return new RoundTrip(legs, legs);
    }

    private static Leg legFrom(RailPath path, double from) {
        PathStation terminus = null;
        for (PathStation station : path.stations()) {
            if (station.terminus()
                && station.arc() >= from - STOP_SLACK
                && (terminus == null || station.arc() < terminus.arc())) {
                terminus = station;
            }
        }
        if (terminus == null && path.isLoop()) {
            return new Leg(path, path.loopStartArc(), path.length(), path.key());
        }
        double to = terminus == null ? path.length() : terminus.arc();
        PathReverse turn = path.reverseAt(to);
        return new Leg(path, from, to, turn == null ? null : turn.key());
    }

    // The first run that links two stations, else the first run.
    Leg outward() {
        for (Leg leg : this.legs) {
            if (leg.servesLine()) {
                return leg;
            }
        }
        return this.legs.get(0);
    }

    // Trains legacy circulation would run for the direction the first trains leave in.
    int directionTrains() {
        Leg outward = outward();
        for (Leg leg : this.cycle) {
            if (leg.next() != null && leg.next().equals(outward.next())) {
                return trainsFor(leg.spots());
            }
        }
        return trainsFor(outward.spots());
    }

    // Trains legacy circulation would run on the whole line.
    int lineTrains() {
        int spots = 0;
        for (Leg leg : this.cycle) {
            spots += leg.spots();
        }
        return trainsFor(spots);
    }

    private static int trainsFor(int spots) {
        return Math.clamp((spots + Circulation.SPACING_STOPS - 1) / Circulation.SPACING_STOPS, 1, Dispatcher.MAX_TRAINS);
    }

    // Blocks of track a train covers before it repeats itself.
    double length() {
        double length = 0.0;
        for (Leg leg : this.cycle) {
            length += leg.length();
        }
        return length;
    }

    // True when both end up repeating the same runs.
    boolean sharesLine(RoundTrip other) {
        for (Leg leg : other.cycle) {
            if (repeats(leg.path().key())) {
                return true;
            }
        }
        return false;
    }

    // True when the train runs on this line or is on its way onto it.
    boolean carries(MetroState state, Consist train) {
        return repeats(train.path().key())
            || sharesLine(from(state, train.path(), train.headArc(), train.carCount()));
    }

    private boolean repeats(PathKey key) {
        for (Leg leg : this.cycle) {
            if (leg.path().key().equals(key)) {
                return true;
            }
        }
        return false;
    }
}
