package info.mudbourn.mmsmetro.client.compat;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.entity.StationMapBlockEntity;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class EntityCullingCompat {

    private static final String MOD_ID = "entityculling";

    private static final String MOD_BASE_CLASS = "dev.tr7zw.entityculling.EntityCullingModBase";

    private static boolean registered;

    private static boolean failed;

    private EntityCullingCompat() {
    }

    public static void tryRegister() {
        if (registered || failed || !FabricLoader.getInstance().isModLoaded(MOD_ID)) {
            return;
        }
        try {
            Class<?> modBase = Class.forName(MOD_BASE_CLASS);
            Field instanceField = modBase.getField("instance");
            Object instance = instanceField.get(null);
            if (instance == null) {
                return;
            }
            Method addWhitelist = modBase.getMethod("addDynamicEntityWhitelist", Function.class);
            Function<Entity, Boolean> predicate = entity -> entity instanceof MetroCarEntity;
            addWhitelist.invoke(instance, predicate);

            Method addBlockWhitelist = modBase.getMethod("addDynamicBlockEntityWhitelist", Function.class);
            Function<BlockEntity, Boolean> mapPredicate = blockEntity -> blockEntity instanceof StationMapBlockEntity;
            addBlockWhitelist.invoke(instance, mapPredicate);

            registered = true;
            MmsMetro.LOGGER.info("mms-metro registered metro cars and station maps as EntityCulling-exempt");
        } catch (ReflectiveOperationException e) {
            failed = true;
            MmsMetro.LOGGER.warn("mms-metro could not hook EntityCulling; cars and station maps may cull behind walls", e);
        }
    }
}
