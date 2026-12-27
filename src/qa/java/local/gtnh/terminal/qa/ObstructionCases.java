package local.gtnh.terminal.qa;

import static local.gtnh.terminal.qa.TerminalValidation.*;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.api.enums.ItemList;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import local.gtnh.terminal.AdvancedTerminal;
import local.gtnh.terminal.ObstructionReport.Mark;
import local.gtnh.terminal.Settings;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.World;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;

/** Run only in the validation mod's fresh, owned flat world. */
public final class ObstructionCases {
    private final int x, z, y = 124;
    private int ticks, wait, serverTicks, warnings, missing;
    private volatile int step;
    private boolean shot;
    private Block front;
    private int meta;
    private final Field active;
    private final String[] types = {"MTEOreWashingPlant","MTEIndustrialSifter","MTEIndustrialCentrifuge","MTEIndustrialMacerator"};
    private final int[][] hatches = {{0,1,0,0,-1,0},{0,0,1,0,0,-1},{-1,-2,0,-1,2,0},{0,1,0,0,2,0}};

    ObstructionCases(EntityPlayerMP p) throws Exception {
        active = Class.forName("local.gtnh.terminal.client.ObstructionOverlay").getDeclaredField("marks");
        active.setAccessible(true);
        World w = p.worldObj;
        w.setWorldTime(6000);
        x=(int)Math.floor(p.posX)+8;
        z=(int)Math.floor(p.posZ);
        for (int i=-14;i<=10;i++) for (int k=-7;k<=7;k++) w.setBlock(x+i,y-2,z+k,Blocks.stonebrick);
        p.playerNetServerHandler.setPlayerLocation(x-9.5,y+1,z-3.5,-71,1);
        Arrays.fill(p.inventory.mainInventory,null);
        p.inventory.currentItem = 0;
        p.inventory.mainInventory[0]=new ItemStack(AdvancedTerminal.ITEM);
        p.sendContainerToPlayer(p.inventoryContainer);
        MinecraftForge.EVENT_BUS.register(this);
        for (int n=0;n<types.length;n++) {
            int cz=at(n);
            ItemStack item=controllerNamed(types[n]);
            require(((ItemBlock)item.getItem()).placeBlockAt(item,p,w,x,y,cz,1,.5f,.5f,.5f,item.getItemDamage()),types[n]);
            IGregTechTileEntity tile=(IGregTechTileEntity)w.getTileEntity(x,y,cz);
            tile.setFrontFacing(ForgeDirection.WEST);
            MTEEnhancedMultiBlockBase<?> machine=(MTEEnhancedMultiBlockBase<?>)tile.getMetaTileEntity();
            machine.construct(new Settings(p.getHeldItem()).trigger(p.getHeldItem(),machine),false);
            int[] a=hatches[n];
            machine(p,x+a[0],y+a[1],cz+a[2],ItemList.Hatch_Maintenance,ForgeDirection.WEST);
            machine(p,x+a[3],y+a[4],cz+a[5],ItemList.Hatch_Muffler_LV,ForgeDirection.WEST);
            machine.checkStructure(true,tile);
            require(machine.mMaintenanceHatches.size()==1 && machine.mMufflerHatches.size()==1,
                types[n]+" must register both hatches before checking the quota");
            if (n==1) checkOriginalFilter(machine,p,cz);
        }
        front=w.getBlock(x,y+4,z-1);
        meta=w.getBlockMetadata(x,y+4,z-1);
        require(front!=Blocks.air,"sifter casing exists");
    }

    @SuppressWarnings({"rawtypes","unchecked"})
    private void checkOriginalFilter(MTEEnhancedMultiBlockBase machine,EntityPlayerMP p,int cz) {
        ItemStack trigger = new Settings(p.getHeldItem()).trigger(p.getHeldItem(),machine);
        for (com.gtnewhorizon.structurelib.structure.IStructureElement element :
            machine.getStructureDefinition().getStructureFor("main")) {
            if (!(element instanceof com.gtnewhorizon.structurelib.structure.IStructureElementChain)) continue;
            require(!element.couldBeValid(machine,p.worldObj,x,y,cz+1,trigger),
                "old placement filter must reject the already counted maintenance hatch");
            log("PASS reproduced previous false positive on a registered maintenance hatch");
            return;
        }
        throw new AssertionError("sifter hatch position definition");
    }

