package info.mudbourn.mmsmetro.network;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.JunctionBlock;
import info.mudbourn.mmsmetro.block.SpeedBumpBlock;
import info.mudbourn.mmsmetro.block.entity.CirculationBlockEntity;
import info.mudbourn.mmsmetro.block.entity.JunctionBlockEntity;
import info.mudbourn.mmsmetro.block.entity.JunctionType;
import info.mudbourn.mmsmetro.block.entity.SpeedBumpBlockEntity;
import info.mudbourn.mmsmetro.block.entity.StationBlockEntity;
import info.mudbourn.mmsmetro.block.entity.TerminusMode;
import info.mudbourn.mmsmetro.path.RailPath;
import info.mudbourn.mmsmetro.station.CirculationIndex;
import info.mudbourn.mmsmetro.train.ConsistManager;
import info.mudbourn.mmsmetro.train.Decommission;
import info.mudbourn.mmsmetro.train.Dispatcher;
import info.mudbourn.mmsmetro.train.MetroState;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.List;

// The station and speed-bump editor packets: the server opens an editor, the client sends back edited values, and the server validates and applies them to the block the player looks at.
public final class MetroNetworking {

    // Squared reach a player must be within to edit a block, so a spoofed packet cannot reach across the world (a little past normal reach).
    private static final double EDIT_REACH_SQ = 8.0 * 8.0;

    private static final StreamCodec<ByteBuf, List<Direction>> HEADINGS_CODEC =
        Direction.STREAM_CODEC.apply(ByteBufCodecs.list(4));

    private MetroNetworking() {
    }

