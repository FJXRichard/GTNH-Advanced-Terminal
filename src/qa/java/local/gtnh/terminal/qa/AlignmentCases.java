package local.gtnh.terminal.qa;

import static local.gtnh.terminal.qa.TerminalValidation.*;
import static local.gtnh.terminal.qa.ProjectionCases.*;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.HeatingCoilLevel;
import gregtech.api.enums.ItemList;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.common.blocks.BlockCasings5;
import gregtech.common.tileentities.machines.multi.MTEElectricBlastFurnace;
import local.gtnh.terminal.AlignmentPlan;
import local.gtnh.terminal.AlignmentPlan.Rule;
import local.gtnh.terminal.MeasuredStructure;
import local.gtnh.terminal.ProjectionBounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/** Disposable world only. Use the player's real sight line and wait for the normal server channel. */
final class AlignmentCases {
    private int phase, x, z;
    private volatile boolean removePoint;

    void server(World world) {
        if (!removePoint) return;
        world.setBlockToAir(x+7,159,z);
        removePoint = false;
    }
    private float yaw, pitch;
    private boolean capturedPick, capturedPanel, capturedAxes, capturedHeight;
    private final Minecraft mc = Minecraft.getMinecraft();

    void setup(EntityPlayerMP p, int px, int pz) {
        x = px-5; z = pz-5;
        World w = p.worldObj;
        for (int i=-1;i<=1;i++) for (int k=0;k<3;k++) {
            w.setBlock(x+i,160,z+k,GregTechAPI.sBlockCasings1,11,3);
            w.setBlock(x+i,163,z+k,GregTechAPI.sBlockCasings1,11,3);
            if (i!=0 || k!=1) for (int j=1;j<3;j++)
                w.setBlock(x+i,160+j,z+k,GregTechAPI.sBlockCasings5,BlockCasings5.getMetaFromCoilHeat(HeatingCoilLevel.MV),3);
        }
        machine(p,x,160,z,ItemList.Machine_Multi_BlastFurnace,ForgeDirection.NORTH);
        machine(p,x,160,z+1,ItemList.Hatch_Energy_MV,ForgeDirection.DOWN);
        machine(p,x,163,z+1,ItemList.Hatch_Muffler_LV,ForgeDirection.UP);
        machine(p,x-1,160,z+1,ItemList.Hatch_Input_Bus_LV,ForgeDirection.DOWN);
        machine(p,x+1,160,z+1,ItemList.Hatch_Output_Bus_LV,ForgeDirection.DOWN);
        machine(p,x,160,z+2,ItemList.Hatch_Maintenance,ForgeDirection.DOWN);
        IGregTechTileEntity tile = (IGregTechTileEntity)w.getTileEntity(x,160,z);
        MTEElectricBlastFurnace gt = (MTEElectricBlastFurnace)tile.getMetaTileEntity();
        require(gt.checkStructure(true,tile),"formed reference EBF");
        require(((MeasuredStructure.Source)gt).terminalMeasurement()!=null,"native GT structure bounds captured");
        geometry();
    }

    private static void geometry() {
        ProjectionBounds box = new ProjectionBounds(-13,151,-28,-9,159,-25);
        ProjectionBounds shape = new ProjectionBounds(-1,-2,-4,2,4,0);
        AlignmentPlan a = new AlignmentPlan(box,new ChunkCoordinates(-12,153,-28),ForgeDirection.NORTH);
        for (int side=0;side<6;side++) for (int gap : new int[]{0,1,2,3,17}) {
            a.side = side;
            a.gap = gap;
            int axis = a.axis();
            int t = a.target(axis,shape,ForgeDirection.NORTH);
            int actual = (side&1)==0 ? box.min(axis)-(t+shape.max(axis))-1 : t+shape.min(axis)-box.max(axis)-1;
            require(actual==gap && a.cross(0)!=axis && a.cross(1)!=axis && a.cross(0)!=a.cross(1),"integer clearance");
        }
        for (int i=0;i<3;i++) {
            int lo = a.aligned(i,Rule.CENTER,shape,ForgeDirection.NORTH);
            int hi = a.aligned(i,Rule.CENTER_PLUS,shape,ForgeDirection.NORTH);
            require(hi-lo == (a.odd(i,shape)?1:0) && lo+hi+shape.centerTwice(i)==box.centerTwice(i),"center tie");
        }
        require(a.aligned(2,Rule.FRONT,shape,ForgeDirection.NORTH)==-24
            && a.aligned(1,Rule.CONTROLLER,shape,ForgeDirection.NORTH)==153
            && a.aligned(1,Rule.LOW,shape,ForgeDirection.NORTH)==153
            && a.aligned(1,Rule.HIGH,shape,ForgeDirection.NORTH)==155,"front, core, top, base");
        log("PASS six directions, 30 gaps, off-center controller, odd/even centers and negative coordinates");
    }

