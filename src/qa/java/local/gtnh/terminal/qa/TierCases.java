package local.gtnh.terminal.qa;

import static local.gtnh.terminal.qa.TerminalValidation.controllerNamed;
import static local.gtnh.terminal.qa.TerminalValidation.log;
import static local.gtnh.terminal.qa.TerminalValidation.require;
import static local.gtnh.terminal.qa.TerminalValidation.use;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.util.GlassTier;
import local.gtnh.terminal.AdvancedTerminal;
import local.gtnh.terminal.ControllerProfile;
import local.gtnh.terminal.Settings;
import local.gtnh.terminal.StructureTiers;
import local.gtnh.terminal.TerminalContainer;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.BlockEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Compare the terminal against independent, native GT creative builds at the same coordinates. */
public final class TierCases {
    private final EntityPlayerMP player;
    private final World world;
    private final int x, y, z;
    private final ItemStack terminal = new ItemStack(AdvancedTerminal.ITEM);
    private final ItemStack[] bag;
    private final Map<Integer,Map<ChunkCoordinates,ItemStack>> tiers = new LinkedHashMap<>();
    private String name;
    private IGregTechTileEntity controller;

    static void run(EntityPlayerMP p, int x, int y, int z) {
        TierCases test = new TierCases(p,x,y,z);
        test.machine("MTEDEFusionCrafter",ForgeDirection.NORTH,5,1,5,1,2,3,4,5);
        test.machine("MTESteamMacerator",ForgeDirection.NORTH,2,1,2,1);
        test.machine("MTEPCBFactory",ForgeDirection.EAST,3,1,2,3,1);
        test.machine("MTENanoForge",ForgeDirection.NORTH,4,1,2,3,4,3);
        Arrays.fill(test.bag,null);
    }

    private TierCases(EntityPlayerMP p, int x, int y, int z) {
        this.player = p;
        this.x = x; this.y = y; this.z = z;
        world = p.worldObj;
        bag = p.inventory.mainInventory;
        Arrays.fill(bag,null);
        bag[0] = terminal;
        net.minecraft.inventory.Container menu = new TerminalContainer(player);
        require(menu.enchantItem(player,Settings.REPLACE),"tier replace mode");
    }

    private void machine(String type, ForgeDirection facing, int top, int... steps) {
        name = type;
        tiers.clear();
        ItemStack model = controllerNamed(name);
        require(StructureTiers.choices(model).equals(Arrays.asList(1,2,3,4,5).subList(0,top)),name+" tiers");
        require(((ItemBlock)model.getItem()).placeBlockAt(model,player,world,x,y,z,1,.5f,.5f,.5f,model.getItemDamage()),name);
        controller = (IGregTechTileEntity)world.getTileEntity(x,y,z);
        controller.setFrontFacing(facing);
        require(ControllerProfile.select(terminal,model),name+" profile");
        for (int tier=top;tier>=1;tier--) {
            Map<ChunkCoordinates,ItemStack> shell = nativeShell(tier);
            tiers.put(tier,shell);
            if (tier != 1) clear(shell);
        }
        require(steps[0]==1,"T1 fixture");
        if (name.equals("MTEDEFusionCrafter")) checkVeto();
        if (name.equals("MTEPCBFactory")) checkObstruction();
        for (int i=1;i<steps.length;i++) {
            if (name.equals("MTEPCBFactory") && steps[i-1]==2) alternateGlass();
            convert(steps[i-1],steps[i]);
            if (name.equals("MTEDEFusionCrafter") && i==1) checkPreserve();
        }
        clear(tiers.get(steps[steps.length-1]));
        world.setBlockToAir(x,y,z);
    }

