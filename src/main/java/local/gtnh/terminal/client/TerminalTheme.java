package local.gtnh.terminal.client;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** Draws with the installed UI textures and derives readable text from their active pixels. */
final class TerminalTheme {
    // DarkTextFix brightens vanilla gray in containers even when the active panel is light.
    // Its reserved pure black stays dark. Dark panels still choose white below.
    private static final int VANILLA_LABEL = TerminalTheme.class.getClassLoader()
        .getResource("darktext/DarkTextHelper.class") == null ? 0x404040 : 0;
    private static final int VANILLA_BUTTON_TEXT = 0xe0e0e0;
    private static final int VANILLA_DISABLED_TEXT = 0xa0a0a0;
    private static final int VANILLA_HOVER_TEXT = 0xffffa0;
    private static final ResourceLocation PANEL =
        new ResourceLocation("modularui2", "textures/gui/background/background.png");
    private static final ResourceLocation FIELD =
        new ResourceLocation("modularui2", "textures/gui/background/display.png");

    private static TerminalTheme current;

    final Surface panel, field, normal, hover, disabled;
    final int divider;

    static void register() {
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager())
            .registerReloadListener(resources -> current = new TerminalTheme(resources));
    }

    static TerminalTheme current() {
        return current;
    }

    private TerminalTheme(IResourceManager resources) {
        panel = new Surface(resources, PANEL, 176, 166, 0xc6c6c6, VANILLA_LABEL, false);
        field = new Surface(resources, FIELD, 143, 75, 0, VANILLA_BUTTON_TEXT, false);
        normal = button(resources, "normal", 0x6f6f6f, VANILLA_BUTTON_TEXT, false);
        hover = button(resources, "hovered", 0x7e88bf, VANILLA_HOVER_TEXT, false);
        disabled = button(resources, "disabled", 0x3d3d3d, VANILLA_DISABLED_TEXT, true);
        divider = 0xff000000 | mix(panel.fill, panel.text, 24);
    }

    private static Surface button(IResourceManager resources, String state, int fill, int preferred, boolean disabled) {
        ResourceLocation texture =
            new ResourceLocation("modularui", "textures/gui/widgets/vanilla_button_" + state + ".png");
        return new Surface(resources, texture, 20, 20, fill, preferred, disabled);
    }

    static final class Surface {
        private final ResourceLocation texture;
        private final int width, height;
        final int fill, text, pressedText;
        final boolean shadow;

        private Surface(IResourceManager resources, ResourceLocation texture, int defaultWidth,
            int defaultHeight, int defaultFill, int preferredText, boolean disabled) {
            this.texture = texture;
            BufferedImage image = read(resources, texture);
            width = image == null ? defaultWidth : image.getWidth();
            height = image == null ? defaultHeight : image.getHeight();
            fill = image == null ? defaultFill : image.getRGB(width / 2, height / 2) & 0xffffff;
            text = readable(fill, preferredText, disabled ? 3.0 : 4.5);
            pressedText = disabled ? readable(fill, VANILLA_BUTTON_TEXT, 4.5) : text;
            shadow = luminance(text) > luminance(fill);
        }

        void draw(Minecraft mc, int x, int y, int w, int h) {
            bind(mc);
            Gui.func_152125_a(x, y, 0, 0, width, height, w, h, width, height);
        }

        void drawFramed(Minecraft mc, int x, int y, int w, int h) {
            bind(mc);
            int edgeX = Math.min(width / 3, 3);
            int edgeY = Math.min(height / 3, 3);
            int[] u = {0, edgeX, width - edgeX, width};
            int[] v = {0, edgeY, height - edgeY, height};
            int[] xx = {x, x + 3, x + w - 3, x + w};
            int[] yy = {y, y + 3, y + h - 3, y + h};
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 3; col++) {
                    Gui.func_152125_a(xx[col], yy[row], u[col], v[row], u[col + 1] - u[col],
                        v[row + 1] - v[row], xx[col + 1] - xx[col], yy[row + 1] - yy[row], width, height);
                }
            }
        }

        private void bind(Minecraft mc) {
            GL11.glColor4f(1, 1, 1, 1);
            mc.getTextureManager().bindTexture(texture);
        }
    }

    private static BufferedImage read(IResourceManager resources, ResourceLocation texture) {
        try (InputStream stream = resources.getResource(texture).getInputStream()) {
            return ImageIO.read(stream);
        } catch (IOException missingTexture) {
            return null;
        }
    }

    private static int readable(int fill, int preferred, double minimumContrast) {
        double background = luminance(fill);
        double foreground = luminance(preferred);
        if ((Math.max(background, foreground) + 0.05) / (Math.min(background, foreground) + 0.05) >= minimumContrast) {
            return preferred;
        }
        return (background + 0.05) / 0.05 >= 1.05 / (background + 0.05) ? 0 : 0xffffff;
    }

    private static double luminance(int color) {
        return 0.2126 * linear(color >> 16 & 255) + 0.7152 * linear(color >> 8 & 255) + 0.0722 * linear(color & 255);
    }

    private static double linear(int component) {
        double srgb = component / 255.0;
        return srgb <= 0.04045 ? srgb / 12.92 : Math.pow((srgb + 0.055) / 1.055, 2.4);
    }

    private static int mix(int first, int second, int percent) {
        int result = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            result |= (((first >> shift & 255) * (100 - percent) + (second >> shift & 255) * percent) / 100) << shift;
        }
        return result;
    }
}
