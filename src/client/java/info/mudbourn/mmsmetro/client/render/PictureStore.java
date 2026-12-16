package info.mudbourn.mmsmetro.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.network.PictureNetworking;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

public final class PictureStore {

    private static final int LEVELS = 4;
    private static final double SHARP_RATIO = 0.6;
    private static final long IDLE_MILLIS = 60000L;

    private static final Map<String, Entry> ENTRIES = new HashMap<>();

    private static int nextTexture;

    private PictureStore() {
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(
            PictureNetworking.PictureData.ID,
            (payload, context) -> context.client().execute(() -> receive(payload))
        );
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(PictureStore::clear));
        ClientTickEvents.END_CLIENT_TICK.register(client -> releaseIdle());
    }

    @Nullable
    public static Picture find(String name, long version) {
        if (version == 0L) {
            return null;
        }

        Entry entry = ENTRIES.computeIfAbsent(name, key -> new Entry());
        entry.lastUsed = Util.getMillis();

        if (entry.version != version && entry.requested.add(version)) {
            ClientPlayNetworking.send(new PictureNetworking.PictureRequest(name));
        }

        if (entry.picture == null && entry.data != null && !entry.decoding) {
            decode(name, entry);
        }

        return entry.picture;
    }

    private static void receive(PictureNetworking.PictureData payload) {
        Entry entry = ENTRIES.computeIfAbsent(payload.name(), key -> new Entry());
        entry.version = payload.version();
        entry.data = payload.data();
        entry.lastUsed = Util.getMillis();
        decode(payload.name(), entry);
    }

    private static void decode(String name, Entry entry) {
        byte[] data = entry.data;
        entry.decoding = true;

        CompletableFuture.supplyAsync(() -> read(data), Util.backgroundExecutor()).whenCompleteAsync(
            (levels, error) -> {
                if (error != null) {
                    MmsMetro.LOGGER.warn("Could not show the picture {}", name, error);

                    return;
                }

                if (ENTRIES.get(name) != entry || entry.data != data) {
                    levels.forEach(NativeImage::close);

                    return;
                }

                entry.release();
                entry.picture = upload(name, levels);
                entry.decoding = false;
            },
            Minecraft.getInstance()
        );
    }

    private static List<NativeImage> read(byte[] data) {
        try {
            BufferedImage picture = ImageIO.read(new ByteArrayInputStream(data));
            List<NativeImage> levels = new ArrayList<>();
            levels.add(convert(picture));

            for (int level = 1; level < LEVELS; level++) {
                picture = halve(picture);
                levels.add(convert(picture));
            }

            return levels;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static BufferedImage halve(BufferedImage picture) {
        int width = Math.max(1, picture.getWidth() / 2);
        int height = Math.max(1, picture.getHeight() / 2);
        BufferedImage half = new BufferedImage(
            width,
            height,
            BufferedImage.TYPE_INT_RGB
        );

        Graphics2D graphics = half.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(
            picture,
            0,
            0,
            width,
            height,
            null
        );
        graphics.dispose();

        return half;
    }

    private static NativeImage convert(BufferedImage picture) {
        int width = picture.getWidth();
        int height = picture.getHeight();
        int[] pixels = picture.getRGB(
            0,
            0,
            width,
            height,
            null,
            0,
            width
        );
        NativeImage image = new NativeImage(
            width,
            height,
            false
        );

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setPixel(
                    x,
                    y,
                    pixels[y * width + x]
                );
            }
        }

        return image;
    }

    private static Picture upload(String name, List<NativeImage> levels) {
        int width = levels.getFirst().getWidth();
        int height = levels.getFirst().getHeight();
        List<Identifier> textures = new ArrayList<>();

        for (NativeImage level : levels) {
            Identifier texture = Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "picture/" + nextTexture++);
            Minecraft.getInstance().getTextureManager().register(texture, new DynamicTexture(() -> name, level));
            textures.add(texture);
        }

        return new Picture(
            width,
            height,
            textures
        );
    }

    private static void releaseIdle() {
        long oldest = Util.getMillis() - IDLE_MILLIS;

        for (Entry entry : ENTRIES.values()) {
            if (entry.lastUsed < oldest) {
                entry.release();
            }
        }
    }

    private static void clear() {
        ENTRIES.values().forEach(Entry::release);
        ENTRIES.clear();
    }

    public record Picture(int width, int height, List<Identifier> textures) {

        public Identifier texture(double screenRatio) {
            int level = 0;
            double sharp = SHARP_RATIO;
            while (level < this.textures.size() - 1 && screenRatio <= sharp) {
                level++;
                sharp /= 2.0;
            }

            return this.textures.get(level);
        }
    }

    private static final class Entry {

        private final Set<Long> requested = new HashSet<>();
        private long version;
        private byte[] data;
        private boolean decoding;
        private long lastUsed;

        @Nullable
        private Picture picture;

        private void release() {
            if (this.picture == null) {
                return;
            }

            TextureManager textures = Minecraft.getInstance().getTextureManager();
            this.picture.textures().forEach(textures::release);
            this.picture = null;
        }
    }
}
