package local.gtnh.terminal.client;

import java.util.Arrays;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.common.util.ForgeDirection;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/** Only controls. Vanilla keeps rendering the player's own view and the world-last projection. */
final class ProjectionScreen extends GuiScreen {
    private static final int WIDTH = 148, HEIGHT = 232;
    private static final ForgeDirection[] MOVES = {ForgeDirection.WEST, ForgeDirection.EAST,
        ForgeDirection.DOWN, ForgeDirection.UP, ForgeDirection.NORTH, ForgeDirection.SOUTH};
    private final WorldProjection view;
    final TerminalButton[] controls = new TerminalButton[64];
    private ProjectionPage page, nextPage;
    private boolean dispatching, changingPage;
    private int left, top;
    private float scale;

    ProjectionScreen(WorldProjection view) { this(view,false); }

    ProjectionScreen(WorldProjection view, boolean resumeAlignment) {
        this.view = view;
        if (resumeAlignment) page = new AlignmentPanel(this,view);
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void initGui() {
        scale = Math.min(1f, Math.min((width/2f - 9)/WIDTH, (height - 8f)/HEIGHT));
        left = width - Math.round(WIDTH * scale) - 4;
        top = (height - Math.round(HEIGHT * scale))/2;
        show(page);
    }

    void show(ProjectionPage next) {
        // GuiScreen walks the live button list until the end. A transition must not click the new page too.
        if (dispatching) {
            nextPage = next;
            changingPage = true;
            return;
        }
        page = next;
        buttonList.clear();
        Arrays.fill(controls,null);
        if (page == null) main();
        else page.build();
        add(16,120,6,21,"×");
        refresh();
    }

    private void main() {
        for (int i=0; i<3; i++) {
            add(2*i, 7, 29 + i*19, 41, tr("move" + (2*i)));
            add(2*i+1, 100, 29 + i*19, 41, tr("move" + (2*i+1)));
        }
        add(6,7,86,21,"<");
        add(7,120,86,21,">");
        add(8,7,105,41,"-90°");
        add(9,100,105,41,"+90°");
        add(10,50,105,48,tr("flip"));
        add(11,7,124,65,tr("restorePose"));
        add(12,76,124,65,tr("follow"));
        add(17,7,144,65,tr("layers"));
        add(18,76,144,65,tr("align"));
        add(13,7,185,65,tr("onlyController"));
        add(14,76,185,65,tr("placeBuild"));
        add(15,7,206,134,tr("keepPosition"));
    }

    @SuppressWarnings("unchecked")
    TerminalButton add(int id, int x, int y, int w, String label) {
        TerminalButton b = new TerminalButton(id, left + Math.round(x*scale), top + Math.round(y*scale),
            w, 18, label, false, scale);
        controls[id] = b;
        buttonList.add(b);
        return b;
    }

    private void refresh() {
        if (view.layers() == null) return;
        for (TerminalButton b : controls) if (b != null) b.enabled = !view.pending();
        if (page == null) {
            controls[10].selected = view.mirrored();
            controls[10].enabled = !view.pending() && view.canMirror();
            controls[13].enabled = view.ready();
            controls[14].enabled = view.ready() && view.canBuild();
            controls[17].selected = !view.layers().full();
            controls[18].selected = view.alignment.plan != null;
        } else if (!view.pending()) page.update();
        if (controls[15] != null) controls[15].enabled = true;
        controls[16].enabled = true;
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (!button.enabled) return;
        int id = button.id;
        if (id == 15 || id == 16) {
            if (page instanceof AlignmentPanel) view.alignment.cancel();
            mc.displayGuiScreen(null);
            return;
        }
        if (page != null) page.press(id);
        else if (id < 6) view.move(MOVES[id]);
        else switch (id) {
            case 6: case 7: view.cycle(id == 6 ? -1 : 1); break;
            case 8: case 9: view.turn(id == 8 ? -1 : 1); break;
            case 10: view.flip(); break;
            case 11: view.reset(); break;
            case 12: view.follow(); mc.displayGuiScreen(null); return;
            case 13: case 14: view.confirm(id == 14); break;
            case 17: show(new LayerPanel(this,view)); break;
            case 18: view.alignment.enter(); show(new AlignmentPanel(this,view)); break;
            default: return;
        }
        refresh();
    }

    @Override protected void keyTyped(char c, int key) {
        if (page != null && page.key(c,key)) { refresh(); return; }
        if (Keyboard.isRepeatEvent()) return;
        if (key == Keyboard.KEY_ESCAPE) {
            if (page == null || view.pending()) mc.displayGuiScreen(null);
            else page.back();
        } else if (!view.pending()) {
            if (key == Keyboard.KEY_TAB) view.cycle(isShiftKeyDown() ? -1 : 1);
            else view.layerKey(key);
            refresh();
        }
    }

    private int local(int value, int origin) { return (int)Math.floor((value-origin)/scale); }

    @Override protected void mouseClicked(int x, int y, int button) {
        if (page != null && !view.pending()) {
            page.submit();
            if (button == 0 && page.click(local(x,left),local(y,top))) { refresh(); return; }
        }
        if (button == 1 && isShiftKeyDown()) {
            view.confirm(view.canBuild());
            refresh();
        } else if (button == 2 && !view.pending()) {
            view.flip();
            refresh();
        } else {
            dispatching = true;
            try {
                super.mouseClicked(x,y,button);
            } finally {
                dispatching = false;
                if (changingPage) {
                    changingPage = false;
                    show(nextPage);
                    nextPage = null;
                }
            }
        }
    }

    @Override protected void mouseClickMove(int x, int y, int button, long time) {
        if (button == 0 && page != null && !view.pending()) page.drag(local(x,left));
        super.mouseClickMove(x,y,button,time);
    }

    @Override public void handleMouseInput() {
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && !view.pending()) {
            int x = Mouse.getEventX()*width/mc.displayWidth;
            int y = height - Mouse.getEventY()*height/mc.displayHeight - 1;
            scroll(x,y,Integer.signum(wheel));
        }
        super.handleMouseInput();
    }

