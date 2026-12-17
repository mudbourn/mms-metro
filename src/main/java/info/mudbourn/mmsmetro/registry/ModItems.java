package info.mudbourn.mmsmetro.registry;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.item.MetroSpawnerItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

// Registers the mod's standalone items.
public final class ModItems {

    public static Item METRO_SPAWNER;

    public static Item RAIL_SENSOR;

    public static Item SIGNAL_EMITTER;

    public static Item PROCESSOR;

    public static Item ROUTING_CIRCUIT;

    public static Item FIELD_GENERATOR;

    public static void register() {
        METRO_SPAWNER = register("metro_spawner", MetroSpawnerItem::new, new Item.Properties().durability(250));
        RAIL_SENSOR = register("rail_sensor", Item::new, new Item.Properties());
        SIGNAL_EMITTER = register("signal_emitter", Item::new, new Item.Properties());
        PROCESSOR = register("processor", Item::new, new Item.Properties());
        ROUTING_CIRCUIT = register("routing_circuit", Item::new, new Item.Properties());
        FIELD_GENERATOR = register("field_generator", Item::new, new Item.Properties());
    }

    private static Item register(String name, java.util.function.Function<Item.Properties, Item> factory,
                                 Item.Properties settings) {
        Identifier id = Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, name);
        ResourceKey<Item> key = ResourceKey.create(BuiltInRegistries.ITEM.key(), id);
        Item item = factory.apply(settings.setId(key));

        return Registry.register(BuiltInRegistries.ITEM, id, item);
    }
}
