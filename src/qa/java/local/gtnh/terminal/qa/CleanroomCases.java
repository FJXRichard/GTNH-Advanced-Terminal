package local.gtnh.terminal.qa;

import static local.gtnh.terminal.qa.TerminalValidation.*;
import static local.gtnh.terminal.qa.ProjectionCases.*;

import java.io.File;
import java.util.Arrays;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.common.tileentities.machines.multi.MTECleanroom;
import local.gtnh.terminal.AdvancedTerminal;
import local.gtnh.terminal.Cleanroom;
import local.gtnh.terminal.ControllerProfile;
import local.gtnh.terminal.ProjectionBounds;
import local.gtnh.terminal.ProjectionShape;
import local.gtnh.terminal.client.TerminalScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/** Isolated 2.9.3 world, with real client edits, server placement and GT formation. */
final class CleanroomCases {
    private final int homeX,px,pz;
    private volatile int phase;
    private int wait,ticks,x,y,z;
    private boolean menuShot,worldShot;
    private ProjectionBounds bounds;

    CleanroomCases(EntityPlayerMP player, int homeX, int pz) {
        this.homeX=homeX;
        // The native tier fixtures compare every block in a 91x65x91 area around the original player.
        this.px=homeX+80;
        this.pz=pz;
        ItemStack terminal=new ItemStack(AdvancedTerminal.ITEM);
        require(ControllerProfile.select(terminal,ItemList.Machine_Multi_Cleanroom.get(1)), "GT cleanroom selectable");
        for (int n : new int[]{3,15}) {
            for (Cleanroom.Axis axis : Cleanroom.Axis.values())
                Cleanroom.read(terminal).set(terminal,axis,Math.max(n,axis.min));
            ProjectionShape s=ProjectionShape.read(terminal);
            require(s.width()==n && s.height()==Math.max(n,4) && s.depth()==n,"room limits "+n);
            require(s.preview(ForgeDirection.NORTH,false,1,-15,0).count==(n==3?33:1177),"outer shell only");
        }
        log("PASS cleanroom min 3x3x4 and max 15x15x15 shell bounds and counts");
        World world=player.worldObj;
        for (int a=-10;a<=10;a++) for (int b=-12;b<=10;b++) world.setBlock(px+a,219,pz+b,Blocks.stonebrick);
        world.setBlock(px,220,pz-12,Blocks.stone);
        player.playerNetServerHandler.setPlayerLocation(px+.5,221,pz-11.5,0,12.32f);
        Arrays.fill(player.inventory.mainInventory,null);
        player.inventory.mainInventory[0]=new ItemStack(AdvancedTerminal.ITEM);
        player.inventory.mainInventory[9]=ItemList.Machine_Multi_Cleanroom.get(1);
        for (int i=10;i<13;i++) player.inventory.mainInventory[i]=new ItemStack(GregTechAPI.sBlockReinforced,i==12?22:64,2);
        player.inventory.mainInventory[13]=new ItemStack(GregTechAPI.sBlockCasings3,17,11);
        player.sendContainerToPlayer(player.inventoryContainer);
    }

    private void enter(Minecraft mc,int id,String value) throws Exception {
        clickButton(mc,id);
        ((GuiTextField)field(mc.currentScreen,"number")).setText(value);
        clickButton(mc,16);
    }

