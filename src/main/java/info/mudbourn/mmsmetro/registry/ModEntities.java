package info.mudbourn.mmsmetro.registry;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

// Registers the mod's entity types.
public final class ModEntities {

    public static EntityType<MetroCarEntity> METRO_CAR;

    public static void register() {
        Identifier id = Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "metro_car");
        ResourceKey<EntityType<?>> key = ResourceKey.create(BuiltInRegistries.ENTITY_TYPE.key(), id);

        METRO_CAR = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            id,
            EntityType.Builder.of(MetroCarEntity::new, MobCategory.MISC)
                // Minecart-height box keeps a seated rider's eye above their own car, so the crosshair can reach a sibling car in either direction.
                .sized(1.4f, 0.9f)
                // A distant train stays tracked and visible; the send interval is left at the default so followers keep dead-reckoning off their velocity between packets and stay as fresh as the ridden car.
                .clientTrackingRange(10)
                .build(key)
        );
    }
}
