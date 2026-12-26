package local.gtnh.terminal.qa;

import static local.gtnh.terminal.qa.TerminalValidation.*;
import static local.gtnh.terminal.qa.ProjectionCases.*;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.Arrays;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import local.gtnh.terminal.*;
import local.gtnh.terminal.client.TerminalScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;
import org.lwjgl.input.Keyboard;

/** Exercise the real GT Forge of Gods and the player's own movement input in the isolated world. */
final class AirCases {
    private final int homeX,homeZ,x,z;
    private final int y=134;
    private int ticks,wait,rollbackTicks;
    private volatile int phase;
    private boolean shot,faceShot,bagShot,homeShot,skyShot,editShot;
    private double initialZ;
    private GuiScreen panel;
    private final VetoController veto = new VetoController();

    AirCases(EntityPlayerMP p,int homeX,int homeZ) {
        this.homeX=homeX; this.homeZ=homeZ;
        x=homeX+80; z=homeZ+96;
        for (int i=-7;i<=7;i++) for (int j=-6;j<=6;j++) p.worldObj.setBlock(x+i,127,z-44+j,Blocks.stonebrick);
        p.playerNetServerHandler.setPlayerLocation(x+.5,128,z-43.5,0,-18);
        Arrays.fill(p.inventory.mainInventory,null);
        p.inventory.mainInventory[0]=new ItemStack(AdvancedTerminal.ITEM);
        ItemStack model=controllerNamed("MTEForgeOfGods");
        p.inventory.mainInventory[4]=gregtech.api.enums.ItemList.Machine_Multi_BlastFurnace.get(2);
        p.inventory.mainInventory[8]=new ItemStack(Blocks.stone,16);
        p.inventory.mainInventory[9]=model;
        p.sendContainerToPlayer(p.inventoryContainer);
        Vec3 eye=Vec3.createVectorHelper(x+.5,129.62,z-43.5);
        require(AirPlacement.check(p.worldObj,eye,32,x,y,z)==AirPlacement.TOO_FAR,"legacy air reach");
        require(AirPlacement.check(p.worldObj,eye,64,x,y,z+24)==AirPlacement.TOO_FAR,"air reach");
        p.worldObj.setBlock(x,132,z-22,Blocks.stone);
        require(AirPlacement.check(p.worldObj,eye,64,x,y,z)==AirPlacement.OBSCURED,"solid wall blocks floating");
        p.worldObj.setBlockToAir(x,132,z-22);
        require(AirPlacement.check(p.worldObj,eye,64,x,y,z)==AirPlacement.READY,"clear sight to floating target");
        log("PASS air target rejects out-of-reach and occluded positions");
    }

    private void edit(Minecraft mc,int axis,int value) throws Exception {
        GuiButton minus=button(panel,axis*2),plus=button(panel,axis*2+1);
        click(mc,(minus.xPosition+minus.width+plus.xPosition)/2,minus.yPosition+minus.height/2,0);
        require(field(panel,"coordinate")!=null,"coordinate field "+axis);
        typeNumber(value);
        String text=((net.minecraft.client.gui.GuiTextField)field(panel,"coordinate")).getText();
        require(text.equals(Integer.toString(value)),"coordinate text "+text+" should be "+value);
        key(panel,'\r',Keyboard.KEY_RETURN);
    }

    // LWJGL3ify input scoped to one game event. No system-level input is generated.
    private void hold(Minecraft mc,KeyBinding binding,boolean expected) throws Exception {
        Field keys=Class.forName("org.lwjglx.input.Keyboard").getField("sdlKeyPressedArray");
        Object restore=keys.get(null);
        Method convert=Class.forName("org.lwjglx.input.KeyCodes").getDeclaredMethod("lwjglToSdlScancode",int.class);
        convert.setAccessible(true);
        int key=(int)convert.invoke(null,binding.getKeyCode());
        try {
            keys.set(null,ByteBuffer.allocate(1024).put(key,(byte)1));
            call(panel,"movement",true);
            require(binding.getIsKeyPressed()==expected,"movement state "+binding.getKeyDescription());
        } finally { keys.set(null,restore); }
    }

    void walk(Minecraft mc) throws Exception {
        if (phase==4 && wait<6) hold(mc,mc.gameSettings.keyBindForward,true);
    }

