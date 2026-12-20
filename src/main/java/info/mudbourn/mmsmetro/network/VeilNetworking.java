package info.mudbourn.mmsmetro.network;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.VeilDimension;
import info.mudbourn.mmsmetro.veil.VeilFeed;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.dimension.DimensionType;

public final class VeilNetworking {

    public static final int MAX_REQUEST = 16;

    public static final int MAX_PENDING = 32;

    private static final int MAX_COLUMN_BYTES = 4 * 1024 * 1024;

    private static final StreamCodec<RegistryFriendlyByteBuf, List<Long>> COLUMNS = ByteBufCodecs.LONG
        .<RegistryFriendlyByteBuf>cast()
        .apply(ByteBufCodecs.list(MAX_REQUEST));

    private VeilNetworking() {
    }

    public record OpenVeil(
        VeilDimension dimension,
        BlockPos anchor
    ) implements CustomPacketPayload {

        public static final Type<OpenVeil> ID = id("open_veil");

        public static final StreamCodec<RegistryFriendlyByteBuf, OpenVeil> CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                buf.writeEnum(payload.dimension);

                buf.writeBlockPos(payload.anchor);
            },
            buf -> new OpenVeil(
                buf.readEnum(VeilDimension.class),
                buf.readBlockPos()
            )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record VeilOpened(
        VeilDimension dimension,
        ResourceKey<DimensionType> dimensionType,
        int pivotX,
        int pivotZ,
        double scale,
        int offsetX,
        int shiftY,
        int offsetZ
    ) implements CustomPacketPayload {

        public static final Type<VeilOpened> ID = id("veil_opened");

        public static final StreamCodec<RegistryFriendlyByteBuf, VeilOpened> CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                buf.writeEnum(payload.dimension);

                buf.writeResourceKey(payload.dimensionType);

                buf.writeVarInt(payload.pivotX);

                buf.writeVarInt(payload.pivotZ);

                buf.writeDouble(payload.scale);

                buf.writeVarInt(payload.offsetX);

                buf.writeVarInt(payload.shiftY);

                buf.writeVarInt(payload.offsetZ);
            },
            buf -> new VeilOpened(
                buf.readEnum(VeilDimension.class),
                buf.readResourceKey(Registries.DIMENSION_TYPE),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt()
            )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record RequestColumns(
        VeilDimension dimension,
        BlockPos anchor,
        List<Long> columns
    ) implements CustomPacketPayload {

        public static final Type<RequestColumns> ID = id("request_veil_columns");

        public static final StreamCodec<RegistryFriendlyByteBuf, RequestColumns> CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                buf.writeEnum(payload.dimension);

                buf.writeBlockPos(payload.anchor);

                COLUMNS.encode(
                    buf,
                    payload.columns
                );
            },
            buf -> new RequestColumns(
                buf.readEnum(VeilDimension.class),
                buf.readBlockPos(),
                COLUMNS.decode(buf)
            )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record ColumnData(
        VeilDimension dimension,
        ChunkPos pos,
        byte[] data
    ) implements CustomPacketPayload {

        public static final Type<ColumnData> ID = id("veil_column");

        public static final StreamCodec<RegistryFriendlyByteBuf, ColumnData> CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                buf.writeEnum(payload.dimension);

                buf.writeChunkPos(payload.pos);

                buf.writeByteArray(payload.data);
            },
            buf -> new ColumnData(
                buf.readEnum(VeilDimension.class),
                buf.readChunkPos(),
                buf.readByteArray(MAX_COLUMN_BYTES)
            )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(
            OpenVeil.ID,
            OpenVeil.CODEC
        );

        PayloadTypeRegistry.serverboundPlay().register(
            RequestColumns.ID,
            RequestColumns.CODEC
        );

        PayloadTypeRegistry.clientboundPlay().register(
            VeilOpened.ID,
            VeilOpened.CODEC
        );

        PayloadTypeRegistry.clientboundPlay().registerLarge(
            ColumnData.ID,
            ColumnData.CODEC,
            MAX_COLUMN_BYTES + 64
        );

        ServerPlayNetworking.registerGlobalReceiver(
            OpenVeil.ID,
            (payload, context) -> context.server().execute(
                () -> VeilFeed.open(
                    context.player(),
                    payload
                )
            )
        );

        ServerPlayNetworking.registerGlobalReceiver(
            RequestColumns.ID,
            (payload, context) -> context.server().execute(
                () -> VeilFeed.request(
                    context.player(),
                    payload
                )
            )
        );
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> id(String path) {
        return new CustomPacketPayload.Type<>(
            Identifier.fromNamespaceAndPath(
                MmsMetro.MOD_ID,
                path
            )
        );
    }
}
