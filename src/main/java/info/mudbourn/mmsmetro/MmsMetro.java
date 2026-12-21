package info.mudbourn.mmsmetro;

import info.mudbourn.mmsmetro.command.MetroCommand;
import info.mudbourn.mmsmetro.compat.cc.MetroComputerCraft;
import info.mudbourn.mmsmetro.config.MetroConfig;
import info.mudbourn.mmsmetro.registry.ModBlockEntities;
import info.mudbourn.mmsmetro.registry.ModBlocks;
import info.mudbourn.mmsmetro.registry.ModEntities;
import info.mudbourn.mmsmetro.registry.ModItemGroups;
import info.mudbourn.mmsmetro.registry.ModItems;
import info.mudbourn.mmsmetro.registry.ModParticles;
import info.mudbourn.mmsmetro.registry.ModSounds;
import info.mudbourn.mmsmetro.registry.ModTickets;
import info.mudbourn.mmsmetro.network.MetroNetworking;
import info.mudbourn.mmsmetro.network.PictureNetworking;
import info.mudbourn.mmsmetro.network.VeilNetworking;
import info.mudbourn.mmsmetro.picture.Pictures;
import info.mudbourn.mmsmetro.station.CirculationIndex;
import info.mudbourn.mmsmetro.station.StationIndex;
import info.mudbourn.mmsmetro.train.ConsistManager;
import info.mudbourn.mmsmetro.train.RideMilestones;
import info.mudbourn.mmsmetro.veil.VeilFeed;
import info.mudbourn.mmsmetro.world.SpawnGuard;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MmsMetro implements ModInitializer {

    public static final String MOD_ID = "mms_metro";

    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static MetroConfig config;

    @Override
    public void onInitialize() {
        config = MetroConfig.load();

        ModBlocks.register();
        ModItems.register();
        ModItemGroups.register();
        ModBlockEntities.register();
        ModEntities.register();
        ModSounds.register();
        ModParticles.register();
        ModTickets.register();
        RideMilestones.register();

        ConsistManager.init();
        StationIndex.init();
        CirculationIndex.init();
        SpawnGuard.init();
        Pictures.init();
        MetroNetworking.register();
        PictureNetworking.register();
        VeilNetworking.register();
        VeilFeed.register();
        if (FabricLoader.getInstance().isModLoaded("computercraft")) {
            MetroComputerCraft.register();
        }

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            MetroCommand.register(dispatcher));

        LOGGER.info("mms-metro initialized");
    }

    public static MetroConfig config() {
        return config;
    }
}
