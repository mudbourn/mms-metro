package info.mudbourn.mmsmetro.registry;

import info.mudbourn.mmsmetro.MmsMetro;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

// Registers the mod's particles.
public final class ModParticles {

    // Glowing spark thrown from a car's wheels under hard braking.
    public static SimpleParticleType WHEEL_SPARK;

    public static void register() {
        WHEEL_SPARK = Registry.register(
            BuiltInRegistries.PARTICLE_TYPE,
            Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "wheel_spark"),
            FabricParticleTypes.simple());
    }
}
