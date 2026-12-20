package local.gtnh.terminal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;

/** Uses the same resource-pack textures as ModularUI, preserving the three-pixel bevel. */
final class TerminalButton extends GuiButton {
    private static final int ICON_SIZE = 16;
    private static final int ICON_LEFT = 14;
    private static final int LABEL_LEFT_WITH_ICON = ICON_LEFT + ICON_SIZE + 6;
    private final boolean dropdown;
    private final int layoutWidth, layoutHeight;
    private final float scale;
    ItemStack icon;
    boolean selected;

    TerminalButton(int id, int x, int y, int width, int height, String text, boolean dropdown, float scale) {
        super(id, x, y, Math.round(width * scale), Math.round(height * scale), text);
        this.dropdown = dropdown;
        layoutWidth = width;
        layoutHeight = height;
        this.scale = scale;
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY) {
        if (!visible) return;
        boolean hovered = mouseX >= xPosition && mouseX < xPosition + width
            && mouseY >= yPosition && mouseY < yPosition + height;
        TerminalTheme theme = TerminalTheme.current();
        TerminalTheme.Surface surface = !enabled ? theme.disabled : hovered ? theme.hover
            : selected ? theme.disabled : theme.normal;
        GL11.glPushMatrix();
        GL11.glTranslatef(xPosition, yPosition, 0);
        GL11.glScalef(scale, scale, 1);
        try {
            drawContent(mc, surface);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private void drawContent(Minecraft mc, TerminalTheme.Surface surface) {
        surface.drawFramed(mc, 0, 0, layoutWidth, layoutHeight);
        int color = selected && enabled ? surface.pressedText : surface.text;
        int textX = labelLeft() + (labelWidth() - mc.fontRenderer.getStringWidth(displayString)) / 2;
        int textY = (layoutHeight - 8) / 2;
        if (selected && layoutWidth >= 25) {
            // Use the pack's own button face. A small pixel tick stays legible even in monochrome packs.
            int x = icon == null ? textX - 11 : 4;
            int y = layoutHeight / 2;
            for (int i = 0; i < 7; i++) {
                int top = y + 1 - Math.abs(i - 2);
                drawRect(x + i, top, x + i + 1, top + 2, 0xff000000 | color);
            }
        }
        if (surface.shadow) mc.fontRenderer.drawStringWithShadow(displayString, textX, textY, color);
        else mc.fontRenderer.drawString(displayString, textX, textY, color);
        if (dropdown) {
            int right = layoutWidth - 7;
            int middle = layoutHeight / 2;
            drawRect(right - 5, middle - 1, right, middle, 0xff000000 | color);
            drawRect(right - 4, middle, right - 1, middle + 1, 0xff000000 | color);
            drawRect(right - 3, middle + 1, right - 2, middle + 2, 0xff000000 | color);
        }
    }

    int labelWidth() {
        return layoutWidth - labelLeft() - (dropdown ? 13 : 0);
    }

    private int labelLeft() {
        return icon != null ? LABEL_LEFT_WITH_ICON : selected && layoutWidth >= 25 ? 11 : 0;
    }

    int iconX() {
        return xPosition + Math.round(ICON_LEFT * scale);
    }

    int iconY() {
        return yPosition + Math.round((layoutHeight - ICON_SIZE) / 2f * scale);
    }
}
