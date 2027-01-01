package local.gtnh.terminal.client;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiTextField;

/** Let the native editor consume LWJGL3ify's text buffer once, including batched characters. */
final class NumericField extends GuiTextField {
    private final boolean expression;

    NumericField(FontRenderer font, int x, int y, int width, int height, boolean signed) {
        super(font,x,y,width,height);
        this.expression = signed;
    }

    @Override public void writeText(String text) {
        if (expression) {
            text = text.replace('，',',').replace('；',';').replace('−','-').replaceAll("\\s+"," ").trim();
            if (text.length() + getText().length() - getSelectedText().length() > 96) return;
        }
        for (int i=0; i<text.length(); i++) {
            char c=text.charAt(i);
            if ((c<'0' || c>'9') && !(expression && " ~+-*/(),;".indexOf(c)>=0)) return;
        }
        super.writeText(text);
    }
}