    private int at(int n) { return z+(n-1)*12; }

    @SubscribeEvent public void chat(ClientChatReceivedEvent e) {
        if (!(e.message instanceof ChatComponentTranslation)) return;
        String key=((ChatComponentTranslation)e.message).getKey();
        if (key.equals("terminal.billLine")) missing++;
        if (key.equals("terminal.blockedAt") || key.equals("terminal.blockedMany")) warnings++;
    }

    void server(EntityPlayerMP p) {
        if (++serverTicks<45) return;
        World w=p.worldObj;
        if (step<8 && (step&1)==0) {
            int n=step/2;
            use(p,x,y,at(n),false);
            step++;
        } else if (step==8) {
            w.setBlock(x,y+4,z-1,Blocks.stone,0,3);
            w.setBlock(x+4,y-1,z+1,Blocks.stone,0,3);
            step=9;
        } else if (step==10) {
            use(p,x,y,z,false);
            step=11;
        } else if (step==12) {
            w.setBlock(x,y+4,z-1,front,meta,3);
            step=13;
        } else if (step==14) {
            use(p,x,y,z,true);
            step=15;
        } else if (step==16) {
            use(p,x,y,at(0),false);
            step=17;
        } else if (step==18) {
            w.setBlockToAir(x+4,y-1,z+1);
            use(p,x,y,z,false);
            step=19;
        } else if (step==20) {
            machine(p,x,y+2,z+2,ItemList.Hatch_Maintenance,ForgeDirection.WEST);
            step=21;
        } else if (step==22) {
            use(p,x,y,z,false);
            step=23;
        }
    }

    @SuppressWarnings("unchecked")
    boolean client(Minecraft mc) throws Exception {
        if (++ticks>780) throw new AssertionError("obstruction timeout step "+step+" warnings="+warnings);
        if ((step&1)==0 || ++wait<12) return false;
        List<Mark> marks=(List<Mark>)active.get(null);
        int s=step;
        if (s<8) {
            require(marks.isEmpty() && warnings==0,types[s/2]+" false obstruction marks="+marks.size()+" warnings="+warnings);
            log("PASS "+types[s/2]+" accepts installed hatches and casing");
        } else if (s==9) {
            if (mc.theWorld.getBlock(x,y+4,z-1)!=Blocks.stone || mc.theWorld.getBlock(x+4,y-1,z+1)!=Blocks.stone) return false;
        } else if (s==11) {
            require(warnings==1 && marks.size()==2,"exactly two obstructions and a single message, saw "+marks.size()+" / "+warnings);
            require(marks.stream().anyMatch(m -> m.x==x && m.y==y+4 && m.z==z-1)
                && marks.stream().anyMatch(m -> m.x==x+4 && m.y==y-1 && m.z==z+1),"world coordinates");
            if (!shot) return false;
            log("PASS two real blockers, one behind the wall, received and rendered");
        } else if (s==13) {
            require(marks.size()==1 && marks.get(0).x==x+4,"replaced blocker clears independently");
            log("PASS replacing one block clears only its own highlight");
        } else if (s==15) {
            require(warnings==2 && marks.size()==1 && marks.get(0).x==x+4,"survival obstruction");
            log("PASS survival build reports only the real blocker");
        } else if (s==17) {
            require(warnings==2 && marks.isEmpty(),"clean scan clears previous marks");
            log("PASS different controller clears previous obstruction");
        } else if (s==19) {
            require(marks.isEmpty() && warnings==2 && missing==1,"missing casing alone must not be red");
            log("PASS missing material leaves the world unmarked");
        } else if (s==23) {
            require(warnings==3 && marks.size()==1 && marks.get(0).x==x && marks.get(0).y==y+2
                && marks.get(0).z==z+2,"maintenance hatch in a frame position must still be red");
            log("PASS hatch in a forbidden frame position is still highlighted");
        } else if (s==25) {
            if (wait<305) return false;
            require(marks.isEmpty(),"highlight lifetime");
            log("PASS highlight timeout");
            return true;
        }
        wait=0;
        step=s==23 ? 25 : s+1;
        return false;
    }

    void capture(Minecraft mc,File directory) {
        if (step==11 && wait>=8 && warnings==1 && !shot) {
            ScreenShotHelper.saveScreenshot(directory,"terminal-2.2.2-obstruction.png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());
            shot=true;
        }
    }
}
