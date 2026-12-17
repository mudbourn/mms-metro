package info.mudbourn.mmsmetro.client.render;

import info.mudbourn.mmsmetro.block.VeilDimension;
import info.mudbourn.mmsmetro.network.VeilNetworking;
import java.util.EnumMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Util;
import net.minecraft.world.level.dimension.DimensionType;
import org.jetbrains.annotations.Nullable;

final class VeilSnapshots {

    private static final long OPEN_MILLIS = 5000L;

    private static final Map<VeilDimension, VeilSnapshot> SNAPSHOTS = new EnumMap<>(VeilDimension.class);

    private static final Map<VeilDimension, Long> OPENING = new EnumMap<>(VeilDimension.class);

    private static ClientLevel level;

    private VeilSnapshots() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(
            VeilNetworking.VeilOpened.ID,
            (payload, context) -> context.client().execute(() -> opened(payload))
        );

        ClientPlayNetworking.registerGlobalReceiver(
            VeilNetworking.ColumnData.ID,
            (payload, context) -> context.client().execute(() -> received(payload))
        );
    }

    @Nullable
    static VeilSnapshot get(VeilDimension dimension) {
        return SNAPSHOTS.get(dimension);
    }

    static void tick(Minecraft client, Map<VeilDimension, BlockPos> anchors) {
        if (client.level != level) {
            clear();

            level = client.level;
        }

        SNAPSHOTS.entrySet().removeIf(
            entry -> {
                boolean unused = !anchors.containsKey(entry.getKey());

                if (unused) {
                    entry.getValue().close();
                }

                return unused;
            }
        );

        OPENING.keySet().retainAll(anchors.keySet());

        if (level == null) {
            return;
        }

        anchors.forEach(VeilSnapshots::open);

        SnapshotMesher mesher = SnapshotMesher.current();

        SNAPSHOTS.forEach(
            (dimension, snapshot) -> snapshot.tick(
                anchors.get(dimension),
                client.player.getEyePosition(),
                client.options.getEffectiveRenderDistance(),
                mesher
            )
        );
    }

    private static void open(VeilDimension dimension, BlockPos anchor) {
        long now = Util.getMillis();

        Long asked = OPENING.get(dimension);

        boolean waiting = asked != null && now - asked < OPEN_MILLIS;

        if (SNAPSHOTS.containsKey(dimension) || waiting || !ClientPlayNetworking.canSend(VeilNetworking.OpenVeil.ID)) {
            return;
        }

        OPENING.put(
            dimension,
            now
        );

        ClientPlayNetworking.send(
            new VeilNetworking.OpenVeil(
                dimension,
                anchor
            )
        );
    }

    private static void opened(VeilNetworking.VeilOpened payload) {
        if (level == null || OPENING.remove(payload.dimension()) == null) {
            return;
        }

        DimensionType type = level.registryAccess()
            .lookupOrThrow(Registries.DIMENSION_TYPE)
            .getValueOrThrow(payload.dimensionType());

        SNAPSHOTS.put(
            payload.dimension(),
            new VeilSnapshot(
                level,
                type,
                payload
            )
        );
    }

    private static void received(VeilNetworking.ColumnData payload) {
        VeilSnapshot snapshot = SNAPSHOTS.get(payload.dimension());

        if (snapshot != null) {
            snapshot.receive(
                payload.pos(),
                payload.data()
            );
        }
    }

    private static void clear() {
        SNAPSHOTS.values().forEach(VeilSnapshot::close);

        SNAPSHOTS.clear();

        OPENING.clear();
    }
}