    void client(Minecraft mc) throws Exception {
        if (++ticks>600) throw new AssertionError("room test timeout "+phase);
        wait++;
        ItemStack held=mc.thePlayer.getHeldItem();
        if (phase==0 && wait>35 && held!=null && mc.currentScreen==null
            && mc.theWorld.getBlock(px,219,pz)==Blocks.stonebrick) {
            mc.ingameGUI.getChatGUI().clearChatMessages();
            mc.playerController.sendUseItem(mc.thePlayer,mc.theWorld,held);
            phase=1;
        } else if (phase==1 && mc.currentScreen instanceof TerminalScreen) {
            GuiButton row=button(mc.currentScreen,12);
            require(dragToSlot(ItemList.Machine_Multi_Cleanroom.get(1),slotX(row),slotY(row))==null,"room NEI drop");
            require(button(mc.currentScreen,2)==null && button(mc.currentScreen,26).visible,"room size replaces repeats");
            clickButton(mc,26);
            clickButton(mc,65);
            require(Cleanroom.read(held).width==6,"width +1");
            clickButton(mc,69);
            require(Cleanroom.read(held).width==5,"reset dimensions");
            enter(mc,67,"3");
            require(button(mc.currentScreen,16)!=null && Cleanroom.read(held).height==5,"reject too short");
            escapeMenu(mc.currentScreen);
            enter(mc,61,"8");
            clickButton(mc,68);
            require(Cleanroom.read(held).height==6 && Cleanroom.read(held).width==5
                && Cleanroom.read(held).length==8,"independent axes");
            log("PASS cleanroom size buttons, reset, rejected height, numeric entry, Esc and independent axes");
            phase=2;
        } else if (phase==3 && menuShot) {
            clickButton(mc,70);
            clickButton(mc,18);
            require(mc.currentScreen==null,"room world projection");
            wait=0;
            phase=4;
        } else if (phase==4 && wait>18) {
            call(view(),"turn",1);
            call(view(),"cycle",1);
            projectionMouse(1,0);
            require(mc.currentScreen!=null && !button(mc.currentScreen,10).enabled,"room panel respects GT facing");
            ProjectionShape s=ProjectionShape.read(held);
            ChunkCoordinates a=s.anchor(ForgeDirection.EAST,false,ProjectionShape.BELOW_CONTROLLER);
            require(a.posX==0 && a.posZ==0 && a.posY==-5,"under roof centre, not a corner");
            x=px-a.posX; y=220-a.posY; z=pz-a.posZ;
            pose(x,y,z);
            bounds=s.bounds(ForgeDirection.EAST,false).offset(x,y,z);
            require(bounds.size(0)==8 && bounds.size(1)==6 && bounds.size(2)==5
                && bounds.min(1)==220 && bounds.max(1)==y,"rotated outer dimensions");
            require(((String)call(mc.currentScreen,"positionTip",1)).contains("220")
                && ((String)call(mc.currentScreen,"positionTip",1)).contains("225"),"full Y span");
            log("PASS under-controller anchor lifts roof to Y225, bottom Y220 with axis tooltip");
            require(s.preview(ForgeDirection.EAST,false,1,0,0).count==39
                && s.preview(ForgeDirection.EAST,false,1,-1,-1).count==22,"roof and wall slices");
            phase=5;
            wait=0;
        } else if (phase==5 && worldShot && wait>5) {
            require(button(mc.currentScreen,14).enabled,"room placement support");
            shiftRightClick();
            phase=6;
        }
    }

