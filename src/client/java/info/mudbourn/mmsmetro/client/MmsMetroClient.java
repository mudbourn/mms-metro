package info.mudbourn.mmsmetro.client;

import info.mudbourn.mmsmetro.client.compat.EntityCullingCompat;
import info.mudbourn.mmsmetro.client.render.JunctionPreviewRenderer;
import info.mudbourn.mmsmetro.client.render.JunctionRailModels;
import info.mudbourn.mmsmetro.client.render.MetroCarEntityRenderer;
import info.mudbourn.mmsmetro.client.render.PictureStore;
import info.mudbourn.mmsmetro.client.render.StationMapLayout;
import info.mudbourn.mmsmetro.client.render.StationMapRenderer;
import info.mudbourn.mmsmetro.client.render.VeilRenderer;
import info.mudbourn.mmsmetro.client.render.WheelSparkParticle;
import info.mudbourn.mmsmetro.client.screen.BumpEditScreen;
import info.mudbourn.mmsmetro.client.screen.CirculationEditScreen;
import info.mudbourn.mmsmetro.client.screen.JunctionEditScreen;
import info.mudbourn.mmsmetro.client.screen.PictureEditScreen;
import info.mudbourn.mmsmetro.client.screen.StationEditScreen;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import info.mudbourn.mmsmetro.network.MetroNetworking;
import info.mudbourn.mmsmetro.network.PictureNetworking;
import info.mudbourn.mmsmetro.registry.ModBlockEntities;
import info.mudbourn.mmsmetro.registry.ModEntities;
import info.mudbourn.mmsmetro.registry.ModParticles;
import info.mudbourn.mmsmetro.world.SpawnGuard;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;

public class MmsMetroClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ModEntities.METRO_CAR, MetroCarEntityRenderer::new);
        ParticleProviderRegistry.getInstance().register(
            ModParticles.WHEEL_SPARK,
            sprites -> (type, level, x, y, z, velocityX, velocityY, velocityZ, random) -> new WheelSparkParticle(
                level,
                x,
                y,
                z,
                velocityX,
                velocityY,
                velocityZ,
                sprites.get(random)));
        BlockEntityRenderers.register(ModBlockEntities.STATION_MAP, StationMapRenderer::new);
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(StationMapLayout.ID, new StationMapLayout());
        PictureStore.register();
        JunctionRailModels.register();
        VeilRenderer.register();
        PictureInPictureRendererRegistry.register(context -> new JunctionPreviewRenderer());
        HudElementRegistry.attachElementAfter(
            VanillaHudElements.HOTBAR,
            Identifier.fromNamespaceAndPath("mms_metro", "onboard"),
            (context, tickCounter) -> MetroHud.render(context, Minecraft.getInstance()));

        // Exempts metro cars from EntityCulling as soon as that mod's instance exists, so a rider never has to edit its config.
        ClientTickEvents.END_CLIENT_TICK.register(client -> EntityCullingCompat.tryRegister());

        // Starts the rolling loop of each car the player can hear.
        ClientTickEvents.END_CLIENT_TICK.register(RollingSound::tick);

        // Starts the grinding loop of each train throwing sparks near the player.
        ClientTickEvents.END_CLIENT_TICK.register(GrindingSound::tick);

        // Starts the cabin loop for a player who boards a metro car.
        ClientTickEvents.END_CLIENT_TICK.register(RidingSound::tick);

        // Reports trains near the player whose cars look broken so the server redraws them.
        ClientTickEvents.END_CLIENT_TICK.register(TrainCheck::tick);

        // Editor packets arrive off-thread; open the screen on the client thread.
        ClientPlayNetworking.registerGlobalReceiver(MetroNetworking.OpenStationScreen.ID,
            (payload, context) -> context.client().execute(() ->
                context.client().gui.setScreen(new StationEditScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(MetroNetworking.OpenBumpScreen.ID,
            (payload, context) -> context.client().execute(() ->
                context.client().gui.setScreen(new BumpEditScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(MetroNetworking.OpenCirculationScreen.ID,
            (payload, context) -> context.client().execute(() ->
                context.client().gui.setScreen(new CirculationEditScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(MetroNetworking.OpenJunctionScreen.ID,
            (payload, context) -> context.client().execute(() ->
                context.client().gui.setScreen(new JunctionEditScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(
            PictureNetworking.OpenPictureScreen.ID,
            (payload, context) -> context.client().execute(
                () -> context.client().gui.setScreen(new PictureEditScreen(payload))
            )
        );

        // Nether marker list for muting roof ambience near stations and speed bumps.
        ClientPlayNetworking.registerGlobalReceiver(SpawnGuard.Markers.ID,
            (payload, context) -> NetherAmbience.set(payload.positions()));
    }
}
