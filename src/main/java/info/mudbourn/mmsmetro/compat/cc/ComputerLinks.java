package info.mudbourn.mmsmetro.compat.cc;

import com.mojang.serialization.Codec;
import dan200.computercraft.shared.computer.blocks.ComputerBlockEntity;
import dan200.computercraft.shared.computer.core.ServerComputer;
import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.util.MetroAlerts;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

final class ComputerLinks extends SavedData {

    private static final Codec<ComputerLinks> CODEC = CompoundTag.CODEC.xmap(
        ComputerLinks::fromNbt,
        ComputerLinks::toNbt
    );

    private static final SavedDataType<ComputerLinks> TYPE = new SavedDataType<>(
        Identifier.withDefaultNamespace("mms_metro_computers"),
        ComputerLinks::new,
        CODEC,
        DataFixTypes.SAVED_DATA_COMMAND_STORAGE
    );

    private static final int CHECK_TICKS = 100;

    private static final int SILENT_TICKS = 600;

    private static final int MAX_DOUBLINGS = 5;

    private static final int ALERT_RESTARTS = 3;

    private static final long LAG_NANOS = 100_000_000L;

    private final Map<BlockPos, Link> links = new HashMap<>();

    private static final class Link {

        private final int computer;

        private final GlobalPos station;

        private final @Nullable String channel;

        private int silent;

        private int restarts;

        private boolean answering;

        private boolean turnedOn;

        private @Nullable UUID instance;

        private int lostRestarts;

        private long lastLost;

        private Link(int computer, GlobalPos station, @Nullable String channel) {
            this.computer = computer;
            this.station = station;
            this.channel = channel;
        }

        private void heard() {
            this.silent = 0;
            this.restarts = 0;
            this.answering = true;
            this.turnedOn = false;
        }

        private void startOver(@Nullable UUID instance) {
            this.silent = 0;
            this.restarts = 0;
            this.answering = false;
            this.turnedOn = false;
            this.instance = instance;
        }
    }

    private static ComputerLinks of(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(TYPE);
    }

    static void checkIn(
        ServerLevel world,
        BlockPos pos,
        int computer,
        @Nullable GlobalPos station,
        @Nullable String channel
    ) {
        ComputerLinks data = of(world);

        Link link = data.links.get(pos);

        boolean known = link != null && link.computer == computer;

        if (station != null && !(known && link.station.equals(station) && Objects.equals(link.channel, channel))) {
            LevelChunk chunk = loadedChunk(world, pos);

            if (chunk == null || !isComputer(chunk, pos, computer) || isStationGone(world, station)) {
                return;
            }

            link = new Link(
                computer,
                station,
                channel
            );

            data.links.put(pos.immutable(), link);

            data.setDirty();
        } else if (!known) {
            return;
        }

        link.heard();
    }

    static boolean signalLost(ServerLevel world, BlockPos receiver, String channel) {
        boolean known = false;

        for (ServerLevel level : world.getServer().getAllLevels()) {
            for (Map.Entry<BlockPos, Link> entry : of(level).links.entrySet()) {
                if (channel.equals(entry.getValue().channel)) {
                    known = true;

                    recoverSignal(
                        level,
                        entry.getKey(),
                        entry.getValue(),
                        world,
                        receiver
                    );
                }
            }
        }

        return known;
    }

    private static void recoverSignal(
        ServerLevel world,
        BlockPos pos,
        Link link,
        ServerLevel receiverWorld,
        BlockPos receiver
    ) {
        if (isLagging(world) || !link.answering || link.silent > CHECK_TICKS || !isTicking(world, pos)) {
            return;
        }

        long now = world.getGameTime();

        long since = now - link.lastLost;

        if (link.lostRestarts > 0 && since < waitTicks(link.lostRestarts)) {
            return;
        }

        if (since >= 2L * waitTicks(link.lostRestarts)) {
            link.lostRestarts = 0;
        }

        boolean sender = link.lostRestarts % 2 == 0;

        boolean restarted = restart(
            sender ? world : receiverWorld,
            sender ? pos : receiver,
            "no signal on channel " + link.channel
        );

        if (!restarted) {
            return;
        }

        link.lostRestarts++;

        link.lastLost = now;

        if (sender) {
            link.answering = false;
        }

        if (link.lostRestarts == ALERT_RESTARTS) {
            MetroAlerts.toOperators(
                world.getServer(),
                MetroAlerts.Tag.COMPUTER,
                GlobalPos.of(receiverWorld.dimension(), receiver),
                "Still no signal on channel " + link.channel + " after " + ALERT_RESTARTS + " restarts, its sender is at " + MetroAlerts.at(pos) + ". Retrying less often"
            );
        }
    }

    static void tick(ServerLevel world) {
        if (world.getGameTime() % CHECK_TICKS != 0) {
            return;
        }

        ComputerLinks data = of(world);

        boolean lagging = isLagging(world);

        boolean dropped = data.links.entrySet().removeIf(entry -> !keepRunning(
            world,
            entry.getKey(),
            entry.getValue(),
            lagging
        ));

        if (dropped) {
            data.setDirty();
        }
    }