    boolean scroll(int x, int y, int step) {
        if (page != null) page.submit();
        boolean handled = page != null && page.wheel(local(x,left),local(y,top),step);
        if (!handled) view.turn(step);
        refresh();
        return handled;
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partial) {
        if (view.layers() == null) return;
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
                if (page == null) drawMain(theme.panel.text);
                else {
                    line(page.title(),8,11,108,theme.panel.text);
                    page.draw(theme);
                }
            } finally { GL11.glPopMatrix(); }
            super.drawScreen(mouseX,mouseY,partial);
            if (page != null) {
                String tip = page.tip(local(mouseX,left),local(mouseY,top));
                if (tip != null) drawHoveringText(fontRendererObj.listFormattedStringToWidth(tip,126),
                    mouseX,mouseY,fontRendererObj);
            }
        } finally { GL11.glPopAttrib(); }
    }

    private void drawMain(int color) {
        line(view.title(),8,7,107,color);
        line(tr("pinned") + "  ·  " + view.facingLabel() + (view.mirrored() ? "  " + tr("mirrored") : ""),
            8,18,109,color);
        for (int i=0;i<3;i++) center("XYZ".charAt(i) + " " + view.coordinate(i),49,34+19*i,50,color);
        center(view.pivotLabel(),29,91,90,color);
        String status = !view.canBuild() && view.ready() ? tr("onlyMode")
            : EnumChatFormatting.getTextWithoutFormattingCodes(view.status());
        java.util.List<?> lines = fontRendererObj.listFormattedStringToWidth(status,132);
        for (int i=0;i<Math.min(2,lines.size());i++)
            center((String)lines.get(i),8,lines.size()>1 ? 165+i*9 : 170,132,color);
    }

    void center(String label, int x, int y, int max, int color) {
        int w = fontRendererObj.getStringWidth(label);
        if (w <= max) line(label,x+(max-w)/2,y,max,color);
        else {
            GL11.glPushMatrix();
            GL11.glTranslatef(x,y,0);
            GL11.glScalef(max/(float)w,1,1);
            fontRendererObj.drawString(label,0,0,color);
            GL11.glPopMatrix();
        }
    }

    void line(String label,int x,int y,int max,int color) {
        fontRendererObj.drawString(fontRendererObj.trimStringToWidth(label,max),x,y,color);
    }

    private static String tr(String key) { return WorldProjection.tr(key); }
}
