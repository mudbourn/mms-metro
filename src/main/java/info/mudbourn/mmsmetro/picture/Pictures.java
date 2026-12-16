package info.mudbourn.mmsmetro.picture;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.network.PictureNetworking;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;

public final class Pictures {

    public static final String FOLDER_NAME = "metro_pictures";

    private static final Path FOLDER = FabricLoader.getInstance().getGameDir().resolve(FOLDER_NAME);
    private static final List<String> EXTENSIONS = List.of(
        ".png",
        ".jpg",
        ".jpeg"
    );
    private static final long SCAN_MILLIS = 5000L;

    private static final Map<String, Encoded> ENCODED = new HashMap<>();
    private static final Map<UUID, Set<Sent>> SENT = new HashMap<>();

    private static Map<String, Long> versions = Map.of();
    private static long nextScan;

    private Pictures() {
    }

    public static void init() {
        try {
            Files.createDirectories(FOLDER);
        } catch (IOException e) {
            MmsMetro.LOGGER.warn("Could not create the picture folder {}", FOLDER, e);
        }

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SENT.remove(handler.player.getUUID()));
    }

    public static List<String> names() {
        scan();

        return List.copyOf(versions.keySet());
    }

    public static long version(String name) {
        if (Util.getMillis() >= nextScan) {
            scan();
        }

        return versions.getOrDefault(name, 0L);
    }

    public static void send(ServerPlayer player, String name) {
        long version = version(name);
        Set<Sent> sent = SENT.computeIfAbsent(player.getUUID(), id -> new HashSet<>());
        if (version == 0L || !sent.add(new Sent(name, version))) {
            return;
        }

        encoded(name, version).thenAcceptAsync(
            data -> {
                if (data.length > 0 && version(name) == version && !player.hasDisconnected()) {
                    ServerPlayNetworking.send(
                        player,
                        new PictureNetworking.PictureData(
                            name,
                            version,
                            data
                        )
                    );
                }
            },
            player.level().getServer()
        );
    }

    private static CompletableFuture<byte[]> encoded(String name, long version) {
        Encoded known = ENCODED.get(name);
        if (known != null && known.version() == version) {
            return known.data();
        }

        CompletableFuture<byte[]> data = CompletableFuture.supplyAsync(() -> encode(name), Util.backgroundExecutor());
        ENCODED.put(name, new Encoded(version, data));

        return data;
    }

    private static byte[] encode(String name) {
        try {
            return PictureEncoder.encode(FOLDER.resolve(name));
        } catch (IOException | RuntimeException e) {
            MmsMetro.LOGGER.warn("Could not read the picture {}", name, e);

            return new byte[0];
        }
    }

    private static void scan() {
        nextScan = Util.getMillis() + SCAN_MILLIS;

        Map<String, Long> found = new TreeMap<>(String.CASE_INSENSITIVE_ORDER.thenComparing(String::compareTo));
        try (Stream<Path> files = Files.list(FOLDER)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String name = file.getFileName().toString();
                if (!isPicture(name)) {
                    continue;
                }

                BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
                if (attributes.isRegularFile()) {
                    found.put(name, attributes.lastModifiedTime().toMillis() * 31L + attributes.size());
                }
            }
        } catch (IOException e) {
            MmsMetro.LOGGER.warn("Could not list the picture folder {}", FOLDER, e);

            return;
        }

        versions = found;
        ENCODED.keySet().retainAll(found.keySet());
    }

    private static boolean isPicture(String name) {
        String lower = name.toLowerCase(Locale.ROOT);

        return !name.startsWith(".") && EXTENSIONS.stream().anyMatch(lower::endsWith);
    }

    private record Encoded(long version, CompletableFuture<byte[]> data) {
    }

    private record Sent(String name, long version) {
    }
}