    private static boolean keepRunning(
        ServerLevel world,
        BlockPos pos,
        Link link,
        boolean lagging
    ) {
        if (isStationGone(world, link.station)) {
            return false;
        }

        LevelChunk chunk = loadedChunk(world, pos);

        if (chunk == null || !isTicking(world, pos)) {
            link.startOver(null);
            return true;
        }

        if (!isComputer(chunk, pos, link.computer)) {
            return false;
        }

        if (lagging) {
            return true;
        }

        ServerComputer computer = ((ComputerBlockEntity) chunk.getBlockEntity(pos)).createServerComputer();

        if (!computer.getInstanceUUID().equals(link.instance)) {
            link.startOver(computer.getInstanceUUID());
        }

        boolean off = !computer.isOn();

        if (off && !link.turnedOn) {
            computer.turnOn();

            link.silent = 0;

            link.turnedOn = true;

            return true;
        }

        link.silent += CHECK_TICKS;

        if (link.silent <= waitTicks(link.restarts)) {
            return true;
        }

        restart(
            world,
            pos,
            off ? "it was off" : "it stopped answering"
        );

        link.silent = 0;

        link.restarts++;

        link.answering = false;

        if (link.restarts == ALERT_RESTARTS) {
            MetroAlerts.toOperators(
                world.getServer(),
                MetroAlerts.Tag.COMPUTER,
                GlobalPos.of(world.dimension(), pos),
                "#" + link.computer + " has not answered after " + ALERT_RESTARTS + " restarts, its station is at " + MetroAlerts.at(link.station.pos()) + ". Retrying less often"
            );
        }

        return true;
    }

    private static int waitTicks(int restarts) {
        return SILENT_TICKS << Math.min(restarts, MAX_DOUBLINGS);
    }

    private static boolean isLagging(ServerLevel world) {
        return world.getServer().getAverageTickTimeNanos() > LAG_NANOS;
    }

    private static boolean isTicking(ServerLevel world, BlockPos pos) {
        LevelChunk chunk = loadedChunk(world, pos);

        return chunk != null
            && chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING)
            && world.shouldTickBlocksAt(pos)
            && world.areEntitiesLoaded(ChunkPos.pack(pos));
    }

    private static boolean restart(ServerLevel world, BlockPos pos, String reason) {
        LevelChunk chunk = loadedChunk(world, pos);

        if (chunk == null || !(chunk.getBlockEntity(pos) instanceof ComputerBlockEntity block)) {
            return false;
        }

        ServerComputer computer = block.createServerComputer();

        MmsMetro.LOGGER.info(
            "[metro] Restarting computer #{} at {}: {}",
            computer.getID(),
            MetroAlerts.at(pos),
            reason
        );

        if (computer.isOn()) {
            computer.reboot();
        } else {
            computer.turnOn();
        }

        return true;
    }

    private static boolean isStationGone(ServerLevel world, GlobalPos station) {
        ServerLevel level = world.getServer().getLevel(station.dimension());
        return level == null
            || loadedChunk(level, station.pos()) != null && MetroComputerCraft.loadedStation(level, station.pos()) == null;
    }

    private static boolean isComputer(LevelChunk chunk, BlockPos pos, int id) {
        return chunk.getBlockEntity(pos) instanceof ComputerBlockEntity computer && computer.getComputerID() == id;
    }

    private static @Nullable LevelChunk loadedChunk(ServerLevel world, BlockPos pos) {
        return world.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
    }

    private CompoundTag toNbt() {
        ListTag list = new ListTag();
        for (Map.Entry<BlockPos, Link> entry : this.links.entrySet()) {
            Link link = entry.getValue();
            CompoundTag computer = new CompoundTag();
            computer.putLong("Pos", entry.getKey().asLong());
            computer.putInt("Computer", link.computer);
            computer.putLong("Station", link.station.pos().asLong());
            computer.putString("Dimension", link.station.dimension().identifier().toString());
            if (link.channel != null) {
                computer.putString("Channel", link.channel);
            }
            list.add(computer);
        }
        CompoundTag nbt = new CompoundTag();
        nbt.put("Computers", list);
        return nbt;
    }

    private static ComputerLinks fromNbt(CompoundTag nbt) {
        ComputerLinks data = new ComputerLinks();
        ListTag list = nbt.getListOrEmpty("Computers");
        for (int i = 0; i < list.size(); i++) {
            CompoundTag computer = list.getCompoundOrEmpty(i);
            GlobalPos station = GlobalPos.of(
                ResourceKey.create(Registries.DIMENSION, Identifier.parse(computer.getStringOr("Dimension", "minecraft:overworld"))),
                BlockPos.of(computer.getLongOr("Station", 0L))
            );
            Link link = new Link(
                computer.getIntOr("Computer", -1),
                station,
                computer.getString("Channel").orElse(null)
            );
            data.links.put(BlockPos.of(computer.getLongOr("Pos", 0L)), link);
        }
        return data;
    }
}
