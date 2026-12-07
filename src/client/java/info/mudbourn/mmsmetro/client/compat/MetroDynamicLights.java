package info.mudbourn.mmsmetro.client.compat;

import dev.lambdaurora.lambdynlights.api.DynamicLightsContext;
import dev.lambdaurora.lambdynlights.api.DynamicLightsInitializer;
import dev.lambdaurora.lambdynlights.api.entity.luminance.EntityLuminance;
import dev.lambdaurora.lambdynlights.api.item.ItemLightSourceManager;
import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import info.mudbourn.mmsmetro.registry.ModEntities;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

// Lights the world around a burning train when LambDynamicLights is installed.
public final class MetroDynamicLights implements DynamicLightsInitializer, EntityLuminance {

    // Light from a burning pilot furnace, matching a lit blast furnace block.
    private static final int FURNACE_LIGHT = 13;

    // Light from a passenger car of a burning train.
    private static final int CAR_LIGHT = 7;

    private static final Identifier ID = Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "metro_car_light");

    private static Type type;

    @Override
    public void onInitializeDynamicLights(DynamicLightsContext context) {
        type = Type.registerSimple(ID, this);
        context.entityLightSourceManager().onRegisterEvent().register(
            ID,
            registrar -> registrar.register(ModEntities.METRO_CAR, this)
        );
    }

    @Override
    public Type type() {
        return type;
    }

    @Override
    public int getLuminance(ItemLightSourceManager items, Entity entity) {
        if (!(entity instanceof MetroCarEntity car)) {
            return 0;
        }
        if (car.isFurnaceLit()) {
            return FURNACE_LIGHT;
        }
        return car.isTrainLit() ? CAR_LIGHT : 0;
    }
}
