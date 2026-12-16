package info.mudbourn.mmsmetro.network;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.StationMapBlock;
import info.mudbourn.mmsmetro.block.entity.StationMapBlockEntity;
import info.mudbourn.mmsmetro.picture.PictureSize;
import info.mudbourn.mmsmetro.picture.Pictures;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class PictureNetworking {

    private static final int MAX_PICTURE_BYTES = 8 * 1024 * 1024;
    private static final StreamCodec<ByteBuf, List<String>> NAMES = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list());

    private PictureNetworking() {
    }

    public record OpenPictureScreen(
        BlockPos pos,
        String picture,
        PictureSize size,
        List<String> pictures
    ) implements CustomPacketPayload {

        public static final Type<OpenPictureScreen> ID = id("open_picture");
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenPictureScreen> CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                buf.writeBlockPos(payload.pos);
                buf.writeUtf(payload.picture);
                buf.writeEnum(payload.size);
                NAMES.encode(buf, payload.pictures);
            },
            buf -> new OpenPictureScreen(
                buf.readBlockPos(),
                buf.readUtf(),
                buf.readEnum(PictureSize.class),
                NAMES.decode(buf)
            )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record PictureEdit(
        BlockPos pos,
        String picture,
        PictureSize size
    ) implements CustomPacketPayload {

        public static final Type<PictureEdit> ID = id("picture_edit");
        public static final StreamCodec<RegistryFriendlyByteBuf, PictureEdit> CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                buf.writeBlockPos(payload.pos);
                buf.writeUtf(payload.picture);
                buf.writeEnum(payload.size);
            },
            buf -> new PictureEdit(
                buf.readBlockPos(),
                buf.readUtf(),
                buf.readEnum(PictureSize.class)
            )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record PictureRequest(String name) implements CustomPacketPayload {

        public static final Type<PictureRequest> ID = id("picture_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, PictureRequest> CODEC = StreamCodec.ofMember(
            (payload, buf) -> buf.writeUtf(payload.name),
            buf -> new PictureRequest(buf.readUtf())
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record PictureData(
        String name,
        long version,
        byte[] data
    ) implements CustomPacketPayload {

        public static final Type<PictureData> ID = id("picture_data");
        public static final StreamCodec<RegistryFriendlyByteBuf, PictureData> CODEC = StreamCodec.ofMember(
            (payload, buf) -> {
                buf.writeUtf(payload.name);
                buf.writeLong(payload.version);
                buf.writeByteArray(payload.data);
            },
            buf -> new PictureData(
                buf.readUtf(),
                buf.readLong(),
                buf.readByteArray(MAX_PICTURE_BYTES)
            )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(OpenPictureScreen.ID, OpenPictureScreen.CODEC);
        PayloadTypeRegistry.clientboundPlay().registerLarge(
            PictureData.ID,
            PictureData.CODEC,
            MAX_PICTURE_BYTES
        );
        PayloadTypeRegistry.serverboundPlay().register(PictureEdit.ID, PictureEdit.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PictureRequest.ID, PictureRequest.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(PictureEdit.ID, (payload, context) -> {
            ServerPlayer player = context.player();

            player.level().getServer().execute(() -> apply(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(PictureRequest.ID, (payload, context) -> {
            ServerPlayer player = context.player();

            player.level().getServer().execute(() -> Pictures.send(player, payload.name()));
        });
    }

    public static void open(ServerPlayer player, StationMapBlockEntity sign) {
        ServerPlayNetworking.send(
            player,
            new OpenPictureScreen(
                sign.getBlockPos(),
                sign.getPicture(),
                sign.getBlockState().getValue(StationMapBlock.SIZE),
                Pictures.names()
            )
        );
    }

    private static void apply(ServerPlayer player, PictureEdit edit) {
        ServerLevel world = player.level();
        if (!MetroNetworking.canEdit(player, edit.pos())
            || !(world.getBlockEntity(edit.pos()) instanceof StationMapBlockEntity sign)) {
            return;
        }

        String picture = edit.picture();
        boolean known = picture.isEmpty() || picture.equals(sign.getPicture()) || Pictures.version(picture) != 0L;
        if (!known) {
            return;
        }

        PictureSize size = picture.isEmpty() ? PictureSize.SQUARE : edit.size();
        BlockState resized = sign.getBlockState().setValue(StationMapBlock.SIZE, size);
        world.setBlock(
            edit.pos(),
            resized,
            Block.UPDATE_ALL
        );
        sign.setPicture(picture);
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> id(String name) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, name));
    }
}
