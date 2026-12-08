package info.mudbourn.mmsmetro.client;

import info.mudbourn.mmsmetro.entity.MetroCarEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

// The onboard display shown to a seated rider (line, direction of travel, next stop), read straight off the car entity the player rides.
public final class MetroHud {

    private static final int PANEL_BG = 0xC0101014;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int LABEL = 0xFF9AA0A6;
    private static final int MARGIN = 6;
    private static final int PAD = 6;
    private static final int LINE_H = 11;

    private MetroHud() {
    }

    public static void render(GuiGraphicsExtractor context, Minecraft client) {
        if (client.player == null || client.gui.hud.isHidden()) {
            return;
        }
        Entity vehicle = client.player.getVehicle();
        if (!(vehicle instanceof MetroCarEntity car)) {
            return;
        }

        Font font = client.font;
        String line = car.getHudLine();
        String direction = car.getHudDirection();
        String next = car.getHudNextStation();
        String announcement = car.getHudAnnouncement();
        boolean waiting = car.isHudWaiting();
        boolean arriving = car.isHudArriving();
        int lineColor = car.getHudLineColor();
        String stall = car.getHudStall();

        // Build the lines from the top down; skip anything the station left blank.
        java.util.List<Line> rows = new java.util.ArrayList<>();
        if (!line.isEmpty()) {
            rows.add(new Line(line, lineColor, true));
        }
        if (!direction.isEmpty()) {
            rows.add(new Line(direction, WHITE, false));
        }
        String nextLabel = waiting ? "Now at" : (arriving ? "Arriving at" : "Next stop");
        if (stall.equals(MetroCarEntity.STALL_CLEARED)) {
            rows.add(new Line("Stopped: Stalling for train buffer", LABEL, false));
            rows.add(new Line("Blockage cleared, please wait for this buffer pass to finish.", WHITE, false));
        } else if (!stall.isEmpty()) {
            rows.add(new Line("Stopped: Stalling for train buffer", LABEL, false));
            rows.add(new Line("A potential collision has been prevented.", WHITE, false));
            rows.add(new Line("Please wait for the train at " + stall + " to depart.", WHITE, false));
        } else {
            rows.add(new Line(nextLabel + ": " + (next.isEmpty() ? "*" : next), LABEL, false));
        }
        if (stall.isEmpty() && !announcement.isEmpty()) {
            rows.add(new Line(announcement, WHITE, false));
        }

        if (rows.isEmpty()) {
            return;
        }

        int width = 0;
        for (Line row : rows) {
            width = Math.max(width, font.width(row.text));
        }
        int panelW = width + PAD * 2;
        int panelH = rows.size() * LINE_H + PAD * 2 - (LINE_H - font.lineHeight);
        int x = MARGIN;
        int y = MARGIN;

        context.fill(x, y, x + panelW, y + panelH, PANEL_BG);
        context.fill(x, y, x + 2, y + panelH, lineColor);

        int ty = y + PAD;
        for (Line row : rows) {
            context.text(font, Component.literal(row.text), x + PAD, ty, row.color);
            ty += LINE_H;
        }
    }

    private record Line(String text, int color, boolean header) {
    }
}
