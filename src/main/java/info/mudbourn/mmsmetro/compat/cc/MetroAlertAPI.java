package info.mudbourn.mmsmetro.compat.cc;

import dan200.computercraft.api.lua.IComputerSystem;
import dan200.computercraft.api.lua.ILuaAPI;
import dan200.computercraft.api.lua.LuaFunction;
import info.mudbourn.mmsmetro.MmsMetro;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

// The "metro" global on every computer, so signs can tell operators when they stop working.
public final class MetroAlertAPI implements ILuaAPI {

    // Shortest gap between two alerts from one computer, so a looping fault cannot flood chat.
    private static final long COOLDOWN_MILLIS = 60_000L;

    private static final int MAX_LENGTH = 200;

    private final IComputerSystem computer;

    private long lastAlert = -COOLDOWN_MILLIS;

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

    private void send(MinecraftServer server, String text) {
        BlockPos pos = this.computer.getPosition();
        String label = this.computer.getLabel();
        String source = "Computer #" + this.computer.getID() + (label != null ? " \"" + label + "\"" : "")
            + " at " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
        MmsMetro.LOGGER.warn("[metro sign] {}: {}", source, text);
        Component line = Component.literal("[Metro] ").withStyle(ChatFormatting.GOLD)
            .append(Component.literal(source + ": ").withStyle(ChatFormatting.GRAY))
            .append(Component.literal(text).withStyle(ChatFormatting.WHITE));
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
                player.sendSystemMessage(line);
            }
        }
    }
}
