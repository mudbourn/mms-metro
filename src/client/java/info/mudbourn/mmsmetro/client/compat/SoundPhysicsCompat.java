package info.mudbourn.mmsmetro.client.compat;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.mixin.client.ChannelAccessor;
import info.mudbourn.mmsmetro.mixin.client.SoundEngineAccessor;
import info.mudbourn.mmsmetro.mixin.client.SoundManagerAccessor;
import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;

// Keeps Sound Physics muffling in step with a moving train, since that mod works it out only when a sound starts.
public final class SoundPhysicsCompat {

    private static final String MOD_ID = "sound_physics_remastered";

    private static final String PHYSICS_CLASS = "com.sonicether.soundphysics.SoundPhysics";

    // Ticks between two updates of a sound.
    private static final int UPDATE_TICKS = 5;

    private static final Method PROCESS_SOUND = findProcessSound();

    private static volatile boolean failed;

    private SoundPhysicsCompat() {
    }

    // Works out the muffling and echo of a playing sound again from where it is now.
    public static void refresh(Minecraft client, SoundInstance sound) {
        if (PROCESS_SOUND == null || failed || client.level.getGameTime() % UPDATE_TICKS != 0) {
            return;
        }
        SoundEngine engine = ((SoundManagerAccessor) client.getSoundManager()).mmsMetro$getSoundEngine();
        ChannelAccess.ChannelHandle handle = ((SoundEngineAccessor) engine).mmsMetro$getInstanceToChannel().get(sound);
        if (handle == null) {
            return;
        }
        double x = sound.getX();
        double y = sound.getY();
        double z = sound.getZ();
        handle.execute(channel -> {
            try {
                PROCESS_SOUND.invoke(
                    null,
                    ((ChannelAccessor) channel).mmsMetro$getSource(),
                    x,
                    y,
                    z,
                    sound.getSource(),
                    sound.getIdentifier());
            } catch (ReflectiveOperationException e) {
                failed = true;
                MmsMetro.LOGGER.warn("mms-metro could not update Sound Physics; arriving trains may sound muffled", e);
            }
        });
    }

    private static Method findProcessSound() {
        if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) {
            return null;
        }
        try {
            return Class.forName(PHYSICS_CLASS).getMethod(
                "processSound",
                int.class,
                double.class,
                double.class,
                double.class,
                SoundSource.class,
                Identifier.class);
        } catch (ReflectiveOperationException e) {
            MmsMetro.LOGGER.warn("mms-metro could not hook Sound Physics; arriving trains may sound muffled", e);
            return null;
        }
    }
}
