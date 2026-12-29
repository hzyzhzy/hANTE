#if MC_VERSION < "12000"
package cn.zbx1425.mtrsteamloco.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;

/**
 * Small 1.19.2 adapter for the GuiGraphics subset used by hANTE's editor overlays.
 * Kept out of the 1.20 builds entirely.
 */
public final class GuiGraphics {
    private final PoseStack pose;
    private final Minecraft minecraft;

    public GuiGraphics(PoseStack pose, Minecraft minecraft) {
        this.pose = pose;
        this.minecraft = minecraft;
    }

    public PoseStack pose() {
        return pose;
    }

    public int guiWidth() {
        return minecraft.getWindow().getGuiScaledWidth();
    }

    public int guiHeight() {
        return minecraft.getWindow().getGuiScaledHeight();
    }

    public void fill(int x1, int y1, int x2, int y2, int color) {
        GuiComponent.fill(pose, x1, y1, x2, y2, color);
    }

    public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
        return shadow ? font.drawShadow(pose, text, x, y, color) : font.draw(pose, text, x, y, color);
    }

    public int drawString(Font font, String text, int x, int y, int color) {
        return font.draw(pose, text, x, y, color);
    }

    public int drawCenteredString(Font font, String text, int x, int y, int color) {
        return font.drawShadow(pose, text, x - font.width(text) / 2, y, color);
    }
}
#endif
