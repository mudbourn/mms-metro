package info.mudbourn.mmsmetro.registry;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.AdminStationBlock;
import info.mudbourn.mmsmetro.block.CirculationBlock;
import info.mudbourn.mmsmetro.block.JunctionBlock;
import info.mudbourn.mmsmetro.block.SpeakerBlock;
import info.mudbourn.mmsmetro.block.SpectralVeilBlock;
import info.mudbourn.mmsmetro.block.SpeedBumpBlock;
import info.mudbourn.mmsmetro.block.StationBlock;
import info.mudbourn.mmsmetro.block.StationMapBlock;
import java.util.function.Function;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;

// Registers the mod's blocks and their matching block items.
public final class ModBlocks {

    public static Block STATION;

    public static Block ADMIN_STATION;

    public static Block SPEAKER;

    public static Block SPEED_BUMP;

    public static Block JUNCTION;

    public static Block CIRCULATION;

    public static Block STATION_MAP;

    public static Block SPECTRAL_VEIL;

    public static void register() {
        STATION = register(
            "station_block",
            StationBlock::new,
            BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK)
        );

        ADMIN_STATION = register(
            "admin_station",
            AdminStationBlock::new,
            operatorGear(BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK))
        );

        SPEAKER = register(
            "speaker_block",
            SpeakerBlock::new,
            BlockBehaviour.Properties.ofFullCopy(Blocks.NOTE_BLOCK)
        );

        SPEED_BUMP = register(
            "speed_bump",
            SpeedBumpBlock::new,
            BlockBehaviour.Properties.ofFullCopy(Blocks.SMOOTH_STONE)
        );

        JUNCTION = register(
            "junction_block",
            JunctionBlock::new,
            BlockBehaviour.Properties.ofFullCopy(Blocks.SMOOTH_STONE)
        );

        CIRCULATION = register(
            "circulation_block",
            CirculationBlock::new,
            BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK)
        );

        STATION_MAP = register(
            "station_map",
            StationMapBlock::new,
            BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK).noOcclusion()
        );

        SPECTRAL_VEIL = register(
            "spectral_veil",
            SpectralVeilBlock::new,
            BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK)
        );
    }

    // Command-block-style strength: unbreakable and blast-proof for anyone in survival, still removable in creative.
    private static BlockBehaviour.Properties operatorGear(BlockBehaviour.Properties settings) {
        return settings.strength(-1.0F, 3600000.0F);
    }

    private static Block register(String name, Function<BlockBehaviour.Properties, Block> factory,
                                  BlockBehaviour.Properties settings) {
        Identifier id = Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, name);

        ResourceKey<Block> blockKey = ResourceKey.create(BuiltInRegistries.BLOCK.key(), id);
        Block block = factory.apply(settings.setId(blockKey));
        Registry.register(BuiltInRegistries.BLOCK, id, block);

        ResourceKey<Item> itemKey = ResourceKey.create(BuiltInRegistries.ITEM.key(), id);
        Item.Properties itemSettings = new Item.Properties().setId(itemKey).useBlockDescriptionPrefix();
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, itemSettings));

        return block;
    }
}
