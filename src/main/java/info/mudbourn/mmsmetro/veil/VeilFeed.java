package info.mudbourn.mmsmetro.veil;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.SpectralVeilBlock;
import info.mudbourn.mmsmetro.block.VeilDimension;
import info.mudbourn.mmsmetro.network.VeilNetworking;
import info.mudbourn.mmsmetro.network.VeilNetworking.ColumnData;
import info.mudbourn.mmsmetro.network.VeilNetworking.OpenVeil;
import info.mudbourn.mmsmetro.network.VeilNetworking.RequestColumns;
import info.mudbourn.mmsmetro.network.VeilNetworking.VeilOpened;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.dimension.DimensionType;

public final class VeilFeed {

    public static final int MAX_RADIUS = 32;

    private static final int RADIUS_MARGIN = 3;

    private static final int ANCHOR_REACH = 512;

    private static final int ANCHOR_GRID = 64;

    private static final int ROOF_MARGIN = 5;

    private static final int MAX_WAITING = VeilNetworking.MAX_PENDING * VeilDimension.values().length;

    private static final int MAX_UNSENT = 8;

    private static final int MAX_READING = 16;

    private static final int STARTS_PER_TICK = 8;

    private static final byte[] MISSING = new byte[0];

    private static final LinkedHashMap<UUID, Viewer> VIEWERS = new LinkedHashMap<>();

    private static int reading;

    private VeilFeed() {
    }

    private record View(
        ResourceKey<Level> source,
        int pivotX,
        int pivotZ,
        double scale,
        int offsetX,
        int offsetZ
    ) {
    }

    private record Wanted(
        VeilDimension dimension,
        ChunkPos pos
    ) {
    }

    private static final class Viewer {

        private final Map<VeilDimension, View> views = new EnumMap<>(VeilDimension.class);

        private final LinkedHashSet<Wanted> waiting = new LinkedHashSet<>();

        private int unsent;

        private boolean isReady() {
            return !this.waiting.isEmpty() && this.unsent < MAX_UNSENT;
        }
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(VeilFeed::tick);

        ServerPlayConnectionEvents.DISCONNECT.register(
            (handler, server) -> VIEWERS.remove(handler.player.getUUID())
        );

        ServerLifecycleEvents.SERVER_STOPPED.register(
            server -> {
                VIEWERS.clear();

                reading = 0;
            }
        );
    }

    public static void open(ServerPlayer player, OpenVeil payload) {
        ServerLevel source = player.level();

        ServerLevel target = source.getServer().getLevel(payload.dimension().level());

        if (target == null || !isVeil(player, payload.dimension(), payload.anchor())) {
            return;
        }

        double scale = DimensionType.getTeleportationScale(
            source.dimensionType(),
            target.dimensionType()
        );

        View view = new View(
            source.dimension(),
            middle(payload.anchor().getX()),
            middle(payload.anchor().getZ()),
            scale,
            offset(
                payload.anchor().getX(),
                scale
            ),
            offset(
                payload.anchor().getZ(),
                scale
            )
        );

        VIEWERS.computeIfAbsent(
            player.getUUID(),
            id -> new Viewer()
        ).views.put(
            payload.dimension(),
            view
        );

        ServerPlayNetworking.send(
            player,
            new VeilOpened(
                payload.dimension(),
                target.dimensionTypeRegistration().unwrapKey().orElseThrow(),
                view.pivotX,
                view.pivotZ,
                scale,
                view.offsetX,
                shift(
                    source,
                    payload
                ),
                view.offsetZ
            )
        );
    }

    public static void request(ServerPlayer player, RequestColumns payload) {
        Viewer viewer = VIEWERS.get(player.getUUID());

        if (viewer == null || !isVeil(player, payload.dimension(), payload.anchor())) {
            return;
        }

        for (long packed : payload.columns()) {
            Wanted wanted = new Wanted(
                payload.dimension(),
                ChunkPos.unpack(packed)
            );

            if (viewer.waiting.size() < MAX_WAITING && inView(player, viewer, wanted)) {
                viewer.waiting.add(wanted);
            }
        }
    }

    private static boolean isVeil(ServerPlayer player, VeilDimension dimension, BlockPos anchor) {
        if (!anchor.closerThan(player.blockPosition(), ANCHOR_REACH)) {
            return false;
        }

        LevelChunk chunk = player.level().getChunkSource().getChunkNow(
            SectionPos.blockToSectionCoord(anchor.getX()),
            SectionPos.blockToSectionCoord(anchor.getZ())
        );

        if (chunk == null) {
            return false;
        }

        BlockState state = chunk.getBlockState(anchor);

        return state.getBlock() instanceof SpectralVeilBlock
            && state.getValue(SpectralVeilBlock.DIMENSION) == dimension;
    }

    public static double scaled(double position, int pivot, double scale) {
        return pivot + (position - pivot) * scale;
    }

    private static int middle(int anchor) {
        return Math.floorDiv(anchor, ANCHOR_GRID) * ANCHOR_GRID + ANCHOR_GRID / 2;
    }

