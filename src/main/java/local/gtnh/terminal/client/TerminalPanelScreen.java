package local.gtnh.terminal.client;

import cpw.mods.fml.common.Loader;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Container;

abstract class TerminalPanelScreen extends GuiContainer {
    static final int PANEL_WIDTH = 300;
    static final int PADDING = 8;
    private static final int SCALE_STEPS = 20;
    private final int panelHeight;
    float panelScale = 1;

    TerminalPanelScreen(Container container, int panelHeight) {
        super(container);
        xSize = PANEL_WIDTH;
        ySize = panelHeight;
        this.panelHeight = panelHeight;
    }

    @Override
    public void initGui() {
        boolean nei = Loader.isModLoaded("NotEnoughItems");
        int topMargin = nei ? 20 : 3;
        int availableHeight = height - topMargin - (nei ? 22 : 3);
        int fitWidth = (width - 6) * SCALE_STEPS / PANEL_WIDTH;
        int fitHeight = availableHeight * SCALE_STEPS / panelHeight;
        int steps = Math.max(1, Math.min(SCALE_STEPS, Math.min(fitWidth, fitHeight)));
        panelScale = steps / (float) SCALE_STEPS;
        xSize = Math.round(PANEL_WIDTH * panelScale);
        ySize = Math.round(panelHeight * panelScale);
        super.initGui();
        guiTop = topMargin + (availableHeight - ySize) / 2;
    }

    final void drawPanelTitle(String title) {
        TerminalTheme theme = TerminalTheme.current();
        int left = (PANEL_WIDTH - fontRendererObj.getStringWidth(title)) / 2;
        fontRendererObj.drawString(title, left, 14, theme.panel.text);
        drawRect(PADDING, 30, PANEL_WIDTH - PADDING, 31, theme.divider);
    }
}