    public record OpenStationScreen(
        BlockPos pos,
        String name,
        String line,
        String color,
        String direction,
        String next,
        String exit,
        String transfer,
        boolean hub,
        TerminusMode terminus,
        Direction turnedHeading,
        List<Direction> headings,
        int dwell,
        int decommissionEvery,
        String decommissionStatus) implements CustomPacketPayload {

        public static final Type<OpenStationScreen> ID =
            new Type<>(Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "open_station"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenStationScreen> CODEC = StreamCodec.ofMember(
            (v, buf) -> {
                buf.writeBlockPos(v.pos);
                buf.writeUtf(v.name);
                buf.writeUtf(v.line);
                buf.writeUtf(v.color);
                buf.writeUtf(v.direction);
                buf.writeUtf(v.next);
                buf.writeUtf(v.exit);
                buf.writeUtf(v.transfer);
                buf.writeBoolean(v.hub);
                buf.writeEnum(v.terminus);
                buf.writeEnum(v.turnedHeading);
                HEADINGS_CODEC.encode(buf, v.headings);
                buf.writeVarInt(v.dwell);
                buf.writeVarInt(v.decommissionEvery);
                buf.writeUtf(v.decommissionStatus);
            },
            buf -> new OpenStationScreen(
                buf.readBlockPos(),
                buf.readUtf(),
                buf.readUtf(),
                buf.readUtf(),
                buf.readUtf(),
                buf.readUtf(),
                buf.readUtf(),
                buf.readUtf(),
                buf.readBoolean(),
                buf.readEnum(TerminusMode.class),
                buf.readEnum(Direction.class),
                HEADINGS_CODEC.decode(buf),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readUtf()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record StationEdit(
        BlockPos pos,
        String name,
        String line,
        String color,
        String direction,
        String next,
        String exit,
        String transfer,
        boolean hub,
        TerminusMode terminus,
        Direction turnedHeading,
        int dwell,
        int decommissionEvery) implements CustomPacketPayload {

        public static final Type<StationEdit> ID =
            new Type<>(Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "station_edit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StationEdit> CODEC = StreamCodec.ofMember(
            (v, buf) -> {
                buf.writeBlockPos(v.pos);
                buf.writeUtf(v.name);
                buf.writeUtf(v.line);
                buf.writeUtf(v.color);
                buf.writeUtf(v.direction);
                buf.writeUtf(v.next);
                buf.writeUtf(v.exit);
                buf.writeUtf(v.transfer);
                buf.writeBoolean(v.hub);
                buf.writeEnum(v.terminus);
                buf.writeEnum(v.turnedHeading);
                buf.writeVarInt(v.dwell);
                buf.writeVarInt(v.decommissionEvery);
            },
            buf -> new StationEdit(
                buf.readBlockPos(),
                buf.readUtf(),
                buf.readUtf(),
                buf.readUtf(),
                buf.readUtf(),
                buf.readUtf(),
                buf.readUtf(),
                buf.readUtf(),
                buf.readBoolean(),
                buf.readEnum(TerminusMode.class),
                buf.readEnum(Direction.class),
                buf.readVarInt(),
                buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    // Server->client: open the speed-bump editor, with the tether keys of every stop reachable from this bump for the dropdown.
    public record OpenBumpScreen(BlockPos pos, String stationKey,
                                 java.util.List<String> stationKeys) implements CustomPacketPayload {
        public static final Type<OpenBumpScreen> ID =
            new Type<>(Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "open_bump"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenBumpScreen> CODEC = StreamCodec.ofMember(
            (v, buf) -> {
                buf.writeBlockPos(v.pos);
                buf.writeUtf(v.stationKey);
                buf.writeVarInt(v.stationKeys.size());
                for (String key : v.stationKeys) {
                    buf.writeUtf(key);
                }
            },
            buf -> {
                BlockPos pos = buf.readBlockPos();
                String stationKey = buf.readUtf();
                int count = buf.readVarInt();
                java.util.List<String> keys = new java.util.ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    keys.add(buf.readUtf());
                }
                return new OpenBumpScreen(pos, stationKey, keys);
            });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    // Client->server: apply the edited speed-bump values.
    public record BumpEdit(BlockPos pos, String stationKey) implements CustomPacketPayload {
        public static final Type<BumpEdit> ID =
            new Type<>(Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "bump_edit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, BumpEdit> CODEC = StreamCodec.ofMember(
            (v, buf) -> {
                buf.writeBlockPos(v.pos);
                buf.writeUtf(v.stationKey);
            },
            buf -> new BumpEdit(buf.readBlockPos(), buf.readUtf()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record OpenJunctionScreen(
        BlockPos pos,
        JunctionType rail,
        Direction direction,
        int yieldingHeadings
    ) implements CustomPacketPayload {
        public static final Type<OpenJunctionScreen> ID =
            new Type<>(Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "open_junction"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenJunctionScreen> CODEC = StreamCodec.ofMember(
            (v, buf) -> {
                buf.writeBlockPos(v.pos);
                buf.writeEnum(v.rail);
                buf.writeEnum(v.direction);
                buf.writeVarInt(v.yieldingHeadings);
            },
            buf -> new OpenJunctionScreen(
                buf.readBlockPos(),
                buf.readEnum(JunctionType.class),
                buf.readEnum(Direction.class),
                buf.readVarInt()
            )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record JunctionEdit(
        BlockPos pos,
        JunctionType rail,
        Direction direction,
        int yieldingHeadings
    ) implements CustomPacketPayload {
        public static final Type<JunctionEdit> ID =
            new Type<>(Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "junction_edit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, JunctionEdit> CODEC = StreamCodec.ofMember(
            (v, buf) -> {
                buf.writeBlockPos(v.pos);
                buf.writeEnum(v.rail);
                buf.writeEnum(v.direction);
                buf.writeVarInt(v.yieldingHeadings);
            },
            buf -> new JunctionEdit(
                buf.readBlockPos(),
                buf.readEnum(JunctionType.class),
                buf.readEnum(Direction.class),
                buf.readVarInt()
            )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    // Server->client: open the circulation block settings.
    public record OpenCirculationScreen(BlockPos pos, String name, int target, boolean free, boolean operator, int running,
                                        int automatic, Component report) implements CustomPacketPayload {
        public static final Type<OpenCirculationScreen> ID =
            new Type<>(Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "open_circulation"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenCirculationScreen> CODEC = StreamCodec.ofMember(
            (v, buf) -> {
                buf.writeBlockPos(v.pos);
                buf.writeUtf(v.name);
                buf.writeVarInt(v.target);
                buf.writeBoolean(v.free);
                buf.writeBoolean(v.operator);
                buf.writeVarInt(v.running);
                buf.writeVarInt(v.automatic);
                ComponentSerialization.STREAM_CODEC.encode(buf, v.report);
            },
            buf -> new OpenCirculationScreen(
                buf.readBlockPos(),
                buf.readUtf(),
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readVarInt(),
                ComponentSerialization.STREAM_CODEC.decode(buf)
            ));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    // Client->server: apply the edited circulation block settings.
    public record CirculationEdit(BlockPos pos, String name, int target, boolean free) implements CustomPacketPayload {
        public static final Type<CirculationEdit> ID =
            new Type<>(Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "circulation_edit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CirculationEdit> CODEC = StreamCodec.ofMember(
            (v, buf) -> {
                buf.writeBlockPos(v.pos);
                buf.writeUtf(v.name);
                buf.writeVarInt(v.target);
                buf.writeBoolean(v.free);
            },
            buf -> new CirculationEdit(
                buf.readBlockPos(),
                buf.readUtf(),
                buf.readVarInt(),
                buf.readBoolean()
            ));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    // Client->server: a train near the player looks broken and should respawn its cars.
    public record RedrawTrain(java.util.UUID consistId) implements CustomPacketPayload {
        public static final Type<RedrawTrain> ID =
            new Type<>(Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "redraw_train"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RedrawTrain> CODEC = StreamCodec.ofMember(
            (v, buf) -> buf.writeUUID(v.consistId),
            buf -> new RedrawTrain(buf.readUUID()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    // Registers every payload type (both sides must agree) and the server-side receivers that apply edits; called from the common initializer.
    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(OpenStationScreen.ID, OpenStationScreen.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(StationEdit.ID, StationEdit.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenBumpScreen.ID, OpenBumpScreen.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(BumpEdit.ID, BumpEdit.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenJunctionScreen.ID, OpenJunctionScreen.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(JunctionEdit.ID, JunctionEdit.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RedrawTrain.ID, RedrawTrain.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenCirculationScreen.ID, OpenCirculationScreen.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(CirculationEdit.ID, CirculationEdit.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(StationEdit.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            player.level().getServer().execute(() -> applyStation(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(BumpEdit.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            player.level().getServer().execute(() -> applyBump(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(CirculationEdit.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            player.level().getServer().execute(() -> applyCirculation(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(JunctionEdit.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            player.level().getServer().execute(() -> applyJunction(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(RedrawTrain.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            player.level().getServer().execute(() ->
                ConsistManager.redraw(player.level(), payload.consistId(), player.position()));
        });
    }

    public static void openStation(ServerPlayer player, BlockPos pos, StationBlockEntity station) {
        ServerPlayNetworking.send(player, new OpenStationScreen(
            pos,
            station.getStationName(),
            station.getLineName(),
            station.getLineColor(),
            station.getLineDirection(),
            station.getNextStation(),
            station.getExitDirection(),
            station.getTransferLine(),
            station.isHub(),
            station.getTerminusMode(),
            station.getTurnedHeading(),
            ConsistManager.headingsAt(player.level(), pos),
            station.getDwellTicks(),
            station.getDecommissionEvery(),
            Decommission.status(player.level(), station).text()));
    }

    // Sends the speed-bump editor to a player looking at a bump block, with the reachable stops' tether keys for the dropdown.
    public static void openBump(ServerPlayer player, BlockPos pos, String stationKey) {
        ServerPlayNetworking.send(player, new OpenBumpScreen(pos, stationKey,
            discoverStationKeys(player.level(), pos)));
    }

    // Tether keys the editor offers for a bump: the stops within DISCOVER_RADIUS blocks of it, found by walking the line from the nearest rail in each heading, so a network of hundreds of stops still lists only the handful near this bump.
    private static final double DISCOVER_RADIUS_SQ = 128.0 * 128.0;

    private static java.util.List<String> discoverStationKeys(ServerLevel world, BlockPos bumpPos) {
        BlockPos rail = nearestRail(world, bumpPos);
        if (rail == null) {
            return java.util.List.of();
        }
        java.util.TreeSet<String> keys = new java.util.TreeSet<>();
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            keys.addAll(RailPath.build(world, rail, dir, RailPath.MAX_NODES)
                .stationKeysWithin(bumpPos, DISCOVER_RADIUS_SQ));
        }
        return new java.util.ArrayList<>(keys);
    }

    // Nearest rail to a bump within its horizontal reach and a couple of blocks either way vertically, so a bump placed beside or under the track still finds its line.
    private static BlockPos nearestRail(ServerLevel world, BlockPos bumpPos) {
        int r = 4;
        BlockPos best = null;
        double bestSq = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(bumpPos.offset(-r, -2, -r), bumpPos.offset(r, 2, r))) {
            if (!net.minecraft.world.level.block.BaseRailBlock.isRail(world, pos)) {
                continue;
            }
            double sq = pos.distSqr(bumpPos);
            if (sq < bestSq) {
                bestSq = sq;
                best = pos.immutable();
            }
        }
        return best;
    }

    public static void openJunction(ServerPlayer player, BlockPos pos, JunctionBlockEntity junction) {
        JunctionBlockEntity.Look look = junction.look();

        ServerPlayNetworking.send(
            player,
            new OpenJunctionScreen(
                pos,
                look.type(),
                look.direction(),
                junction.yieldingHeadings()
            )
        );
    }

    private static void applyStation(ServerPlayer player, StationEdit edit) {
        ServerLevel world = player.level();
        if (!canEdit(player, edit.pos()) || !edit.turnedHeading().getAxis().isHorizontal()) {
            return;
        }
        if (world.getBlockEntity(edit.pos()) instanceof StationBlockEntity station) {
            station.setStationName(edit.name());
            station.setLineName(edit.line());
            station.setLineColor(edit.color());
            station.setLineDirection(edit.direction());
            station.setNextStation(edit.next());
            station.setExitDirection(edit.exit());
            station.setTransferLine(edit.transfer());
            station.setHub(edit.hub());
            station.setTerminus(edit.terminus(), edit.turnedHeading());
            station.setDwellTicks(Math.max(0, edit.dwell()));
            station.setDecommissionEvery(edit.decommissionEvery());
            MetroState.markPathsDirty(world, edit.pos());
        }
    }

    private static void applyBump(ServerPlayer player, BumpEdit edit) {
        ServerLevel world = player.level();
        if (!canEdit(player, edit.pos())) {
            return;
        }
        if (world.getBlockState(edit.pos()).getBlock() instanceof SpeedBumpBlock
            && world.getBlockEntity(edit.pos()) instanceof SpeedBumpBlockEntity bump) {
            bump.setStationKey(edit.stationKey());
            MetroState.markPathsDirty(world, edit.pos());
        }
    }

    private static void applyJunction(ServerPlayer player, JunctionEdit edit) {
        ServerLevel world = player.level();
        if (!canEdit(player, edit.pos()) || !edit.direction().getAxis().isHorizontal()) {
            return;
        }
        if (world.getBlockState(edit.pos()).getBlock() instanceof JunctionBlock
            && world.getBlockEntity(edit.pos()) instanceof JunctionBlockEntity junction) {
            junction.configure(
                edit.rail(),
                edit.direction(),
                edit.yieldingHeadings()
            );

            MetroState.markPathsDirty(
                world,
                edit.pos()
            );
        }
    }

    // Guards an incoming edit: the target must be within reach, so a client can only edit a block it could actually right-click.
    static boolean canEdit(ServerPlayer player, BlockPos pos) {
        return canOperate(player) && canReach(player, pos);
    }

    private static boolean canReach(ServerPlayer player, BlockPos pos) {
        return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= EDIT_REACH_SQ;
    }

    // Opens a circulation block's settings on a client.
    public static void openCirculation(ServerPlayer player, CirculationBlockEntity depot) {
        ServerPlayNetworking.send(player, new OpenCirculationScreen(
            depot.getBlockPos(),
            depot.depotName(),
            depot.target(),
            depot.isFree(),
            canOperate(player),
            Dispatcher.running(player.level(), depot.getBlockPos()),
            Dispatcher.automaticTrains(player.level(), depot.getBlockPos()),
            depot.report().text()
        ));
    }

    // Applies circulation block settings from its owner or an operator, refusing a name another block has.
    private static void applyCirculation(ServerPlayer player, CirculationEdit edit) {
        ServerLevel world = player.level();
        if (!canReach(player, edit.pos())
            || !(world.getBlockEntity(edit.pos()) instanceof CirculationBlockEntity depot)
            || !depot.mayUse(player)) {
            return;
        }
        String name = edit.name().strip();
        if (name.length() > CirculationIndex.MAX_NAME || !CirculationIndex.isFree(world, name, edit.pos())) {
            player.sendOverlayMessage(Component.translatable("message.mms_metro.depot_name_taken", name));
            return;
        }
        depot.setDepotName(name);
        depot.setTarget(Math.clamp(edit.target(), Dispatcher.AUTOMATIC, Dispatcher.MAX_TRAINS));
        if (canOperate(player)) {
            depot.setFree(edit.free());
        }
    }

    // True when a player may edit the metro markers: the gamemaster permission the /metro command also requires.
    public static boolean canOperate(Player player) {
        return Commands.LEVEL_GAMEMASTERS.check(player.permissions());
    }
}