    void capture(Minecraft mc, File dir) {
        if ((phase==2 || phase==3) && !menuShot) {
            ScreenShotHelper.saveScreenshot(dir,"terminal-2.1-cleanroom.png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());
            menuShot=true;
        } else if (phase==5 && !worldShot) {
            ScreenShotHelper.saveScreenshot(dir,"terminal-2.1-cleanroom-world.png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());
            worldShot=true;
        }
    }

    boolean server(EntityPlayerMP p) {
        if (phase==2) {
            ItemStack terminal=p.getHeldItem();
            Cleanroom r=Cleanroom.read(terminal);
            if (Cleanroom.matches(ControllerProfile.selected(terminal)) && r.length==8 && r.width==5 && r.height==6) {
                log("PASS server received independent cleanroom length 8, width 5, height 6");
                phase=3;
            }
        }
        World w=p.worldObj;
        if (phase!=6 || w.getTileEntity(x,y,z)==null || p.inventory.mainInventory[10]!=null
            || p.inventory.mainInventory[11]!=null || p.inventory.mainInventory[12]!=null) return false;
        IGregTechTileEntity tile=(IGregTechTileEntity)w.getTileEntity(x,y,z);
        require(tile.getFrontFacing()==ForgeDirection.EAST && tile.getMetaTileEntity() instanceof MTECleanroom,"GT room facing");
        int casings=0,filters=0;
        for (int i=bounds.min(0);i<=bounds.max(0);i++) for (int k=bounds.min(2);k<=bounds.max(2);k++)
            for (int j=220;j<=y;j++) {
                if (i==x && j==y && k==z) continue;
                boolean edge=i==bounds.min(0)||i==bounds.max(0)||k==bounds.min(2)||k==bounds.max(2);
                if (j==220 || edge) {
                    require(w.getBlock(i,j,k)==GregTechAPI.sBlockReinforced && w.getBlockMetadata(i,j,k)==2,"room casing");
                    casings++;
                } else if (j==y) {
                    require(w.getBlock(i,j,k)==GregTechAPI.sBlockCasings3 && w.getBlockMetadata(i,j,k)==11,"room filter");
                    filters++;
                } else require(w.isAirBlock(i,j,k),"interior left open");
            }
        for (int i=9;i<=13;i++) require(p.inventory.mainInventory[i]==null,"exact room debit slot "+i);
        require(casings==150 && filters==17,"room shell totals");
        log("PASS rotated cleanroom world projection, layered preview, 150 casings and 17 filters with exact survival debit");
        machine(p,x,220,z,ItemList.Hatch_Energy_MV,ForgeDirection.DOWN);
        machine(p,x,220,z+1,ItemList.Hatch_Maintenance,ForgeDirection.DOWN);
        MTECleanroom target=(MTECleanroom)tile.getMetaTileEntity();
        require(target.checkStructure(true,tile),"GT must form the 8x5x6 cleanroom");
        log("PASS GT native cleanroom formed after fitting energy and maintenance hatches");
        checkLimits(p,3,4,190);
        checkLimits(p,15,15,170);
        p.playerNetServerHandler.setPlayerLocation(homeX+.5,161,pz-11.5,0,12.32f);
        return true;
    }

    private void checkLimits(EntityPlayerMP p,int size,int height,int roof) {
        World world=p.worldObj;
        ItemStack held=p.getHeldItem();
        boolean creative=p.capabilities.isCreativeMode;
        boolean sneaking=p.isSneaking();
        try {
            p.capabilities.isCreativeMode=true;
            for (Cleanroom.Axis axis : Cleanroom.Axis.values())
                Cleanroom.read(held).set(held,axis,axis==Cleanroom.Axis.HEIGHT?height:size);
            machine(p,px,roof,pz,ItemList.Machine_Multi_Cleanroom,ForgeDirection.NORTH);
            IGregTechTileEntity tile=(IGregTechTileEntity)world.getTileEntity(px,roof,pz);
            int floor=roof-height+1;
            machine(p,px,floor,pz,ItemList.Hatch_Energy_MV,ForgeDirection.DOWN);
            machine(p,px,roof-1,pz+size/2,ItemList.Hatch_Maintenance,ForgeDirection.SOUTH);
            world.setBlock(px,roof-1,pz,Blocks.gold_block);
            use(p,px,roof,pz,false);
            use(p,px,roof,pz,true);
            require(world.getBlock(px,roof-1,pz)==Blocks.gold_block,"room interior retained");
            MTECleanroom target=(MTECleanroom)tile.getMetaTileEntity();
            require(target.checkStructure(true,tile),"native room formation at "+size+"x"+size+"x"+height);
            log("PASS direct GT cleanroom "+size+"x"+size+"x"+height+" formed with existing hatches and interior block");
        } finally {
            p.capabilities.isCreativeMode=creative;
            p.setSneaking(sneaking);
        }
    }
}