    boolean pickController() throws Exception {
        if (!(mc.theWorld.getTileEntity(x,160,z) instanceof IGregTechTileEntity)) return false;
        float beforeYaw = mc.thePlayer.rotationYaw, beforePitch = mc.thePlayer.rotationPitch;
        MovingObjectPosition beforeHit = mc.objectMouseOver;
        try {
            aim(x,160,z);
            mc.objectMouseOver = mc.thePlayer.rayTrace(32,1);
            net.minecraft.item.ItemStack terminal = mc.thePlayer.getHeldItem();
            require(local.gtnh.terminal.ControllerProfile.selected(terminal) == null, "blank before middle pick");
            projectionMouse(2,0);
            require(local.gtnh.terminal.ControllerProfile.selected(terminal).isItemEqual(ItemList.Machine_Multi_BlastFurnace.get(1))
                && mc.thePlayer.getHeldItem() == terminal && mc.theWorld.getTileEntity(x,160,z) instanceof IGregTechTileEntity,
                "pick selects the model without removing a controller or switching slots");
            return true;
        } finally {
            mc.thePlayer.rotationYaw = beforeYaw;
            mc.thePlayer.rotationPitch = beforePitch;
            mc.objectMouseOver = beforeHit;
        }
    }

    private void aim(int a, int b, int c) {
        Vec3 eye = mc.thePlayer.getPosition(1);
        double dx=a+.5-eye.xCoord, dy=b+(b==159?.999:.5)-eye.yCoord, dz=c+(b==159?.5:.001)-eye.zCoord;
        mc.thePlayer.rotationYaw = (float)Math.toDegrees(Math.atan2(-dx,dz));
        mc.thePlayer.rotationPitch = (float)Math.toDegrees(Math.atan2(-dy,Math.hypot(dx,dz)));
        MovingObjectPosition h = mc.thePlayer.rayTrace(32,1);
        require(h!=null && h.blockX==a && h.blockY==b && h.blockZ==c,"visible reference at " + a + "," + b + "," + c + " hit " + h);
    }

    private int at(int axis) throws Exception { return (int)call(view(),"coordinate",axis); }

    private void gap(int n) throws Exception {
        ProjectionBounds b = (ProjectionBounds)call(call(view(),"layers"),"bounds");
        require(at(0)+b.min(0)-x-2 == n && at(1)+b.min(1)==160,"actual east clearance " + n);
    }