    private void inventoryClick(Minecraft mc,int index,int mouse) throws Exception {
        GuiScreen s=mc.currentScreen;
        GuiButton b=button(s,27);
        float scale=b.width/68f;
        int x=(int)call(s,"inventoryX",index)+11, y=(int)call(s,"inventoryY",index)+11;
        require((int)call(s,"inventoryAt",x,y)==index,"inventory hit "+index);
        click(mc,b.xPosition+Math.round((x-8)*scale),b.yPosition+Math.round((y-200)*scale),mouse);
    }

    void client(Minecraft mc) throws Exception {
        if (++ticks>700) throw new AssertionError("air projection timeout at "+phase);
        wait++;
        if (phase==0 && wait>35 && mc.currentScreen==null && mc.thePlayer.inventory.mainInventory[9]!=null
            && mc.thePlayer.getHeldItem()!=null && mc.thePlayer.getHeldItem().getItem()==AdvancedTerminal.ITEM) {
            mc.ingameGUI.getChatGUI().clearChatMessages();
            mc.playerController.sendUseItem(mc.thePlayer,mc.theWorld,mc.thePlayer.getHeldItem());
            phase=1;
        } else if (phase==1 && mc.currentScreen instanceof TerminalScreen) {
            GuiScreen s=mc.currentScreen;
            ItemStack held=mc.thePlayer.getHeldItem();
            int width=s.width, height=s.height;
            s.setWorldAndResolution(mc,320,240);
            inventoryClick(mc,8,0);
            require(ControllerProfile.selected(held)==null,"ignore noncontroller");
            inventoryClick(mc,4,0);
            require(ControllerProfile.selected(held).isItemEqual(mc.thePlayer.inventory.mainInventory[4]),"compact hotbar click");
            clickButton(mc,27);
            for (int i=0;i<36;i++) require((int)call(s,"inventoryAt",(int)call(s,"inventoryX",i)+11,
                (int)call(s,"inventoryY",i)+11)==i,"all 36 inventory cells available");
            escapeMenu(s);
            require(s==mc.currentScreen && !(boolean)field(s,"backpack"),"Esc closes only the bag");
            s.setWorldAndResolution(mc,width,height);
            clickButton(mc,27);
            phase=13; wait=0;
        } else if (phase==13 && bagShot && wait>4) {
            inventoryClick(mc,9,2);
            require(ControllerProfile.selected(mc.thePlayer.getHeldItem()).isItemEqual(mc.thePlayer.inventory.mainInventory[9])
                && mc.thePlayer.inventory.mainInventory[4].stackSize==2 && mc.thePlayer.inventory.mainInventory[9].stackSize==1
                && mc.thePlayer.inventory.getItemStack()==null && !(boolean)field(mc.currentScreen,"backpack"),
                "bag selection keeps every item in place");
            log("PASS compact hotbar and all 36 slots, left and middle select, empty cursor and unchanged stacks");
            phase=14; wait=0;
        } else if (phase==14 && homeShot && wait>6) {
            require(button(mc.currentScreen,18).enabled,"forge is projectable");
            clickButton(mc,18);
            phase=2; wait=0;
        } else if (phase==2 && wait>14) {
            Object v=view();
            require((boolean)field(v,"floating") && !(boolean)field(v,"locked") && (int)field(v,"reach")==64,
                "sky preview before lock, 64 block server reach");
            int before=(int)field(v,"z"), turn=(int)field(v,"rotation");
            withShift(() -> projectionMouse(-1,120));
            require((int)field(v,"airDistance")==13,"shift wheel five blocks");
            withShift(() -> projectionMouse(-1,-120));
            projectionMouse(-1,120);
            projectionMouse(-1,120);
            require((int)field(v,"z")>before && (int)field(v,"rotation")==turn,"wheel pushes preview without turning");
            projectionMouse(-1,-120);
            require((int)field(v,"airDistance")==9,"wheel pulls preview back");
            withShift(() -> { for (int i=0;i<12;i++) projectionMouse(-1,120); });
            require((int)field(v,"airDistance")==64 && field(v,"airCheck")!=AirPlacement.TOO_FAR,"wheel clamps to server reach");
            withShift(() -> { for (int i=0;i<6;i++) projectionMouse(-1,-120); });
            projectionMouse(1,0);
            clickButton(mc,12);
            phase=15; wait=0;
        } else if (phase==15 && skyShot && wait>6) {
            Object v=view();
            require((int)field(v,"airDistance")==34,"range retained on follow");
            int target=(int)field(v,"z");
            projectionMouse(1,0);
            require((boolean)field(v,"locked") && (int)field(v,"z")==target,"lock at preview");
            log("PASS sky ghost, wheel range in both directions and exact lock");
            panel=mc.currentScreen;
            require(panel!=null && isSelected(button(panel,56)),"sky right click opens floating panel");
            fit(mc);
            edit(mc,0,-32);
            require((int)call(view(),"coordinate",0)==-32,"signed X got "+call(view(),"coordinate",0));
            edit(mc,2,11100);
            GuiButton minus=button(panel,2),plus=button(panel,3);
            click(mc,(minus.xPosition+minus.width+plus.xPosition)/2,minus.yPosition+minus.height/2,0);
            typeNumber(100);
            require(((net.minecraft.client.gui.GuiTextField)field(panel,"coordinate")).getText().equals("100"),"two real zeroes");
            phase=16;
        } else if (phase==16 && editShot) {
            key(panel,'\r',Keyboard.KEY_RETURN);
            require((int)call(view(),"coordinate",1)==100,"coordinate applied exactly once");
            log("PASS paired LWJGL3ify key and text events produce -32, 11100 and 100 with no duplication");
            edit(mc,1,300);
            require((boolean)field(panel,"invalid"),"invalid Y rejected");
            hold(mc,mc.gameSettings.keyBindForward,false);
            escapeMenu(panel);
            edit(mc,0,x); edit(mc,1,y); edit(mc,2,z);
            pose(x,y,z);
            require(button(panel,14).enabled,"floating coordinates ready");
            log("PASS sky right click, signed XYZ, height limits, field focus and floating position");
            for (int n=0;n<6;n++) {
                clickButton(mc,19);
                require(button(panel,57+n).enabled,"forge facing "+n);
                clickButton(mc,57+n);
                require((int)call(view(),"facingIndex")==n,"pick facing "+n);
                pose(x,y,z);
            }
            for (int i=0;i<10;i++) {
                call(panel,"scroll",0,0,1);
                require((int)call(view(),"facingIndex")==5,"scroll does not rotate");
            }
            press(Keyboard.KEY_R,'r',false);
            require((int)call(view(),"facingIndex")<4,"R returns to horizontal facing");
            clickButton(mc,19);
            fit(mc);
            phase=3;
        } else if (phase==3 && faceShot) {
            clickButton(mc,61);
            log("PASS Forge of Gods six explicit facings, neutral wheel, horizontal R and 320x240 panel fit");
            for (KeyBinding k:new KeyBinding[]{mc.gameSettings.keyBindForward,mc.gameSettings.keyBindBack,
                    mc.gameSettings.keyBindLeft,mc.gameSettings.keyBindRight}) {
                hold(mc,k,true);
                call(panel,"movement",false);
                require(!k.getIsKeyPressed(),"movement releases when unfocused");
            }
            initialZ=mc.thePlayer.posZ;
            phase=4; wait=0;
        } else if (phase==4 && wait>10) {
            pose(x,y,z);
            require(mc.currentScreen==panel && mc.thePlayer.posZ>initialZ+.1,"walk with active panel");
            log("PASS WASD input, actual player movement with open panel and pinned coordinates");
            clickButton(mc,17); clickButton(mc,23); clickButton(mc,33);
            key(panel,'e',mc.gameSettings.keyBindInventory.getKeyCode());
            require(mc.currentScreen instanceof GuiInventory,"inventory hotkey");
            phase=5; wait=0;
        } else if (phase==5 && wait>6) {
            mc.thePlayer.closeScreen();
            phase=6; wait=0;
        } else if (phase==6 && wait>4) {
            require(mc.currentScreen==panel && isSelected(button(panel,17)) && isSelected(button(panel,56)),"return to panel");
            pose(x,y,z);
            clickButton(mc,17); clickButton(mc,32); clickButton(mc,33);
            clickButton(mc,18);
            require(button(panel,34)!=null,"alignment accessible");
            clickButton(mc,55);
            clickButton(mc,15);
            mc.displayGuiScreen(new GuiInventory(mc.thePlayer));
            phase=7; wait=0;
        } else if (phase==7 && wait>6) {
            mc.thePlayer.closeScreen();
            phase=8; wait=0;
        } else if (phase==8 && wait>5) {
            require(mc.currentScreen==null,"inventory opened in world returns to world");
            projectionMouse(1,0);
            pose(x,y,z);
            require((int)call(view(),"facingIndex")==4 && (boolean)call(view(),"floating"),"air pose persisted");
            log("PASS inventory round trips in panel and world, layer, alignment entry and upward pose preserved");
            phase=9; wait=0;
        } else if (phase==9 && shot && wait>5) {
            MinecraftForge.EVENT_BUS.register(veto);
            clickButton(mc,13);
            phase=10;
        } else if (phase==11 && !(boolean)call(view(),"pending")) {
            // A placement receipt and the server's block correction can arrive on separate ticks.
            require(mc.currentScreen==panel || mc.currentScreen!=null && button(mc.currentScreen,13)!=null,
                "controller panel survives a veto");
            if ((!mc.theWorld.isAirBlock(x,y,z) || !button(mc.currentScreen,13).enabled) && ++rollbackTicks<50) return;
            require(mc.theWorld.isAirBlock(x,y,z) && button(mc.currentScreen,13).enabled,
                "air cell and client retry restored, block="+mc.theWorld.getBlock(x,y,z));
            pose(x,y,z);
            clickButton(mc,13);
            phase=12;
        }
    }

