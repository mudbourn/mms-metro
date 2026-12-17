package info.mudbourn.mmsmetro.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import info.mudbourn.mmsmetro.MmsMetro;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class MetroConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final String FILE_NAME = "mms_metro.json";

    // Units version of the speed fields; 0 marks a file from before blocks per second.
    public int units = 0;

    // Top cruising speed in blocks per second.
    public double maxSpeed = 65.0;

    // Seconds a train takes to speed up from a stop to 30 blocks per second, and to brake back down.
    public double acceleration = 0.65;

    // Most cars a placed train has, counting its furnace cars; command trains always have this many.
    public int carsPerTrain = 10;

    // Ticks a train holds at a station before departing (140 = 7 seconds).
    public int dwellTicks = 140;

    // Gap in blocks a train keeps behind the train ahead when held.
    public double headway = 30.0;

    // Overworld height that the Nether roof lines up with when seen through a spectral veil.
    public int veilHeight = 75;

    // Units version the speed fields are written in.
    private static final int CURRENT_UNITS = 2;

    // Ticks in one second.
    private static final double TICKS_PER_SECOND = 20.0;

    // Speed, in blocks per second, that the acceleration time is measured against.
    private static final double ACCELERATION_TARGET = 30.0;

    // Top speed in blocks per tick.
    public double speedPerTick() {
        return this.maxSpeed / TICKS_PER_SECOND;
    }

    // Change in speed per tick while accelerating or braking.
    public double accelPerTick() {
        double seconds = Math.max(0.05, this.acceleration);
        return ACCELERATION_TARGET / TICKS_PER_SECOND / (seconds * TICKS_PER_SECOND);
    }

    // Cars in a train: the configured count, at least two.
    public int trainCars() {
        return Math.max(2, this.carsPerTrain);
    }

    // Every settable key, for command autocomplete and validation.
    public static final java.util.List<String> KEYS = java.util.List.of(
        "maxSpeed", "acceleration", "carsPerTrain",
        "dwellTicks", "headway", "veilHeight");

    // Applies a value to a named field and saves, returning false for an unknown key or a bad value.
    public boolean set(String key, String value) {
        try {
            switch (key) {
                case "maxSpeed" -> this.maxSpeed = Double.parseDouble(value);
                case "acceleration" -> this.acceleration = Double.parseDouble(value);
                case "carsPerTrain" -> this.carsPerTrain = Integer.parseInt(value);
                case "dwellTicks" -> this.dwellTicks = Integer.parseInt(value);
                case "headway" -> this.headway = Double.parseDouble(value);
                case "veilHeight" -> this.veilHeight = Integer.parseInt(value);
                default -> {
                    return false;
                }
            }
        } catch (NumberFormatException e) {
            return false;
        }
        save();
        return true;
    }

    // A single-line dump of every field, for the config command with no value.
    public String describe() {
        return "maxSpeed=" + maxSpeed + " B/s"
            + ", acceleration=" + acceleration + " s to 30 B/s"
            + ", carsPerTrain=" + carsPerTrain
            + ", dwellTicks=" + dwellTicks
            + ", headway=" + headway
            + ", veilHeight=" + veilHeight;
    }

    public static MetroConfig load() {
        Path path = configPath();
        if (!Files.exists(path)) {
            MetroConfig fresh = new MetroConfig();
            fresh.units = CURRENT_UNITS;
            fresh.save();
            return fresh;
        }

        try {
            MetroConfig loaded = GSON.fromJson(Files.readString(path), MetroConfig.class);
            if (loaded == null) {
                return new MetroConfig();
            }
            if (loaded.units < CURRENT_UNITS) {
                loaded.maxSpeed *= TICKS_PER_SECOND;
                loaded.acceleration = ACCELERATION_TARGET / TICKS_PER_SECOND / (Math.max(1.0e-4, loaded.acceleration) * TICKS_PER_SECOND);
                loaded.units = CURRENT_UNITS;
                loaded.save();
            }
            return loaded;
        } catch (IOException e) {
            MmsMetro.LOGGER.error("Failed to read {}, using defaults", FILE_NAME, e);
            return new MetroConfig();
        }
    }

    public void save() {
        try {
            Files.writeString(configPath(), GSON.toJson(this));
        } catch (IOException e) {
            MmsMetro.LOGGER.error("Failed to write {}", FILE_NAME, e);
        }
    }

    private static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
    }
}
