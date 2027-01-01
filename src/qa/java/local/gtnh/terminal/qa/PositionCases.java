package local.gtnh.terminal.qa;

import static local.gtnh.terminal.qa.TerminalValidation.*;
import static local.gtnh.terminal.qa.ProjectionCases.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.GuiButton;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

final class PositionCases {
    static void check(Minecraft mc,int x,int y,int z) throws Exception {
        GuiScreen s=mc.currentScreen;
        Object handles=field(s,"handles");
        require((boolean)field(handles,"visible"),"real world axes projected");
        int ox=(int)field(handles,"x"),oy=(int)field(handles,"y");
        double[] vx=(double[])field(handles,"vx"),vy=(double[])field(handles,"vy");
        for (int axis=0;axis<=3;axis++) {
            int a=axis==3?ox:ox+(int)Math.round(vx[axis]*38);
            int b=axis==3?oy:oy+(int)Math.round(vy[axis]*38);
            require((int)call(handles,"hit",a,b)==axis,"handle hit "+axis);
            require((boolean)call(handles,"press",s,a,b),"handle down");
            call(handles,"move",a+(axis==3?50:(int)Math.round(vx[axis]*50)),b+(axis==3?0:(int)Math.round(vy[axis]*50)));
            boolean moved=false;
            for (int i=0;i<3;i++) {
                boolean changed=(int)call(view(),"coordinate",i)!=new int[]{x,y,z}[i];
                if (changed) require(axis==i || axis==3 && i!=1,"axis constraint");
                moved|=changed;
            }
            require(moved,"drag translated "+axis);
            call(handles,"cancel");
            pose(x,y,z);
        }
        log("PASS matrix-projected XYZ handles and horizontal plane, cursor hits, integer axis-only drag and cancel");
        float yaw=mc.thePlayer.rotationYaw,pitch=mc.thePlayer.rotationPitch;
        click(mc,12,30,1);
        require((boolean)field(s,"looking") && Mouse.isGrabbed(),"capture RMB over world");
        call(s,"turnCamera",30,-20);
        require(mc.thePlayer.rotationYaw!=yaw && mc.thePlayer.rotationPitch!=pitch,"real player camera moves");
        call(s,"releaseMouse");
        require(!Mouse.isGrabbed() && mc.currentScreen==s && !(boolean)call(view(),"pending"),"right drag releases pointer");
        mc.thePlayer.rotationYaw=mc.thePlayer.prevRotationYaw=yaw;
        mc.thePlayer.rotationPitch=mc.thePlayer.prevRotationPitch=pitch;
        pose(x,y,z);
        log("PASS RMB over world turns the actual player, returns pointer and never places");
        call(s,"editCoordinate",0);
        GuiTextField box=(GuiTextField)field(s,"coordinate");
        box.writeText("-124 68 237");
        key(s,'\r',Keyboard.KEY_RETURN);
        pose(-124,68,237);
        call(s,"editCoordinate",2);
        ((GuiTextField)field(s,"coordinate")).writeText("~10");
        key(s,'\t',Keyboard.KEY_TAB);
        pose(-124,68,247);
        ((GuiTextField)field(s,"coordinate")).writeText("128+37");
        key(s,'\t',Keyboard.KEY_TAB);
        ((GuiTextField)field(s,"coordinate")).writeText("16*8");
        key(s,'\r',Keyboard.KEY_RETURN);
        pose(165,128,247);
        for (String bad:new String[]{"3 300 5","1/0","9223372036854775807+5","3/2"}) {
            call(s,"editCoordinate",0);
            ((GuiTextField)field(s,"coordinate")).writeText(bad);
            key(s,'\r',Keyboard.KEY_RETURN);
            require((boolean)field(s,"invalid"),"invalid expression refused "+bad);
            escapeMenu(s);
            pose(165,128,247);
        }
        call(view(),"position",x,y,z);
        GuiButton minus=button(s,0);
        call(s,"scroll",minus.xPosition+45,minus.yPosition+7,1);
        pose(x+1,y,z);
        withShift(()->call(s,"scroll",minus.xPosition+45,minus.yPosition+7,-1));
        pose(x-4,y,z);
        call(view(),"position",x,y,z);
        log("PASS XYZ paste, Tab, relative, arithmetic, division and overflow guards, wheel and Shift wheel");
        clickButton(mc,65);
        fit(mc);
        clickButton(mc,75);
        pose(x,160,z);
        clickButton(mc,74);
        pose(x,161,z);
        require((boolean)call(view(),"floating"),"air clearance");
        clickButton(mc,72);
        pose(x,162,z);
        clickButton(mc,83);
        pose(x,y,z);
        require(!(boolean)call(view(),"floating"),"rollback height and support");
        log("PASS height base, gap, roof increment and cancel restore full pose while sliced");
    }
}
