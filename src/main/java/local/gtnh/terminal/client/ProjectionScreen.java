package local.gtnh.terminal.client;

import java.util.Arrays;
import local.gtnh.terminal.ProjectionBounds;
import net.minecraft.util.StatCollector;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.common.util.ForgeDirection;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.Display;

/** Only controls. Vanilla keeps rendering the player's own view and the world-last projection. */
final class ProjectionScreen extends GuiScreen {
    private static final int WIDTH = 148, HEIGHT = 232;
    private static final ForgeDirection[] MOVES = {ForgeDirection.WEST, ForgeDirection.EAST,
        ForgeDirection.DOWN, ForgeDirection.UP, ForgeDirection.NORTH, ForgeDirection.SOUTH};
    private final WorldProjection view;
    final TerminalButton[] controls = new TerminalButton[96];
    private ProjectionPage page, nextPage;
    private boolean dispatching, changingPage;
    private int left, top;
    private float scale;
    private static final int ROW = 39, FIELD = 40, FIELD_WIDTH = 68;
    private GuiTextField coordinate;
    private int editingAxis;
    private boolean invalid;
    private final int[] pressed = new int[6];
    private final ProjectionHandles handles;
    private boolean looking;
    private int cursorX, cursorY;

    ProjectionScreen(WorldProjection view) { this(view,false); }

    ProjectionScreen(WorldProjection view, boolean resumeAlignment) {
        this.view = view;
        handles = new ProjectionHandles(view);
        if (resumeAlignment && view.heightEditor!=null) {
            page = new HeightPanel(this,view.heightEditor);
            view.heightEditor=null;
        } else if (resumeAlignment) page = new AlignmentPanel(this,view);
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void initGui() {
        releaseMouse();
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
        handles.release();
        page = next;
        buttonList.clear();
        Arrays.fill(controls,null);
        if (page == null) main();
        else page.build();
        add(16,120, page==null?1:6,21,"×");
        refresh();
    }

    private void main() {
        add(19,7,19,43,view.facingLabel());
        add(56,52,19,42,tr("floating"));
        add(64,96,19,45,tr("drag"));
        for (int i=0; i<3; i++) {
            add(2*i, 7, ROW + i*19, 31, tr("move" + (2*i)));
            add(2*i+1, 110, ROW + i*19, 31, tr("move" + (2*i+1)));
        }
        add(6,7,96,21,"<");
        add(7,120,96,21,">");
        add(8,7,115,41,"-90°");
        add(9,100,115,41,"+90°");
        add(10,50,115,48,tr("flip"));
        add(11,7,134,40,tr("restorePose"));
        add(12,49,134,48,tr("follow"));
        add(65,99,134,42,tr("heightTool"));
        add(17,7,153,65,tr("layers"));
        add(18,76,153,65,tr("align"));
        add(13,7,191,65,tr("onlyController"));
        add(14,76,191,65,tr("placeBuild"));
        add(66,7,210,65,tr("billTitle"));
        add(15,76,210,65,tr("collapse"));
    }

    @SuppressWarnings("unchecked")
    TerminalButton add(int id, int x, int y, int w, String label) {
        TerminalButton b = new TerminalButton(id, left + Math.round(x*scale), top + Math.round(y*scale),
            w, 18, label, id==19, scale);
        controls[id] = b;
        buttonList.add(b);
        return b;
    }

    private void refresh() {
        if (view.layers() == null) return;
        for (TerminalButton b : controls) if (b != null) b.enabled = !view.pending();
        if (page == null) {
            controls[19].displayString = view.facingLabel();
            controls[56].selected = view.floating();
            controls[64].selected = view.handles;
            controls[66].enabled = !view.pending() && view.canBuild();
            controls[10].selected = view.mirrored();
            controls[10].enabled = !view.pending() && view.canMirror();
            controls[13].enabled = !invalid && view.ready();
            controls[14].enabled = !invalid && view.ready() && view.canBuild();
            controls[17].selected = !view.layers().full();
            controls[18].selected = view.alignment.plan != null;
            controls[18].displayString = tr(!controls[18].selected && view.remembered != null ? "alignResume" : "align");
        } else if (!view.pending()) page.update();
        if (controls[15] != null) controls[15].enabled = true;
        controls[16].enabled = true;
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (!button.enabled) return;
        int id = button.id;
        if (id == 15 || id == 16) {
            if (page instanceof AlignmentPanel) view.alignment.cancel();
            if (page instanceof HeightPanel) page.back();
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
            case 19: show(new FacingPanel(this,view)); break;
            case 56: view.toggleFloating(); break;
            case 64: view.handles = !view.handles; break;
            case 65: show(new HeightPanel(this,view)); break;
            case 66: openBill(); break;
            default: return;
        }
        refresh();
    }

    @Override protected void keyTyped(char c, int key) {
        if (looking || handles.dragging()) {
            if (key==Keyboard.KEY_ESCAPE) { handles.cancel(); releaseMouse(); }
            return;
        }
        if (coordinate != null) {
            if (key == Keyboard.KEY_ESCAPE) finishCoordinate();
            else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) submitCoordinate();
            else if (key == Keyboard.KEY_TAB) {
                if (submitCoordinate()) editCoordinate((editingAxis+(isShiftKeyDown()?2:1))%3);
            } else if (coordinate.textboxKeyTyped(c,key)) invalid = false;
            refresh();
            return;
        }
        if (page != null && page.key(c,key)) { refresh(); return; }
        if (Keyboard.isRepeatEvent()) return;
        if (key != Keyboard.KEY_NONE && key == mc.gameSettings.keyBindInventory.getKeyCode()) {
            view.inventory(this);
            return;
        }
        if (key == Keyboard.KEY_ESCAPE) {
            if (page == null || view.pending()) mc.displayGuiScreen(null);
            else page.back();
        } else if (!view.pending()) {
            view.shortcut(key,isShiftKeyDown());
            refresh();
        }
    }

