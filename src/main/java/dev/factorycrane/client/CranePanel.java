package dev.factorycrane.client;

import com.simibubi.create.foundation.gui.AllGuiTextures;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** The Schematicannon frame, with its work area extended to fit the crane preview. */
final class CranePanel {
    static final int WIDTH = 285;
    static final int TITLE_HEIGHT = 15;
    static final int INFO_HEIGHT = 30;
    static final int FOOTER_HEIGHT = 30;
    static final int TIMER_HEIGHT = 26;
    static final int BODY_WIDTH = WIDTH - 8; // The confirm tab projects eight pixels to the right.
    private static final ResourceLocation ATLAS = AllGuiTextures.SCHEMATICANNON_BOTTOM.location;

    private CranePanel() {}

    static void draw(GuiGraphics graphics, int x, int y, int height) {
        graphics.setColor(.58f, .58f, .58f, 1);
        wideStrip(graphics, x, y, 0, TITLE_HEIGHT);
        graphics.setColor(1, 1, 1, 1);
        int infoY = y + TITLE_HEIGHT;
        // Keep one item well on each side, filling the space between with the original fabric.
        graphics.blit(ATLAS, x, infoY, 0, 89, 34, INFO_HEIGHT);
        repeatStrip(graphics, x + 34, infoY, 100, 86, 89, 10, INFO_HEIGHT);
        graphics.blit(ATLAS, x + 134, infoY, 96, 89, 8, INFO_HEIGHT);
        repeatStrip(graphics, x + 142, infoY, 100, 98, 89, 10, INFO_HEIGHT);
        graphics.blit(ATLAS, x + 242, infoY, 170, 89, 35, INFO_HEIGHT);

        int previewY = infoY + INFO_HEIGHT, footerY = y + height - FOOTER_HEIGHT;
        graphics.setColor(.78f, .78f, .78f, 1);
        int timerY = footerY - TIMER_HEIGHT;
        for (int row = previewY; row < timerY; row += 8)
            wideStrip(graphics, x, row, 120, Math.min(8, timerY - row));
        graphics.setColor(1, 1, 1, 1);
        graphics.blit(ATLAS, x + 1, timerY, BODY_WIDTH - 2, TIMER_HEIGHT, 0f, 0f, 205, TITLE_HEIGHT, 256, 256);
        wideStrip(graphics, x, footerY, 182, FOOTER_HEIGHT);
    }

    private static void wideStrip(GuiGraphics graphics, int x, int y, int v, int height) {
        // Insert 72 pixels of the plain middle, keeping the bevels and end tab at native scale.
        graphics.blit(ATLAS, x, y, 0, v, 168, height);
        graphics.blit(ATLAS, x + 168, y, 96, v, 117, height);
    }

    private static void repeatStrip(GuiGraphics graphics, int x, int y, int width, int u, int v, int tile, int height) {
        for (int offset = 0; offset < width; offset += tile)
            graphics.blit(ATLAS, x + offset, y, u, v, Math.min(tile, width - offset), height);
    }
}
