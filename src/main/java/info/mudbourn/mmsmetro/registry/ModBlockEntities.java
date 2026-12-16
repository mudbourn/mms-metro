package info.mudbourn.mmsmetro.registry;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.entity.CirculationBlockEntity;
import info.mudbourn.mmsmetro.block.entity.JunctionBlockEntity;
import info.mudbourn.mmsmetro.block.entity.SpeakerBlockEntity;
import info.mudbourn.mmsmetro.block.entity.SpeedBumpBlockEntity;
import info.mudbourn.mmsmetro.block.entity.StationBlockEntity;
import info.mudbourn.mmsmetro.block.entity.StationMapBlockEntity;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntityType;

// Registers block entity types. Runs after ModBlocks so the target block exists.
public final class ModBlockEntities {

    public static BlockEntityType<StationBlockEntity> STATION;

    public static BlockEntityType<SpeakerBlockEntity> SPEAKER;

    public static BlockEntityType<SpeedBumpBlockEntity> SPEED_BUMP;

    public static BlockEntityType<JunctionBlockEntity> JUNCTION;

    public static BlockEntityType<CirculationBlockEntity> CIRCULATION;

    public static BlockEntityType<StationMapBlockEntity> STATION_MAP;

    public static void register() {
        STATION = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "station_block"),
            FabricBlockEntityTypeBuilder.create(StationBlockEntity::new, ModBlocks.STATION, ModBlocks.ADMIN_STATION).build()
        );
        SPEAKER = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "speaker_block"),
            FabricBlockEntityTypeBuilder.create(SpeakerBlockEntity::new, ModBlocks.SPEAKER).build()
        );
        SPEED_BUMP = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "speed_bump_block"),
            FabricBlockEntityTypeBuilder.create(SpeedBumpBlockEntity::new, ModBlocks.SPEED_BUMP).build()
        );
        JUNCTION = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "junction_block"),
            FabricBlockEntityTypeBuilder.create(JunctionBlockEntity::new, ModBlocks.JUNCTION).build()
        );
        CIRCULATION = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "circulation_block"),
            FabricBlockEntityTypeBuilder.create(CirculationBlockEntity::new, ModBlocks.CIRCULATION).build()
        );
        STATION_MAP = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "station_map"),
            FabricBlockEntityTypeBuilder.create(StationMapBlockEntity::new, ModBlocks.STATION_MAP).build()
        );
    }
}