    void editCoordinate(int axis) {
        editingAxis=axis;
        invalid=false;
        coordinate=new NumericField(fontRendererObj,FIELD+14,ROW+axis*19+5,FIELD_WIDTH-17,10,true);
        coordinate.setEnableBackgroundDrawing(false);
        coordinate.setMaxStringLength(96);
        coordinate.setText(Integer.toString(view.coordinate(axis)));
        coordinate.setFocused(true);
        coordinate.setSelectionPos(0);
        movement(false);
    }

    private void finishCoordinate() {
        coordinate.setFocused(false);
        coordinate=null;
        invalid=false;
    }

    private boolean submitCoordinate() {
        if (coordinate == null) return true;
        try {
            int[] target=CoordinateInput.resolve(coordinate.getText(),editingAxis,
                new int[]{view.coordinate(0),view.coordinate(1),view.coordinate(2)},view.maxY());
            view.position(target[0],target[1],target[2]);
            finishCoordinate();
            return true;
        } catch (NumberFormatException | ArithmeticException badCoordinate) {
            invalid=true;
            return false;
        }
    }

    private int fieldAt(int x, int y) {
        return x>=FIELD && x<FIELD+FIELD_WIDTH && y>=ROW && y<ROW+56 ? (y-ROW)/19 : -1;
    }

    private int local(int value, int origin) { return (int)Math.floor((value-origin)/scale); }

    @Override public void updateScreen() {
        if (coordinate != null) coordinate.updateCursorCounter();
        if (!Display.isActive()) releaseMouse();
        movement(Display.isActive());
        if (page!=null) page.tick();
    }

    // Poll only the movement bindings. Enabling all gameplay input would also drop items or attack.
    private void movement(boolean focused) {
        boolean walk = focused && mc.currentScreen == this && coordinate == null && (page == null || !page.editing());
        GameSettings s = mc.gameSettings;
        moveKey(0,s.keyBindForward,walk);
        moveKey(1,s.keyBindBack,walk);
        moveKey(2,s.keyBindLeft,walk);
        moveKey(3,s.keyBindRight,walk);
        moveKey(4,s.keyBindJump,walk);
        moveKey(5,s.keyBindSneak,walk && !handles.dragging());
    }

