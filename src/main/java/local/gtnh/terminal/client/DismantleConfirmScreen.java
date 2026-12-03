package local.gtnh.terminal.client;

import local.gtnh.terminal.TerminalContainer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.StatCollector;
import org.lwjgl.opengl.GL11;

final class DismantleConfirmScreen extends TerminalPanelScreen {
    private static final int HEIGHT = 110;
    private static final int BUTTON_WIDTH = (PANEL_WIDTH - 3 * PADDING) / 2;

    DismantleConfirmScreen(TerminalContainer container) {
        super(container, HEIGHT);
    }

    @Override
    public void initGui() {
        super.initGui();
        addButton(0, PADDING, "fluidCancel");
        addButton(1, PANEL_WIDTH - PADDING - BUTTON_WIDTH, "fluidConfirm");
    }

    @SuppressWarnings("unchecked")
    private void addButton(int id, int x, String label) {
        buttonList.add(new TerminalButton(id, guiLeft + Math.round(x * panelScale),
            guiTop + Math.round((HEIGHT - PADDING - 24) * panelScale), BUTTON_WIDTH, 24, tr(label), false, panelScale));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (!button.enabled) return;
        for (Object entry : buttonList) ((GuiButton) entry).enabled = false;
        mc.playerController.sendEnchantPacket(inventorySlots.windowId, button.id);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        boolean fog = GL11.glIsEnabled(GL11.GL_FOG);
        if (fog) GL11.glDisable(GL11.GL_FOG);
        try {
            super.drawScreen(mouseX, mouseY, partialTicks);
        } finally {
            if (fog) GL11.glEnable(GL11.GL_FOG);
        }
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float tick, int mouseX, int mouseY) {
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(guiLeft, guiTop, 0);
            GL11.glScalef(panelScale, panelScale, 1);
            TerminalTheme theme = TerminalTheme.current();
            theme.panel.draw(mc, 0, 0, PANEL_WIDTH, HEIGHT);
            drawPanelTitle(tr("fluidTitle"));
            fontRendererObj.drawSplitString(tr("fluidWarning"), PADDING, 42, PANEL_WIDTH - 2 * PADDING, theme.panel.text);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static String tr(String key) {
        return StatCollector.translateToLocal("terminal." + key);
    }
}
