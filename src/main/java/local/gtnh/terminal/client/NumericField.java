package local.gtnh.terminal.client;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiTextField;

/** Let the native editor consume LWJGL3ify's text buffer once, including batched characters. */
final class NumericField extends GuiTextField {
    private final boolean signed;

    NumericField(FontRenderer font, int x, int y, int width, int height, boolean signed) {
        super(font,x,y,width,height);
        this.signed = signed;
    }

    @Override public void writeText(String text) {
        for (int i=0; i<text.length(); i++) {
            char c=text.charAt(i);
            if ((c<'0' || c>'9') && !(signed && c=='-' && i==0)) return;
        }
        super.writeText(text);
    }
}
