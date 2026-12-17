package info.mudbourn.mmsmetro.registry;

import info.mudbourn.mmsmetro.MmsMetro;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

// A single creative tab that holds every mms-metro item and block.
public final class ModItemGroups {

    public static CreativeModeTab METRO;

    public static void register() {
        Identifier id = Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "metro");
        ResourceKey<CreativeModeTab> key = ResourceKey.create(BuiltInRegistries.CREATIVE_MODE_TAB.key(), id);

        METRO = Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, key, CreativeModeTab.builder(CreativeModeTab.Row.TOP, 0)
            .title(Component.translatable("itemGroup.mms_metro.metro"))
            .icon(() -> new ItemStack(ModItems.METRO_SPAWNER))
            .displayItems((context, entries) -> {
                entries.accept(ModItems.METRO_SPAWNER);
                entries.accept(ModBlocks.STATION);
                entries.accept(ModBlocks.ADMIN_STATION);
                entries.accept(ModBlocks.SPEAKER);
                entries.accept(ModBlocks.SPEED_BUMP);
                entries.accept(ModBlocks.JUNCTION);
                entries.accept(ModBlocks.CIRCULATION);
                entries.accept(ModBlocks.STATION_MAP);
                entries.accept(ModBlocks.SPECTRAL_VEIL);
                entries.accept(ModItems.RAIL_SENSOR);
                entries.accept(ModItems.SIGNAL_EMITTER);
                entries.accept(ModItems.PROCESSOR);
                entries.accept(ModItems.ROUTING_CIRCUIT);
                entries.accept(ModItems.FIELD_GENERATOR);
            })
            .build());
    }
}
