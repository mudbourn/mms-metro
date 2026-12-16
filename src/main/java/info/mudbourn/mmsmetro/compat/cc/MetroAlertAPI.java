package info.mudbourn.mmsmetro.compat.cc;

import dan200.computercraft.api.lua.IComputerSystem;
import dan200.computercraft.api.lua.ILuaAPI;
import dan200.computercraft.api.lua.LuaFunction;
import info.mudbourn.mmsmetro.util.MetroAlerts;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

// The "metro" global on every computer, so signs can tell their station they are running and operators when they stop working.
public final class MetroAlertAPI implements ILuaAPI {

    // Shortest gap between two alerts from one computer, so a looping fault cannot flood chat.
    private static final long COOLDOWN_MILLIS = 60_000L;

    private static final int MAX_LENGTH = 200;

    private final IComputerSystem computer;

    private volatile long lastAlert = -COOLDOWN_MILLIS;

    public MetroAlertAPI(IComputerSystem computer) {
        this.computer = computer;
    }

    @Override
    public String[] getNames() {
        return new String[] {"metro"};
    }

    // Sends a message to online operators and the server log, returning false when held back by the cooldown.
    @LuaFunction
    public final boolean alert(String message) {
        long now = System.currentTimeMillis();
        if (now - this.lastAlert < COOLDOWN_MILLIS) {
            return false;
        }
        this.lastAlert = now;
        String text = message.length() > MAX_LENGTH ? message.substring(0, MAX_LENGTH) : message;
        MinecraftServer server = this.computer.getLevel().getServer();
        server.execute(() -> send(server, text));
        return true;
    }

    @LuaFunction
    public final void checkIn(Optional<Map<?, ?>> station, Optional<String> channel) {
        GlobalPos pos = station.map(MetroAlertAPI::stationPos).orElse(null);

        ServerLevel world = this.computer.getLevel();

        world.getServer().execute(() -> ComputerLinks.checkIn(
            world,
            this.computer.getPosition(),
            this.computer.getID(),
            pos,
            channel.orElse(null)
        ));
    }

    @LuaFunction
    public final void signalLost(String channel, boolean first) {
        ServerLevel world = this.computer.getLevel();

        world.getServer().execute(() -> {
            boolean known = ComputerLinks.signalLost(
                world,
                this.computer.getPosition(),
                channel
            );

            if (!known && first) {
                alert("No signal on channel " + channel + " and no sender is known for it");
            }
        });
    }

    // The block a station position table points at, or null when it is malformed.
    private static @Nullable GlobalPos stationPos(Map<?, ?> table) {
        if (table.get("x") instanceof Number x
            && table.get("y") instanceof Number y
            && table.get("z") instanceof Number z
            && table.get("dimension") instanceof String name
            && Identifier.tryParse(name) instanceof Identifier dimension) {
            return GlobalPos.of(
                ResourceKey.create(Registries.DIMENSION, dimension),
                new BlockPos(x.intValue(), y.intValue(), z.intValue())
            );
        }
        return null;
    }

    private void send(MinecraftServer server, String text) {
        BlockPos pos = this.computer.getPosition();
        String label = this.computer.getLabel();
        String source = "#" + this.computer.getID() + (label != null ? " \"" + label + "\"" : "");
        MetroAlerts.toOperators(server, MetroAlerts.Tag.COMPUTER, GlobalPos.of(this.computer.getLevel().dimension(), pos), source + ": " + text);
    }
}
