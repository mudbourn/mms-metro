package info.mudbourn.mmsmetro.block.entity;

import info.mudbourn.mmsmetro.picture.Pictures;
import info.mudbourn.mmsmetro.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class StationMapBlockEntity extends BlockEntity {

    private static final int SEARCH_INTERVAL = 100;
    private static final int SEARCH_RANGE = 64;

    private String stationName = "";
    private String picture = "";
    private long pictureVersion;
    private int searchDelay;

    public StationMapBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.STATION_MAP, pos, state);
    }

    public String getStationName() {
        return this.stationName;
    }

    public String getPicture() {
        return this.picture;
    }

    public long getPictureVersion() {
        return this.pictureVersion;
    }

    public void setPicture(String picture) {
        this.picture = picture;
        this.pictureVersion = Pictures.version(picture);
        this.sync();
    }

    public void tick(ServerLevel world) {
        if (this.searchDelay > 0) {
            this.searchDelay--;

            return;
        }

        this.searchDelay = SEARCH_INTERVAL;
        if (this.picture.isEmpty()) {
            this.findStation(world);
        } else {
            this.checkPicture();
        }
    }

    private void checkPicture() {
        long version = Pictures.version(this.picture);
        if (version != this.pictureVersion) {
            this.pictureVersion = version;
            this.sync();
        }
    }

    private void sync() {
        this.setChanged();
        this.level.sendBlockUpdated(
            this.getBlockPos(),
            this.getBlockState(),
            this.getBlockState(),
            Block.UPDATE_CLIENTS
        );
    }

    private void findStation(ServerLevel world) {
        BlockPos pos = this.getBlockPos();
        String nearest = "";
        double nearestDistance = SEARCH_RANGE * SEARCH_RANGE;
        boolean allLoaded = true;

        int firstX = SectionPos.blockToSectionCoord(pos.getX() - SEARCH_RANGE);
        int lastX = SectionPos.blockToSectionCoord(pos.getX() + SEARCH_RANGE);
        int firstZ = SectionPos.blockToSectionCoord(pos.getZ() - SEARCH_RANGE);
        int lastZ = SectionPos.blockToSectionCoord(pos.getZ() + SEARCH_RANGE);
        for (int chunkX = firstX; chunkX <= lastX; chunkX++) {
            for (int chunkZ = firstZ; chunkZ <= lastZ; chunkZ++) {
                LevelChunk chunk = world.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null) {
                    allLoaded = false;

                    continue;
                }

                for (BlockEntity candidate : chunk.getBlockEntities().values()) {
                    if (!(candidate instanceof StationBlockEntity station) || station.getStationName().isBlank()) {
                        continue;
                    }

                    double distance = station.getBlockPos().distSqr(pos);
                    if (distance <= nearestDistance) {
                        nearest = station.getStationName();
                        nearestDistance = distance;
                    }
                }
            }
        }

        boolean mayBeUnloaded = nearest.isEmpty() && !allLoaded;
        if (!mayBeUnloaded && !nearest.equals(this.stationName)) {
            this.stationName = nearest;
            this.sync();
        }
    }

    @Override
    protected void loadAdditional(ValueInput view) {
        super.loadAdditional(view);
        this.stationName = view.getStringOr("StationName", "");
        this.picture = view.getStringOr("Picture", "");
        this.pictureVersion = view.getLongOr("PictureVersion", 0L);
    }

    @Override
    protected void saveAdditional(ValueOutput view) {
        super.saveAdditional(view);
        view.putString("StationName", this.stationName);
        view.putString("Picture", this.picture);
        view.putLong("PictureVersion", this.pictureVersion);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return this.saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
