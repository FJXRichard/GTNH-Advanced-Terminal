package local.gtnh.terminal.client;

import local.gtnh.terminal.ProjectionBounds;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.MathHelper;
import net.minecraft.util.StatCollector;

/** Live edits are reversible until Apply. The ground gap counts empty blocks. */
final class HeightPanel extends ProjectionPage {
    private final WorldProjection.Pose original;
    private Integer ground;
    private int gap;
    private ProjectionBounds reference;
    private String message;

    HeightPanel(ProjectionScreen screen,WorldProjection view) {
        super(screen,view);
        original=view.snapshot();
        if (view.remembered!=null && view.remembered.valid()) reference=view.remembered.settings.reference;
        ground=find(false);
        gap=ground==null ? 0:Math.max(0,level(0)-ground-1);
    }

    HeightPanel(ProjectionScreen screen,HeightPanel saved) {
        super(screen,saved.view);
        original=saved.original;
        ground=saved.ground;
        reference=saved.reference;
        gap=saved.gap;
        message=saved.message;
    }

    @Override String title() { return tr("heightTool"); }

    @Override void build() {
        for (int i=0;i<4;i++) {
            add(67+2*i,58,25+i*20,18,"-");
            add(68+2*i,123,25+i*20,18,"+");
        }
        add(75,7,107,65,tr("heightGround"));
        add(76,76,107,65,tr("heightCeiling"));
        add(77,7,127,65,tr("heightPlayer"));
        add(78,76,127,65,tr("heightPick"));
        add(79,7,147,65,tr("heightRef"));
        add(80,76,147,31,tr("heightBottom"));
        add(81,110,147,31,tr("heightTop"));
        add(82,7,206,65,tr("alignApply"));
        add(83,76,206,65,tr("cancelHeight"));
    }

    private int offset(int row) {
        ProjectionBounds box=view.layers().bounds();
        return row==0 ? box.min(1) : row==2 ? box.max(1) : 0;
    }
    private int level(int row) {
        return row==3 ? gap : view.coordinate(1)+offset(row);
    }

    private Integer find(boolean ceiling) {
        int x=view.coordinate(0), z=view.coordinate(2);
        for (int y=level(ceiling?2:0)+(ceiling?1:-1);y>=0 && y<=view.maxY();y+=ceiling?1:-1) {
            if (!mc.theWorld.blockExists(x,y,z)) break;
            if (!mc.theWorld.isAirBlock(x,y,z)) return y;
        }
        return null;
    }

    private boolean adjust(int y) {
        if (y+offset(0)<0 || y+offset(2)>view.maxY()) {
            message=tr("heightRange");
            return false;
        }
        message=null;
        view.coordinate(1,y);
        if (ground!=null) gap=Math.max(0,level(0)-ground-1);
        return true;
    }

    private void set(int row,int value) {
        if (row!=3) { adjust(value-offset(row)); return; }
        if (ground==null) { message=tr("heightNoGround"); return; }
        if (value>=0 && adjust(ground+1+value-offset(0)) && value>0 && !view.floating()) view.toggleFloating();
    }

    void floor(int y) {
        ground=y;
        set(3,gap);
    }

    void reference(ProjectionBounds bounds) {
        reference=bounds;
        if (bounds!=null) set(0,bounds.min(1));
        else message=tr("alignManual");
    }

    @Override void update() {
        button(80).enabled=button(81).enabled=reference!=null;
        button(73).enabled=ground!=null && gap>0;
        button(74).enabled=ground!=null;
        button(82).enabled=level(0)>=0 && level(2)<=view.maxY();
    }

    @Override void press(int id) {
        if (id>=67 && id<=74) {
            int row=(id-67)/2;
            set(row,level(row)+((id&1)==1?-1:1)*(GuiScreen.isCtrlKeyDown()?16:GuiScreen.isShiftKeyDown()?5:1));
        } else if (id==75 || id==76) {
            Integer y=find(id==76);
            if (y==null) { message=tr(id==75?"heightNoGround":"heightNoRoof"); return; }
            if (id==75) { ground=y; set(0,y+1); }
            else set(2,y-1);
        } else if (id==77) set(0,MathHelper.floor_double(mc.thePlayer.boundingBox.minY));
        else if (id==78 || id==79) {
            view.heightEditor=this;
            view.alignment.choose(id==78?6:7);
        } else if (id==80 || id==81) set(id==80?0:2,id==80?reference.min(1):reference.max(1));
        else if (id==82) {
            view.heightEditor=null;
            screen.show(null);
        } else if (id==83) back();
    }

    @Override void back() {
        view.restore(original);
        view.heightEditor=null;
        super.back();
    }

    @Override boolean click(int x,int y) {
        if (x<78 || x>=121 || y<25 || y>=104) return false;
        int row=(y-25)/20;
        if (row==3 && ground==null) { message=tr("heightNoGround"); return true; }
        edit(78,25+20*row,43,level(row),n->set(row,n));
        return true;
    }

    @Override boolean wheel(int x,int y,int step) {
        if (x<7 || x>=141 || y<25 || y>=104) return false;
        press(67+2*((y-25)/20)+(step>0?1:0));
        return true;
    }

    @Override void draw(TerminalTheme theme) {
        int color=theme.panel.text;
        for (int i=0;i<4;i++) {
            screen.line(tr("heightRow"+i),7,30+20*i,50,color);
            field(theme,78,25+i*20,43,i==3 && ground==null?"–":Integer.toString(level(i)));
        }
        screen.center(ground==null?tr("heightNoGround"):tr("heightGroundY")+" "+ground+
            (view.floating()?"  ·  "+tr("floating"):""),7,170,134,color);
        String msg=message!=null ? message:reference==null?tr("heightRefHint"):
            StatCollector.translateToLocalFormatted("terminal.heightRefY",reference.min(1),reference.max(1));
        screen.center(msg,7,185,134,color);
    }

    @Override String tip(int x,int y) {
        if (y>=85 && y<125) return tr("heightGapTip");
        if (y>=147 && y<165) return tr("heightRefTip");
        return null;
    }
}