    void capture(Minecraft mc,File dir) {
        if (phase==13 && !bagShot) {
            ScreenShotHelper.saveScreenshot(dir,"terminal-2.2.1-bag.png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());
            bagShot=true;
        } else if (phase==14 && !homeShot) {
            ScreenShotHelper.saveScreenshot(dir,"terminal-2.2.1-home.png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());
            homeShot=true;
        } else if (phase==15 && !skyShot) {
            ScreenShotHelper.saveScreenshot(dir,"terminal-2.2.1-sky.png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());
            skyShot=true;
        } else if (phase==16 && !editShot) {
            ScreenShotHelper.saveScreenshot(dir,"terminal-2.2.1-edit.png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());
            editShot=true;
        } else if (phase==3 && !faceShot) {
            ScreenShotHelper.saveScreenshot(dir,"terminal-2.2-facing.png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());
            faceShot=true;
        } else if (phase==9 && !shot) {
            ScreenShotHelper.saveScreenshot(dir,"terminal-2.2-floating.png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());
            shot=true;
        }
    }

    boolean server(EntityPlayerMP p) {
        if (phase==10 && veto.fired) {
            MinecraftForge.EVENT_BUS.unregister(veto);
            require(p.worldObj.isAirBlock(x,y,z) && p.inventory.mainInventory[9]!=null,"rejected air placement preserves item");
            log("PASS protected floating placement rolled back without debit");
            phase=11;
        }
        if (phase!=12 || p.worldObj.getTileEntity(x,y,z)==null) return false;
        IGregTechTileEntity gt=(IGregTechTileEntity)p.worldObj.getTileEntity(x,y,z);
        require(gt.getMetaTileEntity().getClass().getSimpleName().equals("MTEForgeOfGods")
            && gt.getFrontFacing()==ForgeDirection.UP && p.inventory.mainInventory[9]==null,
            "upward forge placed and debited once");
        for (ForgeDirection d:ForgeDirection.VALID_DIRECTIONS)
            require(p.worldObj.isAirBlock(x+d.offsetX,y+d.offsetY,z+d.offsetZ),"no scaffolding");
        require(p.inventory.mainInventory[4].stackSize==2 && p.inventory.mainInventory[8].stackSize==16,"hotbar stacks untouched");
        log("PASS survival Forge of Gods over 40 blocks away, facing UP in empty air, six empty neighbors and one controller charged");
        p.playerNetServerHandler.setPlayerLocation(homeX+.5,161,homeZ-11.5,0,12.32f);
        return true;
    }
}