    private Map<ChunkCoordinates,ItemStack> nativeShell(int tier) {
        Settings.setChannel(terminal,ControllerProfile.TIER,tier);
        IConstructable target = (IConstructable)controller.getMetaTileEntity();
        ItemStack trigger = new Settings(terminal).trigger(terminal,target);
        require(trigger.stackSize==tier,name+" native T"+tier);
        target.construct(trigger,false);
        Map<ChunkCoordinates,ItemStack> cells = new LinkedHashMap<>();
        for (int i=x-45;i<=x+45;i++) for (int j=y-10;j<=y+54;j++) for (int k=z-45;k<=z+45;k++) {
            if (i==x && j==y && k==z) continue;
            Block block = world.getBlock(i,j,k);
            if (block==Blocks.air) continue;
            int meta = world.getBlockMetadata(i,j,k);
            ItemStack stack = new ItemStack(block,1,meta);
            require(stack.getItem()!=null && world.getTileEntity(i,j,k)==null,"plain native part "+stack);
            cells.put(new ChunkCoordinates(i,j,k),stack);
        }
        require(!cells.isEmpty(),name+" T"+tier+" native content");
        log(name+" T"+tier+" native count="+cells.size());
        return cells;
    }

    private void clear(Map<ChunkCoordinates,ItemStack> shell) {
        for (ChunkCoordinates at : shell.keySet()) world.setBlockToAir(at.posX,at.posY,at.posZ);
    }

    private boolean installed(ChunkCoordinates p, ItemStack expected) {
        return world.getBlock(p.posX,p.posY,p.posZ)==Block.getBlockFromItem(expected.getItem())
            && world.getBlockMetadata(p.posX,p.posY,p.posZ)==expected.getItemDamage();
    }

    private static String key(ItemStack s) {
        return Block.blockRegistry.getNameForObject(Block.getBlockFromItem(s.getItem()))+"@"+s.getItemDamage();
    }

    private static void count(Map<String,Integer> balance,ItemStack s,int sign) {
        if (s!=null) balance.merge(key(s),sign*s.stackSize,Integer::sum);
    }

    private void checkObstruction() {
        Map<ChunkCoordinates,ItemStack> first=tiers.get(1), second=tiers.get(2);
        ChunkCoordinates blocked=second.keySet().stream().filter(p -> !first.containsKey(p)).findFirst().get();
        world.setBlock(blocked.posX,blocked.posY,blocked.posZ,Blocks.chest);
        Object chest=world.getTileEntity(blocked.posX,blocked.posY,blocked.posZ);
        Settings.setChannel(terminal,ControllerProfile.TIER,2);
        bag[1]=second.get(blocked).copy();
        use(player,x,y,z,true);
        require(chest!=null && world.getTileEntity(blocked.posX,blocked.posY,blocked.posZ)==chest
            && ItemStack.areItemStacksEqual(bag[1],second.get(blocked)), "obstruction protects adjacent chest and bag");
        bag[1]=null;
        world.setBlockToAir(blocked.posX,blocked.posY,blocked.posZ);
        log("PASS adjacent chest blocks layout change before material debit");
    }

    private void alternateGlass() {
        Map<ChunkCoordinates,ItemStack> old=tiers.get(2);
        Block original=GlassTier.getGlassList().get(0).getLeft();
        int replaced=0;
        for (Map.Entry<ChunkCoordinates,ItemStack> e : old.entrySet()) {
            if (Block.getBlockFromItem(e.getValue().getItem())!=original) continue;
            ChunkCoordinates p=e.getKey();
            Block variant=GlassTier.getGlassList().get(1).getLeft();
            int meta=GlassTier.getGlassList().get(1).getRight();
            world.setBlock(p.posX,p.posY,p.posZ,variant,meta,3);
            e.setValue(new ItemStack(variant,1,meta));
            replaced++;
        }
        require(replaced==25,"PCB non-default glass fixture");
    }

    public static final class Veto {
        int fired;
        @SubscribeEvent public void veto(BlockEvent.PlaceEvent event) {
            fired++;
            event.setCanceled(true);
        }
    }

    private void checkVeto() {
        Map<ChunkCoordinates,ItemStack> old=tiers.get(1);
        for (Map.Entry<ChunkCoordinates,ItemStack> e : tiers.get(5).entrySet()) {
            if (installed(e.getKey(),e.getValue())) continue;
            bag[1]=e.getValue().copy();
            Settings.setChannel(terminal,ControllerProfile.TIER,5);
            Veto veto = new Veto();
            MinecraftForge.EVENT_BUS.register(veto);
            try { use(player,x,y,z,true); } finally { MinecraftForge.EVENT_BUS.unregister(veto); }
            require(veto.fired>0 && ItemStack.areItemStacksEqual(bag[1],e.getValue()),"veto does not debit");
            for (Map.Entry<ChunkCoordinates,ItemStack> current : old.entrySet())
                require(installed(current.getKey(),current.getValue()),"veto restores old part");
            bag[1]=null;
            log("PASS master-tier Forge placement veto and material rollback");
            return;
        }
        throw new AssertionError("distinct T5 parts");
    }

