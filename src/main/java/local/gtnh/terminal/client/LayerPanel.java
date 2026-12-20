package local.gtnh.terminal.client;

import local.gtnh.terminal.client.ProjectionLayers.Mode;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;

final class LayerPanel extends ProjectionPage {
    private static final Mode[] MODES = {Mode.SINGLE, Mode.RANGE, Mode.NEGATIVE, Mode.POSITIVE};
    private final ProjectionLayers layers;
    private boolean dragging;

    LayerPanel(ProjectionScreen screen, WorldProjection view) {
        super(screen,view);
        layers = view.layers();
    }

    @Override String title() { return tr("layers"); }

    @Override void build() {
        for (int i=0;i<3;i++) add(20+i,7+i*46,28,42,"XYZ".substring(i,i+1));
        for (int i=0;i<4;i++) add(23+i,7+(i%2)*69,60+(i/2)*20,65,"");
        add(27,7,101,20,"-");
        add(28,121,101,20,"+");
        add(29,7,146,41,tr("layerFirst"));
        add(30,50,146,48,tr("layerCore"));
        add(31,100,146,41,tr("layerLast"));
        add(32,7,166,134,tr("layerFull"));
        add(33,7,186,134,tr("backPosition"));
        add(15,7,206,134,tr("keepPosition"));
    }

    @Override void update() {
        for (int i=0;i<3;i++) button(20+i).selected = layers.axis() == i;
        for (int i=0;i<4;i++) {
            button(23+i).displayString = layers.modeLabel(MODES[i]);
            button(23+i).selected = layers.mode() == MODES[i];
        }
        button(32).selected = layers.full();
        button(27).enabled = layers.current() > (layers.end() ? layers.start() : 1);
        button(28).enabled = layers.current() < (layers.range() && !layers.end() ? layers.finish() : layers.total());
    }

    @Override void press(int id) {
        if (id >= 20 && id <= 22) layers.axis(id-20);
        else if (id >= 23 && id <= 26) layers.mode(MODES[id-23]);
        else switch (id) {
            case 27: case 28: step(id == 27 ? -1 : 1); return;
            case 29: jump(1); return;
            case 30: jump(layers.controller()); return;
            case 31: jump(layers.total()); return;
            case 32: layers.mode(Mode.FULL); break;
            case 33: back(); return;
            default: return;
        }
        view.refreshLayers();
    }

    private void jump(int n) {
        if (layers.range()) {
            if (n < layers.start()) layers.editEnd(false);
            if (n > layers.finish()) layers.editEnd(true);
        }
        set(n);
    }

    private void set(int n) {
        int old = layers.current();
        boolean full = layers.full();
        layers.set(n);
        if (full || old != layers.current()) view.refreshLayers();
    }

    private void step(int delta) { set(layers.current()+delta*(GuiScreen.isShiftKeyDown() ? 5 : 1)); }

    @Override boolean click(int x, int y) {
        dragging = false;
        if (x < 7 || x >= 141) return false;
        if (y >= 101 && y < 119 && x >= 30 && x < 118) {
            layers.editEnd(x >= 74);
            edit(layers.end() ? 78 : 30,101,layers.range() ? 40 : 88,layers.current(),this::set);
            return true;
        }
        if (y >= 120 && y < 134) {
            dragging = true;
            if (layers.range()) {
                int a = slider(layers.start()), b = slider(layers.finish());
                layers.editEnd(a == b ? x >= b : Math.abs(x-b) < Math.abs(x-a));
            }
            drag(x);
            return true;
        }
        return false;
    }

    @Override void drag(int x) {
        if (!dragging) return;
        if (layers.range() && layers.start() == layers.finish()) layers.editEnd(x >= slider(layers.start()));
        set(1 + Math.round((layers.total()-1) * Math.max(0,Math.min(122,x-13)) / 122f));
    }

    @Override boolean wheel(int x, int y, int delta) {
        if (x < 7 || x >= 141 || y < 101 || y >= 134) return false;
        if (layers.range() && y < 119 && x >= 30 && x < 118) layers.editEnd(x >= 74);
        step(delta);
        return true;
    }

    private int slider(int layer) { return 13 + Math.round(122f * (layer-1) / Math.max(1,layers.total()-1)); }

    @Override void draw(TerminalTheme theme) {
        int color = theme.panel.text;
        screen.center(tr("layerAxis" + layers.axis()) + "  ·  " + layers.total() + " " + tr("layerCount"),7,49,134,color);
        if (layers.range()) {
            field(theme,30,101,40,Integer.toString(layers.start()));
            field(theme,78,101,40,Integer.toString(layers.finish()));
            screen.center("-",70,106,8,color);
            int x = layers.end() ? 82 : 34;
            Gui.drawRect(x,116,x+32,117,0xff000000 | theme.field.text);
        } else field(theme,30,101,88,layers.current() + " / " + layers.total());
        theme.field.drawFramed(mc,8,123,132,8);
        if (layers.range()) theme.normal.drawFramed(mc,slider(layers.end() ? layers.start() : layers.finish())-5,121,10,12);
        int thumb = slider(layers.current());
        theme.normal.drawFramed(mc,thumb-5,121,10,12);
        Gui.drawRect(thumb-1,124,thumb+1,130,0xff000000 | theme.normal.text);
        screen.center(layers.coordinates(view.coordinate(layers.axis())),7,135,134,color);
    }

    @Override String tip(int x, int y) {
        if (x < 7 || x >= 141) return null;
        if (y >= 101 && y < 119) return tr(layers.range() ? "layerRangeTip" : "layerInputTip");
        if (y >= 120 && y < 134) return tr("layerSlideTip");
        return null;
    }
}
