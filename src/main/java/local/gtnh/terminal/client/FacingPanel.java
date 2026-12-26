package local.gtnh.terminal.client;

/** Vertical directions are explicit choices. Keyboard turns remain horizontal. */
final class FacingPanel extends ProjectionPage {
    FacingPanel(ProjectionScreen screen,WorldProjection view) { super(screen,view); }
    @Override String title() { return tr("chooseFace"); }
    @Override void build() {
        for (int i=0;i<6;i++) add(57+i,7+(i%2)*69,45+(i/2)*23,65,tr("projectFace"+i));
        add(55,7,185,134,tr("backPosition"));
        add(15,7,206,134,tr("keepPosition"));
    }
    @Override void update() {
        for (int i=0;i<6;i++) {
            button(57+i).enabled = view.canFace(i);
            button(57+i).selected = view.facingIndex()==i;
        }
    }
    @Override void press(int id) {
        if (id>=57 && id<=62) view.selectFace(id-57);
        back();
    }
    @Override boolean click(int x,int y) { return false; }
    @Override void draw(TerminalTheme theme) {
        int color=theme.panel.text;
        screen.center(view.title(),7,28,134,color);
        int y=123;
        for (Object line:mc.fontRenderer.listFormattedStringToWidth(tr("faceHelp"),130)) {
            screen.center((String)line,8,y,132,color);
            y+=11;
        }
    }
}
