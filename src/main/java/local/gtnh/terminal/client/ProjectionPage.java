package local.gtnh.terminal.client;

import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;

/** Child panels share the vanilla text editor and the same scaled, right-hand viewport. */
abstract class ProjectionPage {
    final ProjectionScreen screen;
    final WorldProjection view;
    final Minecraft mc = Minecraft.getMinecraft();
    private GuiTextField input;
    private int inputX;
    private boolean replace;
    private IntConsumer commit;

    ProjectionPage(ProjectionScreen screen, WorldProjection view) {
        this.screen = screen;
        this.view = view;
    }

    abstract String title();
    abstract void build();
    abstract void update();
    abstract void draw(TerminalTheme theme);
    abstract void press(int id);
    abstract boolean click(int x, int y);
    boolean wheel(int x, int y, int step) { return false; }
    void drag(int x) {}
    void back() { screen.show(null); }
    final boolean editing() { return input != null; }
    String tip(int x, int y) { return null; }

    final TerminalButton add(int id, int x, int y, int width, String label) {
        return screen.add(id,x,y,width,label);
    }
    final TerminalButton button(int id) { return screen.controls[id]; }
    static String tr(String key) { return WorldProjection.tr(key); }

    final void edit(int x, int y, int width, int value, IntConsumer submit) {
        inputX = x;
        input = new GuiTextField(mc.fontRenderer,x+4,y+5,width-8,10);
        input.setEnableBackgroundDrawing(false);
        input.setMaxStringLength(7);
        input.setText(Integer.toString(value));
        input.setFocused(true);
        input.setSelectionPos(0);
        replace = true;
        commit = submit;
    }

    final void field(TerminalTheme theme, int x, int y, int width, String text) {
        theme.field.drawFramed(mc,x,y,width,18);
        if (input != null && inputX == x) {
            input.setTextColor(theme.field.text);
            input.drawTextBox();
        } else screen.center(text,x,y+5,width,theme.field.text);
    }

    final void submit() {
        if (input == null) return;
        String value = input.getText();
        input = null;
        if (value.matches("[0-9]{1,7}")) commit.accept(Integer.parseInt(value));
    }

    final boolean key(char c, int key) {
        if (input == null) return false;
        if (key == Keyboard.KEY_ESCAPE) input = null;
        else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER || key == Keyboard.KEY_TAB) submit();
        else if (c >= '0' && c <= '9') {
            if (replace) input.setText(Character.toString(c));
            else input.writeText(Character.toString(c));
            replace = false;
        } else if (key == Keyboard.KEY_BACK || key == Keyboard.KEY_DELETE || key == Keyboard.KEY_LEFT
                || key == Keyboard.KEY_RIGHT || key == Keyboard.KEY_HOME || key == Keyboard.KEY_END || c == 1) {
            replace = false;
            input.textboxKeyTyped(c,key);
        }
        return true;
    }
}