    private static int offset(int anchor, double scale) {
        int middle = middle(anchor);

        int mapped = (int) Math.floor(middle * scale);

        return SectionPos.blockToSectionCoord(mapped) - SectionPos.blockToSectionCoord(middle);
    }

    private static int shift(ServerLevel source, OpenVeil payload) {
        DimensionType type = source.dimensionType();

        int roof = type.minY() + type.logicalHeight();

        boolean isOnRoof = type.hasCeiling() && payload.anchor().getY() >= roof - ROOF_MARGIN;

        if (!isOnRoof || payload.dimension() != VeilDimension.OVERWORLD) {
            return 0;
        }

        return MmsMetro.config().veilHeight - roof;
    }

    private static boolean inView(ServerPlayer player, Viewer viewer, Wanted wanted) {
        View view = viewer.views.get(wanted.dimension);

        if (view == null || view.source != player.level().dimension()) {
            return false;
        }

        int seenX = SectionPos.blockToSectionCoord(
            scaled(
                player.getX(),
                view.pivotX,
                view.scale
            )
        );

        int seenZ = SectionPos.blockToSectionCoord(
            scaled(
                player.getZ(),
                view.pivotZ,
                view.scale
            )
        );

        int distanceX = Math.abs(seenX + view.offsetX - wanted.pos.x());

        int distanceZ = Math.abs(seenZ + view.offsetZ - wanted.pos.z());

        return Math.max(distanceX, distanceZ) <= MAX_RADIUS + RADIUS_MARGIN;
    }

    private static void tick(MinecraftServer server) {
        for (int started = 0; started < STARTS_PER_TICK && reading < MAX_READING; started++) {
            Optional<Map.Entry<UUID, Viewer>> next = VIEWERS.entrySet()
                .stream()
                .filter(entry -> entry.getValue().isReady())
                .findFirst();

            if (next.isEmpty()) {
                return;
            }

            UUID id = next.get().getKey();

            Viewer viewer = next.get().getValue();

            ServerPlayer player = server.getPlayerList().getPlayer(id);

            if (player == null) {
                VIEWERS.remove(id);

                continue;
            }

            VIEWERS.putLast(
                id,
                viewer
            );

            startRead(
                player,
                viewer
            );
        }
    }

    private static void startRead(ServerPlayer player, Viewer viewer) {
        Wanted wanted = viewer.waiting.removeFirst();

        MinecraftServer server = player.level().getServer();

        ServerLevel target = server.getLevel(wanted.dimension.level());

        if (target == null || !inView(player, viewer, wanted)) {
            return;
        }

        reading++;

        viewer.unsent++;

        read(
            target,
            wanted.pos
        ).whenCompleteAsync(
            (data, failure) -> finish(
                server,
                player.getUUID(),
                viewer,
                wanted,
                data,
                failure
            ),
            server
        );
    }

    private static void finish(
        MinecraftServer server,
        UUID id,
        Viewer viewer,
        Wanted wanted,
        byte[] data,
        Throwable failure
    ) {
        reading--;

        if (failure != null) {
            MmsMetro.LOGGER.warn(
                "Could not read {} of {} for a spectral veil",
                wanted.pos,
                wanted.dimension.level().identifier(),
                failure
            );
        }

        ServerPlayer player = server.getPlayerList().getPlayer(id);

        if (player == null || VIEWERS.get(id) != viewer) {
            return;
        }

        ServerPlayNetworking.getSender(player).sendPacket(
            new ColumnData(
                wanted.dimension,
                wanted.pos,
                data == null ? MISSING : data
            ),
            sent -> server.execute(() -> viewer.unsent--)
        );
    }

    private static CompletableFuture<byte[]> read(ServerLevel level, ChunkPos pos) {
        LevelChunk loaded = level.getChunkSource().getChunkNow(
            pos.x(),
            pos.z()
        );

        if (loaded != null) {
            VeilColumn column = VeilColumn.copyOf(
                level,
                loaded
            );

            return CompletableFuture.supplyAsync(
                column::encode,
                Util.backgroundExecutor()
            );
        }

        return level.getChunkSource().chunkMap.read(pos).thenApplyAsync(
            tag -> tag.map(
                saved -> encodeSaved(
                    level,
                    saved
                )
            ).orElse(MISSING),
            Util.backgroundExecutor()
        );
    }

    private static byte[] encodeSaved(ServerLevel level, CompoundTag tag) {
        CompoundTag context = ChunkMap.getChunkDataFixContextTag(
            level.dimension(),
            level.getChunkSource().getGenerator().getTypeNameForDataFixer()
        );

        CompoundTag upgraded = level.getChunkSource().chunkMap.upgradeChunkTag(
            tag,
            -1,
            context,
            SharedConstants.getCurrentVersion().dataVersion().version()
        );

        VeilColumn column = VeilColumn.saved(
            level,
            SerializableChunkData.parse(
                level,
                level.palettedContainerFactory(),
                upgraded
            )
        );

        return column == null ? MISSING : column.encode();
    }
}