    private void moveKey(int index, KeyBinding binding, boolean walk) {
        int key = binding.getKeyCode();
        int next = walk && key>0 && key<Keyboard.KEYBOARD_SIZE && Keyboard.isKeyDown(key) ? key : 0;
        if (pressed[index] != 0 && pressed[index] != next) KeyBinding.setKeyBindState(pressed[index],false);
        if (next != 0) KeyBinding.setKeyBindState(next,true);
        pressed[index] = next;
    }

    @Override public void onGuiClosed() {
        releaseMouse();
        movement(false);
        if (coordinate != null) finishCoordinate();
        if (page != null) page.stopEditing();
        super.onGuiClosed();
    }

    @Override protected void mouseClicked(int x, int y, int button) {
        if (looking || handles.dragging()) return;
        if (button==1 && !isShiftKeyDown() && x<left && coordinate==null && (page==null || !page.editing())) {
            startLook();
            return;
        }
        if (page == null && !view.pending()) {
            int a = fieldAt(local(x,left),local(y,top));
            if (coordinate != null && a == editingAxis && button==0) {
                coordinate.mouseClicked(local(x,left),local(y,top),button);
                return;
            }
            boolean wasEditing = coordinate != null;
            if (!submitCoordinate()) return;
            if (button==0 && a>=0) { editCoordinate(a); return; }
            if (wasEditing && button!=0) return;
            if (button==0 && x<left && view.handles && handles.press(this,x,y)) return;
        }
        if (page != null && !view.pending()) {
            page.submit();
            if (button == 0 && page.click(local(x,left),local(y,top))) { refresh(); return; }
        }
        if (button == 1 && isShiftKeyDown() && (page == null || page instanceof LayerPanel)) {
            view.confirm(view.canBuild());
            refresh();
        } else if (button == 2 && !view.pending()) {
            view.middleClick(isShiftKeyDown());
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
        if (button==0 && handles.dragging()) { handles.move(x,y); return; }
        if (button == 0 && page != null && !view.pending()) page.drag(local(x,left));
        super.mouseClickMove(x,y,button,time);
    }

    private void openBill() { /* BILL_PAGE */ }

    private void startLook() {
        cursorX=Mouse.getX();
        cursorY=Mouse.getY();
        looking=true;
        Mouse.setGrabbed(true);
    }

    private void turnCamera(int dx,int dy) {
        if (!looking || mc.thePlayer==null) return;
        float f=mc.gameSettings.mouseSensitivity*.6f+.2f;
        float multiplier=8*f*f*f;
        mc.thePlayer.setAngles(dx*multiplier,dy*multiplier*(mc.gameSettings.invertMouse?-1:1));
    }

    private void releaseMouse() {
        handles.release();
        if (!looking) return;
        looking=false;
        Mouse.setGrabbed(false);
        Mouse.setCursorPosition(cursorX,cursorY);
    }

    void projectHandles() {
        if (page==null && view.handles && !view.pending()) handles.project(width,height,left);
    }

    @Override public void handleMouseInput() {
        if (looking) {
            if (Mouse.getEventButton()==1 && !Mouse.getEventButtonState() || !Display.isActive()) releaseMouse();
            else if (Mouse.getEventButton()<0) turnCamera(Mouse.getEventDX(),Mouse.getEventDY());
            return;
        }
        if (handles.dragging() && Mouse.getEventButton()==0 && !Mouse.getEventButtonState()) handles.release();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && !view.pending()) {
            int x = Mouse.getEventX()*width/mc.displayWidth;
            int y = height - Mouse.getEventY()*height/mc.displayHeight - 1;
            scroll(x,y,Integer.signum(wheel));
        }
        super.handleMouseInput();
    }

