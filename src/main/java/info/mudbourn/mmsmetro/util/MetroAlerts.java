package info.mudbourn.mmsmetro.util;

import info.mudbourn.mmsmetro.MmsMetro;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import java.util.Collection;

// One look for every metro chat line: [Tag] {x y z in blue, click to teleport} extra information in white.
public final class MetroAlerts {

    // What a chat line is about; the tag's colour says how much it matters.
    public enum Tag {
        COMPUTER("Computer", ChatFormatting.GOLD),
        COLLISION("Collision", ChatFormatting.RED),
        DEAD_END("Dead End", ChatFormatting.RED),
        TRAIN("Train", ChatFormatting.GREEN),
        LINE("Line", ChatFormatting.DARK_AQUA),
        STATION("Station", ChatFormatting.AQUA),
        CONFIG("Config", ChatFormatting.YELLOW),
        ERROR("Error", ChatFormatting.RED);

        private final String label;
        private final ChatFormatting colour;

        Tag(String label, ChatFormatting colour) {
            this.label = label;
            this.colour = colour;
        }
    }

    private MetroAlerts() {
    }

    // The chat line: the tag, the position when there is one, then the information.
    public static MutableComponent line(Tag tag, GlobalPos pos, String info) {
        MutableComponent line = Component.literal("[" + tag.label + "]").withStyle(tag.colour);
        if (pos != null) {
            line.append(Component.literal(" ")).append(coords(pos));
        }
        if (info != null && !info.isEmpty()) {
            line.append(Component.literal(" " + info).withStyle(ChatFormatting.WHITE));
        }
        return line;
    }

    public static MutableComponent line(Tag tag, String info) {
        return line(tag, null, info);
    }

    // A position in blue that teleports to just above it, in its own dimension, when clicked.
    public static MutableComponent coords(GlobalPos global) {
        BlockPos pos = global.pos();
        String tp = "/execute in " + global.dimension().identifier() + " run tp @s "
            + pos.getX() + " " + (pos.getY() + 1) + " " + pos.getZ();
        return Component.literal(at(pos)).withStyle(style -> style
            .withColor(ChatFormatting.BLUE)
            .withClickEvent(new ClickEvent.RunCommand(tp))
            .withHoverEvent(new HoverEvent.ShowText(Component.literal("Teleport to " + at(pos)))));
    }

    public static String at(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    // Logs the alert and sends it to every online operator.
    public static void toOperators(MinecraftServer server, Tag tag, GlobalPos pos, String info) {
        MmsMetro.LOGGER.warn("[metro] [{}]{} {}", tag.label, pos == null ? "" : " " + at(pos.pos()), info);
        Component line = line(tag, pos, info);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (isOperator(player)) {
                player.sendSystemMessage(line);
            }
        }
    }

    // Sends the alert to the given players.
    public static void toPlayers(Collection<ServerPlayer> players, Tag tag, GlobalPos pos, String info) {
        Component line = line(tag, pos, info);
        for (ServerPlayer player : players) {
            player.sendSystemMessage(line);
        }
    }

    public static boolean isOperator(ServerPlayer player) {
        return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }
}