    boolean tick(int px, int pz) throws Exception {
        if (phase==0 && !capturedAxes) return false;
        if (phase==0) {
            PositionCases.check(mc,px,160,pz);
            clickButton(mc,65);
            phase=20;
        } else if (phase==20 && capturedHeight) {
            clickButton(mc,83);
            yaw = mc.thePlayer.rotationYaw;
            pitch = mc.thePlayer.rotationPitch;
            clickButton(mc,18);
            fit(mc);
            clickButton(mc,36);
            require(mc.currentScreen==null,"first corner with real crosshair");
            projectionMouse(0,0);
            require(button(mc.currentScreen,34)!=null,"left cancels pick only");
            clickButton(mc,36);
            mc.displayGuiScreen(new GuiIngameMenu());
            require(button(mc.currentScreen,36)!=null,"escape from picker returns to align");
            clickButton(mc,34);
            shiftRightClick();
            require(mc.currentScreen!=null && !button(mc.currentScreen,53).enabled,"non-controller asks for manual box");
            clickButton(mc,35);
            shiftRightClick();
            require(button(mc.currentScreen,53).enabled && !(boolean)call(view(),"pending"),"shift-right picks a block safely");
            clickButton(mc,38);
            clickButton(mc,49);
            shiftRightClick();
            require(!(boolean)call(view(),"pending"),"preview never places");
            clickButton(mc,54);
            pose(px,160,pz);
            clickButton(mc,18);
            clickButton(mc,36);
            projectionMouse(1,0);
            require(mc.currentScreen==null,"second corner requested");
            aim(x+6,159,z+3);
            projectionMouse(1,0);
            require(button(mc.currentScreen,53).enabled,"manual region");
            clickButton(mc,53);
            clickButton(mc,3);
            clickButton(mc,10);
            clickButton(mc,17);
            clickButton(mc,31);
            clickButton(mc,33);
            clickButton(mc,18);
            clickButton(mc,54);
            pose(px,160,pz);
            single();
            require(isSelected(button(mc.currentScreen,10)),"undo includes mirror");
            log("PASS block, box, canceled picks, Esc, guarded shift click, undo after mirror, nudge and layer");
            clickButton(mc,18);
            clickButton(mc,35);
            aim(x+7,159,z);
            projectionMouse(1,0);
            require(button(mc.currentScreen,53).enabled,"valid point before server removal");
            removePoint = true;
            phase = 5;
        } else if (phase == 5 && !removePoint && !button(mc.currentScreen,53).enabled) {
            pose(px,160,pz);
            log("PASS removed reference disables apply and restores position without placement");
            clickButton(mc,84);
            aim(x,161,z);
            projectionMouse(1,0);
            phase=21;
        } else if (phase==21 && mc.currentScreen!=null) {
            AlignmentPlan face=(AlignmentPlan)field(field(view(),"alignment"),"plan");
            require(face!=null && face.side==4 && face.reference.size(0)==3 && face.reference.size(1)==4
                && face.controller.posY==160 && face.rules[1]==Rule.LOW,"north coil surface maps to formed controller");
            call(mc.currentScreen,"scroll",1,1,1);
            require(face.gap==1 && at(1)==160,"wheel over world changes gap with bottom aligned");
            clickButton(mc,47);
            clickButton(mc,54);
            pose(px,160,pz);
            log("PASS casing face maps to measured server bounds, correct side and gap without clicking controller");
            clickButton(mc,18);
            clickButton(mc,34);
            aim(x,160,z);
            mc.thePlayer.prevRotationPitch = mc.thePlayer.rotationPitch;
            mc.thePlayer.prevRotationYaw = mc.thePlayer.rotationYaw;
            phase = 1;
        } else if (phase == 1 && capturedPick) {
            projectionMouse(1,0);
            phase = 2;
        } else if (phase == 2 && mc.currentScreen != null) {
            Object session = field(view(),"alignment");
            AlignmentPlan p = (AlignmentPlan)field(session,"plan");
            require(p != null,"server measured GT reference: " + field(session,"hint"));
            require(p.reference.min(0)==x-1 && p.reference.min(1)==160 && p.reference.min(2)==z
                && p.reference.size(0)==3 && p.reference.size(1)==4 && p.reference.size(2)==3,"real GT bounds");
            fit(mc);
            require(!p.snap,"snap initially disabled");
            for (int side=0;side<6;side++) {
                clickButton(mc,37+side);
                require(p.side==side,"direction " + side);
            }
            clickButton(mc,38);
            for (int n=0;n<=3;n++) { clickButton(mc,47+n); gap(n); }
            GuiButton minus = button(mc.currentScreen,45);
            number(mc,minus.xPosition+34,minus.yPosition+8,7);
            gap(7);
            clickButton(mc,48);
            gap(1);
            clickButton(mc,16);
            require(mc.currentScreen==null,"close alignment window");
            pose(px,160,pz);
            projectionMouse(1,0);
            clickButton(mc,18);
            p=(AlignmentPlan)field(session,"plan");
            require(p!=null && p.controller!=null && p.controller.posX==x && p.controller.posZ==z && p.side==1,
                "resume selected GT machine and side");
            gap(1);
            escapeMenu(mc.currentScreen);
            pose(px,160,pz);
            clickButton(mc,18);
            p=(AlignmentPlan)field(session,"plan");
            gap(1);
            log("PASS X and Esc retain GT reference, side and gap without committing position");
            clickButton(mc,51);
            for (int i=0;i<4;i++) { clickButton(mc,43); clickButton(mc,44); }
            require(p.rules[1]==Rule.LOW && p.rules[2]==Rule.CENTER,"cycle only applicable rules");
            mc.thePlayer.rotationYaw = 23;
            mc.thePlayer.rotationPitch = 7;
            phase = 3;
        } else if (phase == 3 && capturedPanel) {
            clickButton(mc,53);
            gap(1);
            clickButton(mc,9); gap(1);
            clickButton(mc,10); gap(1);
            clickButton(mc,10); clickButton(mc,8);
            clickButton(mc,1); gap(2);
            clickButton(mc,1); gap(3);
            clickButton(mc,0); gap(1);
            clickButton(mc,18);
            clickButton(mc,51);
            clickButton(mc,53);
            for (int a=0;a<3;a++) {
                int desired = a==0 ? px : a==1 ? 160 : pz;
                for (int n=0;at(a)!=desired && n<16;n++) clickButton(mc,2*a+(at(a)<desired?1:0));
            }
            mc.thePlayer.rotationYaw = yaw;
            mc.thePlayer.rotationPitch = pitch;
            pose(px,160,pz);
            single();
            require(isSelected(button(mc.currentScreen,18)),"active anchor after adjustment");
            log("PASS measured GT network selection, live gap 0/1/2/3/7, apply, rotate, mirror, snap, release, layer + adjustment");
            phase = 4;
            return true;
        }
        return false;
    }

    void capture() {
        String name;
        if (phase==0 && !capturedAxes) { name="axes"; capturedAxes=true; }
        else if (phase==20 && !capturedHeight) { name="height"; capturedHeight=true; }
        else if (phase==1 && !capturedPick) { name = "select"; capturedPick = true; }
        else if (phase==3 && !capturedPanel) { name = "align"; capturedPanel = true; }
        else return;
        ScreenShotHelper.saveScreenshot(mc.mcDataDir,"terminal-2.3-"+name+".png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());
    }
}