    boolean scroll(int x, int y, int step) {
        if (looking || handles.dragging() || view.pending()) return false;
        if (page==null) {
            int axis=fieldAt(local(x,left),local(y,top));
            if (axis<0 || !submitCoordinate()) return false;
            int delta=step*(isCtrlKeyDown()?16:isShiftKeyDown()?5:1);
            view.coordinate(axis,view.clamp(axis,view.coordinate(axis)+delta));
            refresh();
            return true;
        }
        if (page.editing()) return false;
        boolean handled = page.wheel(local(x,left),local(y,top),step);
        refresh();
        return handled;
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partial) {
        if (view.layers() == null) return;
        refresh();
        if (looking) mouseX=mouseY=-1;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        GL11.glDisable(GL11.GL_FOG);
        try {
            if (view.handles && page==null && coordinate==null && !view.pending() && !looking)
                handles.draw(mouseX,mouseY,left);
            GL11.glPushMatrix();
            GL11.glTranslatef(left,top,0);
            GL11.glScalef(scale,scale,1);
            try {
                TerminalTheme theme = TerminalTheme.current();
                theme.panel.draw(mc,0,0,WIDTH,HEIGHT);
                if (page == null) drawMain(theme.panel.text);
                else {
                    line(page.title(),8,11,controls[63] != null && controls[63].visible ? 71 : 108,theme.panel.text);
                    page.draw(theme);
                }
            } finally { GL11.glPopMatrix(); }
            super.drawScreen(mouseX,mouseY,partial);
            if (page!=null) page.overlay(mouseX,mouseY);
            if (coordinate == null && !looking && !handles.dragging()) {
                int x=local(mouseX,left), y=local(mouseY,top);
                String tip = page != null ? page.tip(x,y) : fieldAt(x,y)>=0 ? positionTip(fieldAt(x,y))
                    : y>=19 && y<37 && x>=52 && x<94 ? tr("airTip")
                    : y>=19 && y<37 && x>=96 && x<141 ? tr("dragTip")
                    : y>=134 && y<152 && x>=99 && x<141 ? tr("heightTip")
                    : y>=210 && y<228 && x>=7 && x<73 ? tr("billTip")
                    : x>=7 && x<118 && y>=4 && y<18 ? tr("lookHelp")
                    : y>=153 && y<171 && x>=76 && x<141 ? alignmentTip() : null;
                if (tip != null) drawHoveringText(fontRendererObj.listFormattedStringToWidth(tip,126),
                    mouseX,mouseY,fontRendererObj);
            }
        } finally { GL11.glPopAttrib(); }
    }

    private String alignmentTip() {
        String label = view.alignment.rememberedLabel();
        return label == null ? tr("alignTip") : StatCollector.translateToLocalFormatted("terminal.alignSaved",label);
    }

    private String positionTip(int axis) {
        ProjectionBounds box=view.layers().bounds();
        int origin=view.coordinate(axis);
        return StatCollector.translateToLocalFormatted("terminal.positionSpan","XYZ".charAt(axis),box.size(axis))
            + "\n" + tr("alignEdge"+(axis*2)) + " " + (origin+box.min(axis))
            + "   " + tr("alignEdge"+(axis*2+1)) + " " + (origin+box.max(axis))
            + "\n" + tr("positionTip");
    }

    private void drawMain(int color) {
        line(view.title(),8,7,107,color);
        TerminalTheme theme=TerminalTheme.current();
        for (int i=0;i<3;i++) {
            int y=ROW+i*19;
            theme.field.drawFramed(mc,FIELD,y,FIELD_WIDTH,18);
            line("XYZ".substring(i,i+1),FIELD+4,y+5,9,theme.field.text);
            if (coordinate != null && editingAxis == i) {
                coordinate.setTextColor(theme.field.text);
                coordinate.drawTextBox();
            } else center(Integer.toString(view.coordinate(i)),FIELD+12,y+5,FIELD_WIDTH-15,theme.field.text);
        }
        center(view.pivotLabel(),29,101,90,color);
        String status = looking ? tr("looking") : invalid ? tr("positionInvalid") : coordinate != null ? tr("positionKeys")
            : !view.canBuild() && view.ready() ? tr("onlyMode")
            : EnumChatFormatting.getTextWithoutFormattingCodes(view.status());
        java.util.List<?> lines = fontRendererObj.listFormattedStringToWidth(status,132);
        for (int i=0;i<Math.min(2,lines.size());i++)
            center((String)lines.get(i),8,lines.size()>1 ? 172+i*9 : 176,132,color);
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
