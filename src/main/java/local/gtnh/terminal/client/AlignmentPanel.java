package local.gtnh.terminal.client;

import local.gtnh.terminal.AlignmentPlan;
import local.gtnh.terminal.ProjectionBounds;
import net.minecraft.client.gui.GuiScreen;

final class AlignmentPanel extends ProjectionPage {
    private final AlignmentSession session;

    AlignmentPanel(ProjectionScreen screen, WorldProjection view) {
        super(screen,view);
        session = view.alignment;
    }

    @Override String title() { return session.label(); }

    @Override void build() {
        add(63,81,6,36,tr("alignForget"));
        add(84,7,28,32,tr("alignSurface"));
        add(34,41,28,32,tr("alignMachine"));
        add(35,75,28,32,tr("alignBlock"));
        add(36,109,28,32,tr("alignBox"));
        for (int i=0;i<6;i++) add(37+i,7+(i%3)*46,60+(i/3)*19,42,tr("alignSide"+i));
        add(43,7,99,65,"");
        add(44,76,99,65,"");
        add(45,7,119,18,"-");
        add(46,64,119,18,"+");
        for (int i=0;i<4;i++) add(47+i,7+i*19,139,18,Integer.toString(i));
        add(51,85,119,56,tr("alignSnap"));
        add(52,85,139,56,"");
        add(53,7,185,65,tr("alignApply"));
        add(54,76,185,65,tr("alignUndo"));
        add(55,7,206,134,tr("backPosition"));
    }

    @Override void update() {
        AlignmentPlan p = session.plan;
        button(63).visible = p != null;
        for (int i=37;i<=53;i++) {
            button(i).enabled = p != null;
            button(i).selected = false;
        }
        button(54).enabled = session.undoable();
        if (p == null) {
            button(43).displayString = tr("alignRule1");
            button(44).displayString = tr("alignRule2");
            button(52).displayString = tr("alignOff");
            return;
        }
        button(37+p.side).selected = true;
        for (int i=0;i<2;i++) {
            int a = p.cross(i);
            button(43+i).displayString = "XYZ".charAt(a) + " " + session.ruleLabel(a,p.rules[a]);
        }
        button(45).enabled = p.gap > 0;
        button(46).enabled = p.gap < 128;
        if (p.gap <= 3) button(47+p.gap).selected = true;
        button(51).selected = p.snap;
        button(52).enabled = p.snap;
        button(52).displayString = p.snap ? tr("alignRadius") + " " + p.radius : tr("alignOff");
    }

    @Override void press(int id) {
        AlignmentPlan p = session.plan;
        if (id==84) { session.choose(5); return; }
        if (id >= 34 && id <= 36) { session.choose(id-33); return; }
        if (id == 54) { session.undo(); screen.show(null); return; }
        if (id == 55) { back(); return; }
        if (id == 63) { session.forget(); screen.show(null); return; }
        if (p == null) return;
        if (id >= 37 && id <= 42) p.side = id-37;
        else if (id == 43 || id == 44)
            p.cycle(p.cross(id-43),view.layers().bounds(),view.face(),GuiScreen.isShiftKeyDown() ? -1 : 1);
        else if (id == 45 || id == 46) { gap(p.gap+(id == 45 ? -1 : 1)); return; }
        else if (id >= 47 && id <= 50) p.gap = id-47;
        else if (id == 51) p.snap = !p.snap;
        else if (id == 52) p.radius = (p.radius+1)%4;
        else if (id == 53) {
            session.apply();
            if (!session.editing()) screen.show(null);
            return;
        } else return;
        session.preview();
    }

    private void gap(int value) {
        if (session.plan == null) return;
        session.plan.gap = Math.max(0,Math.min(128,value));
        session.preview();
    }

    @Override boolean click(int x, int y) {
        if (session.plan == null || x < 27 || x >= 62 || y < 119 || y >= 137) return false;
        edit(27,119,35,session.plan.gap,this::gap);
        return true;
    }

    @Override boolean wheel(int x, int y, int delta) {
        if (session.plan == null) return false;
        gap(session.plan.gap+delta);
        return true;
    }

    @Override void back() {
        session.cancel();
        super.back();
    }

    @Override void draw(TerminalTheme theme) {
        AlignmentPlan p = session.plan;
        int color = theme.panel.text;
        String info = tr("alignChoose");
        if (p != null) {
            ProjectionBounds b = p.reference;
            info = b.size(0) + " × " + b.size(1) + " × " + b.size(2);
            if (p.front != null) info += "  " + tr("alignFace"+p.front.ordinal())
                + (session.mirrored() ? " " + tr("mirrored") : "");
        }
        screen.center(info,7,49,134,color);
        field(theme,27,119,35,p == null ? "-" : Integer.toString(p.gap));
        String message = session.hint;
        if (message == null) message = p == null ? tr("alignStart")
            : tr("alignGap") + " " + p.gap + "  ·  " + tr("alignSide"+p.side) + "  " + tr("alignPreview");
        java.util.List<?> lines = mc.fontRenderer.listFormattedStringToWidth(message,134);
        for (int i=0;i<Math.min(2,lines.size());i++)
            screen.center((String)lines.get(i),7,lines.size()>1 ? 162+10*i : 167,134,color);
    }

    @Override String tip(int x, int y) {
        if (x < 7 || x >= 141) return null;
        if (y >= 28 && y < 46) return tr(x < 40 ? "alignSurfaceTip" : x < 74 ? "alignMachineTip" : x < 108 ? "alignBlockTip" : "alignBoxTip");
        if (session.plan == null) return null;
        if (y>=6 && y<24 && x>=81 && x<117) return tr("alignForgetTip");
        if (y >= 99 && y < 117) return tr("alignRuleTip");
        if (y >= 119 && y < 157) return tr(x < 84 ? "alignGapTip" : "alignSnapTip");
        if (y >= 185 && y < 203) return tr(x < 74 ? "alignApplyTip" : "alignUndoTip");
        return null;
    }
}
