package info.mudbourn.mmsmetro.client;

import info.mudbourn.mmsmetro.client.compat.EntityCullingCompat;
import info.mudbourn.mmsmetro.client.render.JunctionRailModels;
import info.mudbourn.mmsmetro.client.render.MetroCarEntityRenderer;
import info.mudbourn.mmsmetro.client.screen.BumpEditScreen;
import info.mudbourn.mmsmetro.client.screen.JunctionEditScreen;
import info.mudbourn.mmsmetro.client.screen.StationEditScreen;
import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import info.mudbourn.mmsmetro.network.MetroNetworking;
import info.mudbourn.mmsmetro.registry.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public class MmsMetroClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ModEntities.METRO_CAR, MetroCarEntityRenderer::new);
        JunctionRailModels.register();
        HudElementRegistry.attachElementAfter(
            VanillaHudElements.HOTBAR,
            Identifier.fromNamespaceAndPath("mms_metro", "onboard"),
            (context, tickCounter) -> MetroHud.render(context, Minecraft.getInstance()));

        // Exempts metro cars from EntityCulling as soon as that mod's instance exists, so a rider never has to edit its config.
        ClientTickEvents.END_CLIENT_TICK.register(client -> EntityCullingCompat.tryRegister());

        // Gives each car that appears on the client its own rolling loop.
        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof MetroCarEntity car) {
                Minecraft.getInstance().getSoundManager().play(new RollingSound(car));
            }
        });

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
        ClientPlayNetworking.registerGlobalReceiver(MetroNetworking.OpenJunctionScreen.ID,
            (payload, context) -> context.client().execute(() ->
                context.client().gui.setScreen(new JunctionEditScreen(payload))));
    }
}
