package info.mudbourn.mmsmetro.registry;

import info.mudbourn.mmsmetro.MmsMetro;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.TicketType;

// Registers the mod's chunk ticket types.
public final class ModTickets {

    // Ticks a depot or route ticket lasts without being renewed.
    private static final long DEPOT_TIMEOUT = 200L;

    // Keeps the chunks a train occupies loaded; never serialized.
    public static TicketType TRAIN;

    // Keeps a circulation block ticking while it has a train to release.
    public static TicketType DEPOT;

    // Loads the chunks of a line a circulation block is baking.
    public static TicketType ROUTE;

    public static void register() {
        TRAIN = Registry.register(
            BuiltInRegistries.TICKET_TYPE,
            Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "train"),
            new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION)
        );
        DEPOT = Registry.register(
            BuiltInRegistries.TICKET_TYPE,
            Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "depot"),
            new TicketType(DEPOT_TIMEOUT, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION)
        );
        ROUTE = Registry.register(
            BuiltInRegistries.TICKET_TYPE,
            Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "route"),
            new TicketType(DEPOT_TIMEOUT, TicketType.FLAG_LOADING)
        );
    }
}
