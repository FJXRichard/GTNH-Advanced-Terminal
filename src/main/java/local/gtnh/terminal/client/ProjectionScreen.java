package local.gtnh.terminal.client;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.common.util.ForgeDirection;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/** Only a control panel. Vanilla keeps rendering the player's world and the existing world-last projection. */
final class ProjectionScreen extends GuiScreen {
    private static final int WIDTH = 148, HEIGHT = 228;
    private static final ForgeDirection[] MOVES = {ForgeDirection.WEST, ForgeDirection.EAST,
        ForgeDirection.DOWN, ForgeDirection.UP, ForgeDirection.NORTH, ForgeDirection.SOUTH};
    private final WorldProjection view;
    private final TerminalButton[] controls = new TerminalButton[17];
    private int left, top;
    private float scale;

    ProjectionScreen(WorldProjection view) { this.view = view; }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void initGui() {
        scale = Math.min(1f, Math.min((width/2f - 9)/WIDTH, (height - 8f)/HEIGHT));
        left = width - Math.round(WIDTH * scale) - 4;
        top = (height - Math.round(HEIGHT * scale))/2;
        for (int i=0; i<3; i++) {
            add(2*i, 7, 31 + i*21, 41, tr("move" + (2*i)));
            add(2*i+1, 100, 31 + i*21, 41, tr("move" + (2*i+1)));
        }
        add(6,7,97,21,"<");
        add(7,120,97,21,">");
        add(8,7,118,41,"-90°");
        add(9,100,118,41,"+90°");
        add(10,50,118,48,tr("flip"));
        add(11,7,139,65,tr("restorePose"));
        add(12,76,139,65,tr("follow"));
        add(13,7,179,65,tr("onlyController"));
        add(14,76,179,65,tr("placeBuild"));
        add(15,7,201,134,tr("keepPosition"));
        add(16,120,6,21,"×");
        refresh();
    }

    @SuppressWarnings("unchecked")
    private void add(int id, int x, int y, int w, String label) {
        TerminalButton b = new TerminalButton(id, left + Math.round(x*scale), top + Math.round(y*scale),
            w, 18, label, false, scale);
        controls[id] = b;
        buttonList.add(b);
    }

    private void refresh() {
        for (TerminalButton b : controls) b.enabled = !view.pending();
        controls[10].selected = view.mirrored();
        controls[13].enabled = view.ready();
        controls[14].enabled = view.ready() && view.canBuild();
        controls[15].enabled = controls[16].enabled = true;
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (!button.enabled) return;
        int id = button.id;
        if (id < 6) view.move(MOVES[id]);
        else switch (id) {
            case 6: case 7: view.cycle(id == 6 ? -1 : 1); break;
            case 8: case 9: view.turn(id == 8 ? -1 : 1); break;
            case 10: view.flip(); break;
            case 11: view.reset(); break;
            case 12: view.follow(); mc.displayGuiScreen(null); break;
            case 13: case 14: view.confirm(id == 14); break;
            case 15: case 16: mc.displayGuiScreen(null); break;
            default: return;
        }
        refresh();
    }

    @Override protected void keyTyped(char c, int key) {
        if (Keyboard.isRepeatEvent()) return;
        if (key == Keyboard.KEY_ESCAPE || (key != 0 && key == WorldProjection.EDIT.getKeyCode())) {
            mc.displayGuiScreen(null);
        } else if (key == Keyboard.KEY_TAB && !view.pending()) view.cycle(isShiftKeyDown() ? -1 : 1);
    }

    @Override protected void mouseClicked(int x, int y, int button) {
        if (button >= 3 && button-100 == WorldProjection.EDIT.getKeyCode()) mc.displayGuiScreen(null);
        else if (button == 2 && !view.pending()) view.flip();
        else super.mouseClicked(x,y,button);
    }

    @Override public void handleMouseInput() {
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && !view.pending()) view.turn(Integer.signum(wheel));
        super.handleMouseInput();
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partial) {
        refresh();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        GL11.glDisable(GL11.GL_FOG);
        try {
            GL11.glPushMatrix();
            GL11.glTranslatef(left,top,0);
            GL11.glScalef(scale,scale,1);
            try {
                TerminalTheme theme = TerminalTheme.current();
                theme.panel.draw(mc,0,0,WIDTH,HEIGHT);
                line(view.title(),8,7,107,theme.panel.text);
                line(tr("pinned") + "  ·  " + view.facingLabel() + (view.mirrored() ? "  " + tr("mirrored") : ""),
                    8,18,109,theme.panel.text);
                for (int i=0;i<3;i++) {
                    String value = "XYZ".charAt(i) + " " + view.coordinate(i);
                    centered(value,36+21*i,50,theme.panel.text);
                }
                centered(view.pivotLabel(),102,90,theme.panel.text);
                String status = !view.canBuild() && view.ready() ? tr("onlyMode")
                    : net.minecraft.util.EnumChatFormatting.getTextWithoutFormattingCodes(view.status());
                java.util.List<?> lines = fontRendererObj.listFormattedStringToWidth(status,132);
                for (int i=0;i<Math.min(2,lines.size());i++)
                    centered((String)lines.get(i),lines.size()>1 ? 160+i*8 : 164,132,theme.panel.text);
            } finally { GL11.glPopMatrix(); }
            super.drawScreen(mouseX,mouseY,partial);
        } finally { GL11.glPopAttrib(); }
    }

    private void centered(String label, int y, int max, int color) {
        int width = fontRendererObj.getStringWidth(label);
        if (width <= max) line(label,(WIDTH-width)/2,y,max,color);
        else {
            GL11.glPushMatrix();
            GL11.glTranslatef((WIDTH-max)/2f,y,0);
            GL11.glScalef(max/(float)width,1,1);
            fontRendererObj.drawString(label,0,0,color);
            GL11.glPopMatrix();
        }
    }

    private void line(String label,int x,int y,int max,int color) {
        fontRendererObj.drawString(fontRendererObj.trimStringToWidth(label,max),x,y,color);
    }

    private static String tr(String key) { return WorldProjection.tr(key); }
}
