package info.mudbourn.mmsmetro.util;

import info.mudbourn.mmsmetro.MmsMetro;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import java.util.Collection;

// One look for every metro chat alert: a gold [Metro] tag, the source in gray, the message in white.
public final class MetroAlerts {

    private MetroAlerts() {
    }

    // The chat line for an alert from a source such as "Computer #85 at 1 2 3".
    public static Component line(String source, String text) {
        return Component.literal("[Metro] ").withStyle(ChatFormatting.GOLD)
            .append(Component.literal(source + ": ").withStyle(ChatFormatting.GRAY))
            .append(Component.literal(text).withStyle(ChatFormatting.WHITE));
    }

    public static String at(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    // Logs the alert and sends it to every online operator.
    public static void toOperators(MinecraftServer server, String source, String text) {
        MmsMetro.LOGGER.warn("[metro] {}: {}", source, text);
        Component line = line(source, text);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (isOperator(player)) {
                player.sendSystemMessage(line);
            }
        }
    }

    // Sends the alert to the given players.
    public static void toPlayers(Collection<ServerPlayer> players, String source, String text) {
        Component line = line(source, text);
        for (ServerPlayer player : players) {
            player.sendSystemMessage(line);
        }
    }

    public static boolean isOperator(ServerPlayer player) {
        return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }
}
