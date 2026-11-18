package info.mudbourn.mmsmetro.registry;

import info.mudbourn.mmsmetro.MmsMetro;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.TicketType;

// Registers the mod's chunk ticket types.
public final class ModTickets {

    // Keeps the chunks a train occupies loaded; never serialized.
    public static TicketType TRAIN;

    public static void register() {
        TRAIN = Registry.register(
            BuiltInRegistries.TICKET_TYPE,
            Identifier.fromNamespaceAndPath(MmsMetro.MOD_ID, "train"),
            new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION)
        );
    }
}
