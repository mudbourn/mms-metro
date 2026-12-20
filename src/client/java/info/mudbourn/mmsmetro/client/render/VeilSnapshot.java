package info.mudbourn.mmsmetro.client.render;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.VeilDimension;
import info.mudbourn.mmsmetro.network.VeilNetworking;
import info.mudbourn.mmsmetro.veil.VeilFeed;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class VeilSnapshot implements AutoCloseable {

    private static final int MAX_RADIUS = 32;

    private static final int KEPT_MARGIN = 2;

    private static final int MAX_JOBS = 4;

    private static final int MAX_DRIFT = 512;

    private static final long REQUEST_MILLIS = 10000L;

    private final VeilDimension dimension;

    private final DimensionType type;

    private final PalettedContainerFactory factory;

    private final int pivotX;

    private final int pivotZ;

    private final double scale;

    private final int offsetX;

    private final int shiftY;

    private final int offsetZ;

    private final SnapshotColumn missing;

    private final SnapshotAir air;

    private final Long2ObjectOpenHashMap<SnapshotColumn> columns = new Long2ObjectOpenHashMap<>();

    private final Long2ObjectOpenHashMap<SnapshotMesh> meshes = new Long2ObjectOpenHashMap<>();

    private final Long2LongOpenHashMap requested = new Long2LongOpenHashMap();

    private final LongOpenHashSet meshing = new LongOpenHashSet();

    private List<ChunkPos> disc = List.of();

    private int radius;

    private ChunkPos center;

    private ChunkPos origin;

    private SnapshotMesher mesher;

    private int epoch;

    VeilSnapshot(ClientLevel level, DimensionType type, VeilNetworking.VeilOpened opened) {
        this.dimension = opened.dimension();

        this.type = type;

        this.factory = level.palettedContainerFactory();

        this.pivotX = opened.pivotX();

        this.pivotZ = opened.pivotZ();

        this.scale = opened.scale();

        this.offsetX = opened.offsetX();

        this.shiftY = opened.shiftY();

        this.offsetZ = opened.offsetZ();

        this.missing = new SnapshotColumn(type);

        this.air = new SnapshotAir(
            level,
            type
        );
    }

    void tick(BlockPos anchor, Vec3 realEye, int renderDistance, SnapshotMesher current) {
        Vec3 eye = this.seen(realEye);

        ChunkPos previous = this.center;

        this.center = new ChunkPos(
            SectionPos.blockToSectionCoord(eye.x) + this.offsetX,
            SectionPos.blockToSectionCoord(eye.z) + this.offsetZ
        );

        if (!current.equals(this.mesher) || this.center.getChessboardDistance(this.origin) > MAX_DRIFT) {
            this.reset();

            this.mesher = current;

            this.origin = this.center;
        }

        SnapshotMesh under = this.meshes.get(this.center.pack());

        this.air.tick(
            eye.add(
                0.0,
                this.shiftY,
                0.0
            ),
            under == null ? null : under.biome()
        );

        int wantedRadius = Math.min(
            Math.min(renderDistance, MAX_RADIUS),
            Mth.ceil(this.air.fogEnd() / SectionPos.SECTION_SIZE) + 1
        );

        boolean resized = wantedRadius != this.radius;

        if (resized) {
            this.radius = wantedRadius;

            this.disc = disc(wantedRadius);
        }

        if (resized || !this.center.equals(previous)) {
            this.prune();
        }

        this.fill(
            anchor,
            Mth.floor(eye.y) + this.shiftY
        );
    }

    void receive(ChunkPos pos, byte[] data) {
        long key = pos.pack();

        if (!this.requested.containsKey(key)) {
            return;
        }

        if (data.length == 0) {
            this.accept(
                key,
                this.missing
            );

            return;
        }

        int started = this.epoch;

        CompletableFuture.supplyAsync(
            () -> SnapshotColumn.read(
                this.type,
                this.factory,
                data
            ),
            Util.backgroundExecutor()
        ).whenCompleteAsync(
            (column, error) -> {
                if (error != null) {
                    MmsMetro.LOGGER.warn(
                        "Could not read veil column {}",
                        pos,
                        error
                    );
                }

                if (started == this.epoch) {
                    this.accept(
                        key,
                        error == null ? column : this.missing
                    );
                }
            },
            Minecraft.getInstance()
        );
    }

    Vec3 seen(Vec3 eye) {
        return new Vec3(
            VeilFeed.scaled(
                eye.x,
                this.pivotX,
                this.scale
            ),
            eye.y,
            VeilFeed.scaled(
                eye.z,
                this.pivotZ,
                this.scale
            )
        );
    }

    List<SnapshotMesh> visible(Frustum frustum, Vec3 lag) {
        List<SnapshotMesh> visible = new ArrayList<>();

        if (this.center == null) {
            return visible;
        }

        for (ChunkPos step : this.disc) {
            SnapshotMesh mesh = this.meshes.get(this.at(step));

            if (mesh == null || mesh.isEmpty()) {
                continue;
            }

            boolean seen = frustum.isVisible(
                mesh.bounds().move(
                    lag.x - SectionPos.sectionToBlockCoord(this.offsetX),
                    -this.shiftY,
                    lag.z - SectionPos.sectionToBlockCoord(this.offsetZ)
                )
            );

            if (seen) {
                visible.add(mesh);
            }
        }

        return visible;
    }

    Vec3 drawnOrigin() {
        if (this.origin == null) {
            return Vec3.ZERO;
        }

        return new Vec3(
            SectionPos.sectionToBlockCoord(this.origin.x() - this.offsetX),
            -this.shiftY,
            SectionPos.sectionToBlockCoord(this.origin.z() - this.offsetZ)
        );
    }

    GpuBuffer writeAir(int id) {
        return this.air.write(
            id,
            Math.max(this.radius, 1) * SectionPos.SECTION_SIZE
        );
    }

    @Override
    public void close() {
        this.reset();

        this.air.close();
    }

    private void reset() {
        this.epoch++;

        this.meshes.values().forEach(SnapshotMesh::close);

        this.meshes.clear();

        this.columns.clear();

        this.requested.clear();

        this.meshing.clear();
    }

    private void accept(long key, SnapshotColumn column) {
        this.requested.remove(key);

        this.columns.put(
            key,
            column
        );
    }

    private void prune() {
        this.meshes.long2ObjectEntrySet().removeIf(
            entry -> {
                boolean far = this.isFar(
                    entry.getLongKey(),
                    this.radius + KEPT_MARGIN
                );

                if (far) {
                    entry.getValue().close();
                }

                return far;
            }
        );

        this.columns.keySet().removeIf(
            (long key) -> this.isFar(
                key,
                this.radius + KEPT_MARGIN + SnapshotRegion.REACH
            )
        );
    }

    private boolean isFar(long key, int reach) {
        ChunkPos pos = ChunkPos.unpack(key);

        int x = pos.x() - this.center.x();

        int z = pos.z() - this.center.z();

        return x * x + z * z > reach * reach + reach;
    }

    private void fill(BlockPos anchor, int eyeY) {
        long now = Util.getMillis();

        this.requested.values().removeIf((long since) -> now - since > REQUEST_MILLIS);

        List<Long> wanted = new ArrayList<>();

        for (ChunkPos step : this.disc) {
            long key = this.at(step);

            if (this.meshes.containsKey(key) || this.meshing.contains(key)) {
                continue;
            }

            boolean canMesh = this.meshing.size() < MAX_JOBS;

            boolean canAsk = wanted.size() < VeilNetworking.MAX_REQUEST && this.requested.size() < VeilNetworking.MAX_PENDING;

            if (!canMesh && !canAsk) {
                break;
            }

            if (!this.isReady(key, wanted, now)) {
                continue;
            }

            if (canMesh) {
                this.mesh(
                    key,
                    eyeY
                );
            }
        }

        if (!wanted.isEmpty()) {
            ClientPlayNetworking.send(
                new VeilNetworking.RequestColumns(
                    this.dimension,
                    anchor,
                    wanted
                )
            );
        }
    }

    private boolean isReady(long key, List<Long> wanted, long now) {
        ChunkPos pos = ChunkPos.unpack(key);

        boolean ready = true;

        for (int x = -SnapshotRegion.REACH; x <= SnapshotRegion.REACH; x++) {
            for (int z = -SnapshotRegion.REACH; z <= SnapshotRegion.REACH; z++) {
                long neighbour = ChunkPos.pack(
                    pos.x() + x,
                    pos.z() + z
                );

                if (this.columns.containsKey(neighbour)) {
                    continue;
                }

                ready = false;

                boolean canAsk = wanted.size() < VeilNetworking.MAX_REQUEST && this.requested.size() < VeilNetworking.MAX_PENDING;

                if (canAsk && !this.requested.containsKey(neighbour)) {
                    this.requested.put(
                        neighbour,
                        now
                    );

                    wanted.add(neighbour);
                }
            }
        }

        return ready;
    }

    private void mesh(long key, int eyeY) {
        SnapshotRegion region = this.region(ChunkPos.unpack(key));

        SnapshotMesher builder = this.mesher;

        ChunkPos base = this.origin;

        int started = this.epoch;

        this.meshing.add(key);

        CompletableFuture.supplyAsync(
            () -> builder.build(
                region,
                base,
                eyeY
            ),
            Util.backgroundExecutor()
        ).whenCompleteAsync(
            (result, error) -> this.install(
                key,
                started,
                result,
                error
            ),
            Minecraft.getInstance()
        );
    }

    private SnapshotRegion region(ChunkPos pos) {
        SnapshotColumn[] around = new SnapshotColumn[SnapshotRegion.slots()];

        for (int x = -SnapshotRegion.REACH; x <= SnapshotRegion.REACH; x++) {
            for (int z = -SnapshotRegion.REACH; z <= SnapshotRegion.REACH; z++) {
                around[SnapshotRegion.slot(x, z)] = this.columns.get(
                    ChunkPos.pack(
                        pos.x() + x,
                        pos.z() + z
                    )
                );
            }
        }

        return new SnapshotRegion(
            this.type,
            pos,
            around,
            this.mesher.biomeBlend()
        );
    }

    private void install(long key, int started, @Nullable SnapshotMesher.Result result, @Nullable Throwable error) {
        if (error != null) {
            MmsMetro.LOGGER.warn(
                "Could not build veil column {}",
                ChunkPos.unpack(key),
                error
            );
        }

        try (SnapshotMesher.Result built = result == null ? SnapshotMesher.Result.EMPTY : result) {
            if (started != this.epoch) {
                return;
            }

            this.meshing.remove(key);

            this.meshes.put(
                key,
                new SnapshotMesh(built)
            );
        }

        this.dropFinishedColumns(ChunkPos.unpack(key));
    }

    private void dropFinishedColumns(ChunkPos pos) {
        for (int x = -SnapshotRegion.REACH; x <= SnapshotRegion.REACH; x++) {
            for (int z = -SnapshotRegion.REACH; z <= SnapshotRegion.REACH; z++) {
                ChunkPos neighbour = new ChunkPos(
                    pos.x() + x,
                    pos.z() + z
                );

                if (this.isSurrounded(neighbour)) {
                    this.columns.remove(neighbour.pack());
                }
            }
        }
    }

    private boolean isSurrounded(ChunkPos pos) {
        for (int x = -SnapshotRegion.REACH; x <= SnapshotRegion.REACH; x++) {
            for (int z = -SnapshotRegion.REACH; z <= SnapshotRegion.REACH; z++) {
                long neighbour = ChunkPos.pack(
                    pos.x() + x,
                    pos.z() + z
                );

                if (!this.meshes.containsKey(neighbour)) {
                    return false;
                }
            }
        }

        return true;
    }

    private long at(ChunkPos step) {
        return ChunkPos.pack(
            this.center.x() + step.x(),
            this.center.z() + step.z()
        );
    }

    private static List<ChunkPos> disc(int radius) {
        List<ChunkPos> steps = new ArrayList<>();

        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x * x + z * z <= radius * radius + radius) {
                    steps.add(
                        new ChunkPos(
                            x,
                            z
                        )
                    );
                }
            }
        }

        steps.sort(Comparator.comparingInt(step -> step.x() * step.x() + step.z() * step.z()));

        return steps;
    }
}
