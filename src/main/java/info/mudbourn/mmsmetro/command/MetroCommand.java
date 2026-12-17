package info.mudbourn.mmsmetro.command;

import info.mudbourn.mmsmetro.util.MetroAlerts;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.entity.CirculationBlockEntity;
import info.mudbourn.mmsmetro.block.entity.StationBlockEntity;
import info.mudbourn.mmsmetro.block.entity.TerminusMode;
import info.mudbourn.mmsmetro.config.MetroConfig;
import info.mudbourn.mmsmetro.path.RailPath;
import info.mudbourn.mmsmetro.station.CirculationIndex;
import info.mudbourn.mmsmetro.train.Consist;
import info.mudbourn.mmsmetro.train.ConsistManager;
import info.mudbourn.mmsmetro.train.Dispatcher;
import info.mudbourn.mmsmetro.train.MetroState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

// The /metro command tree.
public final class MetroCommand {

    // How far the player's crosshair reaches when targeting a station block.
    private static final double STATION_REACH = 6.0;

    // Suggested values for the free-text exit-direction field.
    private static final java.util.List<String> EXIT_SUGGESTIONS =
        java.util.List.of("left", "right", "both");

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("metro")
            .then(Commands.literal("spawn")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .executes(context -> spawn(context.getSource(), 0))
                .then(Commands.argument("cars", IntegerArgumentType.integer(1, 32))
                    .executes(context -> spawn(context.getSource(),
                        IntegerArgumentType.getInteger(context, "cars")))))
            .then(buildCirculateTree())
            .then(Commands.literal("remove")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("all")
                    .executes(context -> removeAll(context.getSource())))
                .then(Commands.literal("nearest")
                    .executes(context -> removeNearest(context.getSource())))
                .then(Commands.literal("line")
                    .then(Commands.argument("line", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                            ConsistManager.activeLineIds(ctx.getSource().getLevel(), true), builder))
                        .executes(context -> removeLine(context.getSource(),
                            StringArgumentType.getString(context, "line"))))))
            .then(Commands.literal("rebake")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .executes(context -> rebake(context.getSource(), null))
                .then(Commands.literal("all")
                    .executes(context -> rebake(context.getSource(), null)))
                .then(Commands.argument("line", StringArgumentType.word())
                    .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                        ConsistManager.activeLineIds(ctx.getSource().getLevel(), false), builder))
                    .executes(context -> rebake(context.getSource(),
                        StringArgumentType.getString(context, "line")))))
            .then(Commands.literal("list")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .executes(context -> list(context.getSource(), false))
                .then(Commands.literal("stuck")
                    .executes(context -> list(context.getSource(), true))))
            .then(Commands.literal("config")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .executes(context -> showConfig(context.getSource()))
                .then(Commands.argument("key", StringArgumentType.word())
                    .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(MetroConfig.KEYS, builder))
                    .then(Commands.argument("value", StringArgumentType.word())
                        .executes(context -> config(context.getSource(),
                            StringArgumentType.getString(context, "key"),
                            StringArgumentType.getString(context, "value"))))))
            .then(buildStationTree()));
    }

    // The /metro circulate ... subtree: from a named circulation block for its owner, or legacy seeding at the stations of a line for gamemasters.
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> buildCirculateTree() {
        return Commands.literal("circulate")
            .then(Commands.literal("block")
                .then(Commands.argument("name", StringArgumentType.string())
                    .suggests((ctx, builder) -> suggestDepots(ctx.getSource(), builder))
                    .executes(context -> circulateBlock(context.getSource(),
                        StringArgumentType.getString(context, "name"),
                        Dispatcher.AUTOMATIC,
                        false))
                    .then(Commands.literal("free")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .executes(context -> circulateBlock(context.getSource(),
                            StringArgumentType.getString(context, "name"),
                            Dispatcher.AUTOMATIC,
                            true)))
                    .then(Commands.argument("trains", IntegerArgumentType.integer(0, Dispatcher.MAX_TRAINS))
                        .executes(context -> circulateBlock(context.getSource(),
                            StringArgumentType.getString(context, "name"),
                            IntegerArgumentType.getInteger(context, "trains"),
                            false))
                        .then(Commands.literal("free")
                            .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                            .executes(context -> circulateBlock(context.getSource(),
                                StringArgumentType.getString(context, "name"),
                                IntegerArgumentType.getInteger(context, "trains"),
                                true))))))
            .then(Commands.literal("legacy")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.argument("line", StringArgumentType.word())
                    .suggests((ctx, builder) -> suggestLineIds(ctx.getSource(), builder))
                    .executes(context -> circulate(context.getSource(),
                        StringArgumentType.getString(context, "line"),
                        0))
                    .then(Commands.argument("trains", IntegerArgumentType.integer(1, 64))
                        .executes(context -> circulate(context.getSource(),
                            StringArgumentType.getString(context, "line"),
                            IntegerArgumentType.getInteger(context, "trains"))))));
    }

    // The /metro station ... subtree, editing the block the player looks at; text fields take the rest of the line so names may contain spaces.
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> buildStationTree() {
        return Commands.literal("station")
            .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
            .executes(context -> stationInfo(context.getSource()))
            .then(Commands.literal("info")
                .executes(context -> stationInfo(context.getSource())))
            .then(stringField("name", StationBlockEntity::setStationName))
            .then(stringField("line", StationBlockEntity::setLineName))
            .then(stringField("direction", StationBlockEntity::setLineDirection))
            .then(stringField("next", StationBlockEntity::setNextStation))
            .then(stringField("transfer", StationBlockEntity::setTransferLine))
            .then(Commands.literal("exit")
                .then(Commands.argument("value", StringArgumentType.greedyString())
                    .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(EXIT_SUGGESTIONS, builder))
                    .executes(context -> applyStation(context.getSource(), station ->
                        station.setExitDirection(StringArgumentType.getString(context, "value")),
                        "exit"))))
            .then(Commands.literal("dwell")
                .then(Commands.argument("ticks", IntegerArgumentType.integer(0, 24000))
                    .executes(context -> applyStation(context.getSource(), station ->
                        station.setDwellTicks(IntegerArgumentType.getInteger(context, "ticks")),
                        "dwell"))))
            .then(buildTerminusTree())
            .then(Commands.literal("hub")
                .then(Commands.argument("value", BoolArgumentType.bool())
                    .executes(context -> applyStation(context.getSource(), station ->
                        station.setHub(BoolArgumentType.getBool(context, "value")),
                        "hub"))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> buildTerminusTree() {
        com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> tree = Commands.literal("terminus")
            .then(Commands.literal("no")
                .executes(context -> applyStation(
                    context.getSource(),
                    station -> station.setTerminus(TerminusMode.NONE, station.getTurnedHeading()),
                    "terminus")))
            .then(Commands.literal("turnback")
                .executes(context -> applyStation(
                    context.getSource(),
                    station -> station.setTerminus(TerminusMode.TURNBACK, station.getTurnedHeading()),
                    "terminus")));
        for (Direction heading : Direction.Plane.HORIZONTAL) {
            tree.then(Commands.literal(heading.getName() + "bound")
                .executes(context -> turnHeading(context.getSource(), heading)));
        }
        return tree;
    }

    private static int turnHeading(CommandSourceStack source, Direction heading) {
        StationBlockEntity station = targetedStation(source);
        if (station != null && !ConsistManager.headingsAt(source.getLevel(), station.getBlockPos()).contains(heading)) {
            source.sendFailure(MetroAlerts.line(
                MetroAlerts.Tag.ERROR,
                "No train runs " + heading.getName() + "bound on this station's rail."));
            return 0;
        }
        return applyStation(
            source,
            target -> target.setTerminus(TerminusMode.ONE_WAY, heading),
            "terminus");
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> stringField(
            String name, java.util.function.BiConsumer<StationBlockEntity, String> setter) {
        return Commands.literal(name)
            .then(Commands.argument("value", StringArgumentType.greedyString())
                .executes(context -> applyStation(context.getSource(), station ->
                    setter.accept(station, StringArgumentType.getString(context, "value")),
                    name)));
    }

    private static int spawn(CommandSourceStack source, int cars) {
        ServerLevel world = source.getLevel();
        BlockPos base = BlockPos.containing(source.getPosition());
        BlockPos rail = ConsistManager.findRail(world, base);
        if (rail == null) {
            source.sendFailure(MetroAlerts.line(MetroAlerts.Tag.ERROR, "No rail found under you."));
            return 0;
        }

        ServerPlayer player = source.getPlayer();
        Direction facing = player != null ? player.getDirection() : Direction.NORTH;
        int count = cars > 0 ? Math.max(2, cars) : MmsMetro.config().trainCars();
        RailPath path = ConsistManager.pathFrom(world, rail, facing);
        if (path == null) {
            source.sendFailure(MetroAlerts.line(MetroAlerts.Tag.ERROR, "Could not resolve a rail path from there."));
            return 0;
        }
        if (!ConsistManager.hasRoom(world, path, count, MmsMetro.config())) {
            source.sendFailure(MetroAlerts.line(MetroAlerts.Tag.ERROR, "Not enough room for a " + count + "-car train there."));
            return 0;
        }
        ConsistManager.spawn(world, path, count, MmsMetro.config(), true, true);

        source.sendSuccess(() -> MetroAlerts.line(MetroAlerts.Tag.TRAIN, "Spawned a " + count + "-car train."), true);
        return 1;
    }

    // Suggests the line ids that have a loaded station block, so circulate autocompletes to real lines wherever the player stands.
    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestLineIds(
            CommandSourceStack source, com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        return SharedSuggestionProvider.suggest(
            info.mudbourn.mmsmetro.station.StationIndex.lineIds(source.getLevel()), builder);
    }

    // Suggests the circulation blocks the source may command, quoting names that need it.
    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestDepots(
            CommandSourceStack source, com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        String typed = builder.getRemainingLowerCase();
        String start = typed.startsWith("\"") ? typed.substring(1) : typed;
        for (String name : CirculationIndex.names(source.getLevel(), owner -> mayCommand(source, owner))) {
            if (name.toLowerCase(java.util.Locale.ROOT).startsWith(start)) {
                builder.suggest(StringArgumentType.escapeIfRequired(name));
            }
        }
        return builder.buildFuture();
    }

    // True for a gamemaster or the owner of a circulation block.
    private static boolean mayCommand(CommandSourceStack source, java.util.UUID owner) {
        ServerPlayer player = source.getPlayer();
        return Commands.LEVEL_GAMEMASTERS.check(source.permissions())
            || (player != null && player.getUUID().equals(owner));
    }

    // Starts, resizes or stops circulation from a named block, loading its chunk first without holding up the server.
    private static int circulateBlock(CommandSourceStack source, String name, int trains, boolean free) {
        ServerLevel world = source.getLevel();
        BlockPos pos = CirculationIndex.find(world, name);
        if (pos == null || !mayCommand(source, CirculationIndex.owner(world, pos))) {
            source.sendFailure(MetroAlerts.line(MetroAlerts.Tag.ERROR, "You have no circulation block named '" + name + "' here."));
            return 0;
        }
        Dispatcher.load(world, pos).thenRunAsync(() -> applyCirculation(source, pos, trains, free), world.getServer());
        return 1;
    }

    private static void applyCirculation(CommandSourceStack source, BlockPos pos, int trains, boolean free) {
        ServerLevel world = source.getLevel();
        if (!world.isLoaded(pos) || !(world.getBlockEntity(pos) instanceof CirculationBlockEntity depot)) {
            source.sendFailure(MetroAlerts.line(MetroAlerts.Tag.ERROR, "That circulation block could not be loaded."));
            return;
        }
        depot.setTarget(trains);
        if (free) {
            depot.setFree(true);
        }
        String result = depot.depotName() + switch (trains) {
            case 0 -> " releases no more trains.";
            case Dispatcher.AUTOMATIC -> " keeps as many trains running as its direction needs" + (depot.isFree() ? " for free." : ".");
            default -> " keeps " + trains + " train(s) running" + (depot.isFree() ? " for free." : ".");
        };
        source.sendSuccess(() -> MetroAlerts.line(MetroAlerts.Tag.TRAIN, GlobalPos.of(world.dimension(), pos), result), true);
    }

    private static int circulate(CommandSourceStack source, String line, int wanted) {
        int count = MmsMetro.config().trainCars();
        int trains = ConsistManager.circulate(source, line, wanted, count, MmsMetro.config());
        if (trains == 0) {
            source.sendFailure(MetroAlerts.line(MetroAlerts.Tag.ERROR, "No loaded terminal station with a stop ahead found for line '" + line + "'."));
        }
        return Math.max(0, trains);
    }

    private static int removeLine(CommandSourceStack source, String line) {
        int removed = ConsistManager.removeByLine(source.getLevel(), line);
        source.sendSuccess(() -> MetroAlerts.line(MetroAlerts.Tag.LINE, "Removed " + removed + " ownerless train(s) on line " + line + "."), true);
        return removed;
    }

    private static int removeAll(CommandSourceStack source) {
        int removed = ConsistManager.removeAll(source.getLevel());
        source.sendSuccess(() -> MetroAlerts.line(MetroAlerts.Tag.TRAIN, "Removed " + removed + " ownerless train(s)."), true);
        return removed;
    }

    private static int removeNearest(CommandSourceStack source) {
        boolean removed = ConsistManager.removeNearest(source.getLevel(), source.getPosition());
        source.sendSuccess(() -> MetroAlerts.line(MetroAlerts.Tag.TRAIN, removed ? "Removed the nearest ownerless train." : "No ownerless trains to remove."), true);
        return removed ? 1 : 0;
    }

    private static int rebake(CommandSourceStack source, String line) {
        int marked = ConsistManager.rebake(source.getLevel(), line);
        source.sendSuccess(() -> MetroAlerts.line(MetroAlerts.Tag.LINE, "Rebaked " + marked + " path(s)."), true);
        return marked;
    }

    // Seconds a train must stand held before list stuck shows it.
    private static final int STUCK_SECONDS = 30;

    // Lists the trains, or only those held for STUCK_SECONDS or more, each line clickable to teleport to the lead car.
    private static int list(CommandSourceStack source, boolean stuckOnly) {
        int shown = 0;
        for (Consist consist : ConsistManager.trains(source.getLevel())) {
            if (stuckOnly && consist.stuckSeconds() < STUCK_SECONDS) {
                continue;
            }
            BlockPos at = consist.headBlock();
            Component line = MetroAlerts.line(MetroAlerts.Tag.TRAIN, GlobalPos.of(source.getLevel().dimension(), at), consist.id().toString().substring(0, 8) + " " + consist.summary());
            source.sendSuccess(() -> line, false);
            shown++;
        }
        if (shown == 0) {
            source.sendSuccess(() -> MetroAlerts.line(MetroAlerts.Tag.TRAIN, stuckOnly ? "No stuck trains." : "No trains."), false);
        }
        return shown;
    }

    private static int showConfig(CommandSourceStack source) {
        source.sendSuccess(() -> MetroAlerts.line(MetroAlerts.Tag.CONFIG, "Metro config: " + MmsMetro.config().describe()), false);
        return 1;
    }

    private static int config(CommandSourceStack source, String key, String value) {
        if (!MmsMetro.config().set(key, value)) {
            source.sendFailure(MetroAlerts.line(MetroAlerts.Tag.ERROR, "Unknown config key or bad value: " + key + " = " + value + "."));
            return 0;
        }
        source.sendSuccess(() -> MetroAlerts.line(MetroAlerts.Tag.CONFIG, "Set " + key + " = " + value + "."), true);
        return 1;
    }

    // Resolves the station the player is looking at and hands it to an editor, reporting success or why no station could be found.
    private static int applyStation(CommandSourceStack source,
                                    java.util.function.Consumer<StationBlockEntity> editor, String field) {
        StationBlockEntity station = targetedStation(source);
        if (station == null) {
            source.sendFailure(MetroAlerts.line(MetroAlerts.Tag.ERROR, "Look at a station block to edit it."));
            return 0;
        }
        editor.accept(station);
        MetroState.markPathsDirty(source.getLevel(), station.getBlockPos());
        source.sendSuccess(() -> MetroAlerts.line(MetroAlerts.Tag.STATION, GlobalPos.of(source.getLevel().dimension(), station.getBlockPos()), "Updated " + field + "."), false);
        return 1;
    }

    private static int stationInfo(CommandSourceStack source) {
        StationBlockEntity s = targetedStation(source);
        if (s == null) {
            source.sendFailure(MetroAlerts.line(MetroAlerts.Tag.ERROR, "Look at a station block to inspect it."));
            return 0;
        }
        String info = "name=" + s.getStationName()
            + ", line=" + s.getLineName()
            + ", direction=" + s.getLineDirection()
            + ", next=" + s.getNextStation()
            + ", exit=" + s.getExitDirection()
            + ", dwell=" + s.getDwellTicks()
            + ", terminus=" + terminusInfo(s)
            + ", hub=" + s.isHub()
            + ", transfer=" + s.getTransferLine();
        source.sendSuccess(() -> MetroAlerts.line(MetroAlerts.Tag.STATION, GlobalPos.of(source.getLevel().dimension(), s.getBlockPos()), info), false);
        return 1;
    }

    private static String terminusInfo(StationBlockEntity station) {
        return station.getTerminusMode() == TerminusMode.ONE_WAY
            ? station.getTurnedHeading().getName() + "bound"
            : station.getTerminusMode().label();
    }

    private static StationBlockEntity targetedStation(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return null;
        }
        HitResult hit = player.pick(STATION_REACH, 1.0f, false);
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockEntity be = player.level().getBlockEntity(block.getBlockPos());
        return be instanceof StationBlockEntity station ? station : null;
    }
}