    private void checkPreserve() {
        for (Map.Entry<ChunkCoordinates,ItemStack> e : tiers.get(1).entrySet()) {
            if (installed(e.getKey(),e.getValue())) continue;
            bag[1]=e.getValue().copy();
            Settings.setChannel(terminal,ControllerProfile.TIER,0);
            use(player,x,y,z,true);
            require(ItemStack.areItemStacksEqual(bag[1],e.getValue()),"unset does not downgrade to T1");
            ControllerProfile.select(terminal,controllerNamed("MTEPCBFactory"));
            Settings.setChannel(terminal,ControllerProfile.TIER,1);
            use(player,x,y,z,true);
            require(ItemStack.areItemStacksEqual(bag[1],e.getValue()),"foreign model cannot downgrade");
            ControllerProfile.select(terminal,controllerNamed(name));
            bag[1]=null;
            log("PASS no implicit T1 downgrade or cross-model replacement");
            return;
        }
    }

    private void convert(int from,int to) {
        Map<ChunkCoordinates,ItemStack> old = tiers.get(from), desired = tiers.get(to);
        Map<String,Integer> balance = new LinkedHashMap<>();
        for (ItemStack s : old.values()) count(balance,s,1);
        for (ItemStack s : desired.values()) count(balance,s,-1);
        String id=name+" T"+from+" -> T"+to;
        Settings.setChannel(terminal,ControllerProfile.TIER,to);
        int rounds=0;
        int last=Integer.MAX_VALUE;
        long started=System.nanoTime();
        while (true) {
            Map<String,Integer> missing = new LinkedHashMap<>();
            Map<String,ItemStack> materials = new LinkedHashMap<>();
            for (Map.Entry<ChunkCoordinates,ItemStack> e : desired.entrySet()) {
                if (installed(e.getKey(),e.getValue())) continue;
                String key = key(e.getValue());
                missing.merge(key,1,Integer::sum);
                materials.put(key,e.getValue());
            }
            int surplus=0;
            for (ChunkCoordinates p : old.keySet()) {
                if (!desired.containsKey(p) && world.getBlock(p.posX,p.posY,p.posZ)!=Blocks.air) surplus++;
            }
            int left=surplus+missing.values().stream().mapToInt(Integer::intValue).sum();
            if (left==0) break;
            require(left<last && rounds<30,id+" stalled, surplus="+surplus+" missing="+missing);
            last=left;
            int slot=1;
            for (Map.Entry<String,Integer> e : missing.entrySet()) {
                int amount=e.getValue();
                while (slot<30 && amount>0) {
                    ItemStack stock=materials.get(e.getKey()).copy();
                    stock.stackSize=Math.min(stock.getMaxStackSize(),amount);
                    bag[slot++]=stock;
                    count(balance,stock,1);
                    amount-=stock.stackSize;
                }
            }
            use(player,x,y,z,true);
            require(world.getTileEntity(x,y,z)==controller,id+" controller preserved");
            rounds++;
            for (int i=1;i<bag.length;i++) {
                count(balance,bag[i],-1);
                bag[i]=null;
            }
        }
        balance.values().removeIf(n -> n==0);
        require(rounds>0 && balance.isEmpty(),id+" debit/refund mismatch "+balance);
        use(player,x,y,z,true);
        for (int i=1;i<bag.length;i++) require(bag[i]==null,id+" duplicate refund");
        for (Map.Entry<ChunkCoordinates,ItemStack> e : desired.entrySet())
            require(installed(e.getKey(),e.getValue()),id+" repeated operation changed shell");
        log("PASS "+id+" rounds="+rounds+" parts="+desired.size()+" balanced in "+(System.nanoTime()-started)/1000000+" ms");
    }
}
