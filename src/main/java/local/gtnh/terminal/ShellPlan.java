package local.gtnh.terminal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import com.gtnewhorizon.structurelib.StructureLibAPI;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.structure.IItemSource;
import com.gtnewhorizon.structurelib.structure.IStructureElement.PlaceResult;
import com.gtnewhorizon.structurelib.structure.IStructureWalker;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.IHeatingCoil;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.common.blocks.BlockCasings5;
import local.gtnh.terminal.mixin.StructureUtilityAccessor;
import gregtech.common.tileentities.machines.multi.MTEDistillationTower;
import gregtech.common.tileentities.machines.multi.MTECleanroom;
import gregtech.common.tileentities.machines.multi.MTEElectricBlastFurnace;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

/** Material take-off and casing construction using the installed controller's facing. */
final class ShellPlan {
    private final EntityPlayerMP actor;
    private final TileEntity controller;
    private final World world;
    private final Settings settings;
    private final MeMaterials me;
    private final List<Cell> cells = new ArrayList<>();
    private final ObstructionReport.Scan blocked = new ObstructionReport.Scan();
    private int preserved, denied, manual, unloaded;
    private boolean furnace, room;
    private int height;

    ShellPlan(EntityPlayerMP actor, TileEntity controller, Settings settings, MeMaterials me) {
        this.actor = actor;
        this.controller = controller;
        this.world = controller.getWorldObj();
        this.settings = settings;
        this.me = me;
    }
    static boolean supports(IConstructable target) {
        return target.getClass() == MTEElectricBlastFurnace.class || target.getClass() == MTEDistillationTower.class
            || target.getClass() == MTECleanroom.class;
    }
    static boolean use(IConstructable target, Settings settings) {
        return target.getClass() == MTECleanroom.class || (settings.shellOnly && supports(target));
    }
    void scan(IConstructable target, ItemStack trigger) {
        room = target.getClass() == MTECleanroom.class;
        if (room) {
            Cleanroom.read(trigger).world(controller,(x,y,z,filter) -> {
                if (!world.blockExists(x,y,z)) { unloaded++; return; }
                Block block = Cleanroom.block(filter);
                int meta = Cleanroom.meta(filter);
                if (world.getBlock(x,y,z) == block && world.getBlockMetadata(x,y,z) == meta) return;
                if (TerminalItem.isHatchAt(world.getTileEntity(x,y,z))) return;
                // Never replace a door, glass, an existing machine or anything in the interior.
                if (!world.isAirBlock(x,y,z) || world.getTileEntity(x,y,z) != null) { preserved++; return; }
                cells.add(new Cell(x,y,z,block,meta));
            });
            return;
        }
        furnace = target instanceof MTEElectricBlastFurnace;
        if (furnace) {
            MTEElectricBlastFurnace machine = (MTEElectricBlastFurnace) target;
            StructureUtilityAccessor.visit(machine.getStructureDefinition().getStructureFor("main"),
                world, machine.getExtendedFacing(), controller.xCoord, controller.yCoord, controller.zCoord,
                1, 3, 0, walker(), "gtnhterminal");
        } else {
            height = Math.max(3, Math.min(12, Settings.channel(trigger, Settings.HEIGHT)));
            MTEDistillationTower tower = (MTEDistillationTower) target;
            for (int layer = 0; layer < height; layer++) {
                String piece = layer == 0 ? "base" : layer == height - 1 ? "topHint" : "layerHint";
                StructureUtilityAccessor.visit(tower.getStructureDefinition().getStructureFor(piece),
                    world, tower.getExtendedFacing(), controller.xCoord, controller.yCoord, controller.zCoord,
                    1, layer, 0, walker(), "gtnhterminal");
            }
        }
    }
    private <T> IStructureWalker<T> walker() {
        return IStructureWalker.ignoreBlockUnloaded((element, w, x, y, z, a, b, c) -> {
            if (!w.blockExists(x,y,z)) { unloaded++; return true; }
            if (x == controller.xCoord && y == controller.yCoord && z == controller.zCoord) return true;
            boolean center = a == 0 && c == 1;
            boolean coilLayer = furnace && (b == -1 || b == -2);
            boolean mustBeAir = center && (coilLayer || (!furnace && b < 0 && -b < height - 1));
            if (mustBeAir) {
                if (!w.isAirBlock(x,y,z)) blocked.add(x,y,z);
                return true;
            }
            TileEntity tile = w.getTileEntity(x,y,z);
            boolean hatch = tile instanceof IGregTechTileEntity && ((IGregTechTileEntity) tile).getMetaTileEntity() instanceof MTEHatch;
            if (furnace && center && b == -3) {
                if (tile instanceof IGregTechTileEntity && ((IGregTechTileEntity) tile).getMetaTileEntity()
                        instanceof gregtech.api.metatileentity.implementations.MTEHatchMuffler) return true;
                if (w.isAirBlock(x,y,z)) manual++; else blocked.add(x,y,z);
                return true;
            }
            if (!coilLayer && hatch) return true;
            Block block = coilLayer ? GregTechAPI.sBlockCasings5 : casing();
            int meta = coilLayer ? BlockCasings5.getMetaFromCoilHeat(settings.material()) : casingMeta();
            Block existing = w.getBlock(x,y,z);
            if (coilLayer && existing instanceof IHeatingCoil
                && ((IHeatingCoil) existing).getCoilHeat(w.getBlockMetadata(x,y,z)) == settings.material()) return true;
            if (existing == block && w.getBlockMetadata(x,y,z) == meta) return true;
            if (tile != null || !StructureLibAPI.isBlockTriviallyReplaceable(w,x,y,z,actor)) blocked.add(x,y,z);
            else cells.add(new Cell(x,y,z,block,meta));
            return true;
        });
    }
    private Block casing() { return furnace ? GregTechAPI.sBlockCasings1 : GregTechAPI.sBlockCasings4; }
    private int casingMeta() { return furnace ? 11 : 1; }
    void report() {
        if (room) {
            bill(Cleanroom.block(false),Cleanroom.CASING);
            bill(Cleanroom.block(true),Cleanroom.FILTER);
            TerminalItem.say(actor,"roomHatches");
            feedback();
            return;
        }
        if (furnace) bill(GregTechAPI.sBlockCasings5, BlockCasings5.getMetaFromCoilHeat(settings.material()));
        bill(casing(), casingMeta());
        if (!settings.shellOnly) TerminalItem.say(actor,"hatchEstimate");
        feedback();
    }
    private void bill(Block block, int meta) {
        ItemStack example = new ItemStack(block,1,meta);
        int needed = 0;
        for (Cell cell : cells) if (cell.block == block && cell.meta == meta) needed++;
        int have = MaterialBill.available(actor,me,example);
        TerminalItem.say(actor, me == null ? "bill" : "aeBill", MaterialBill.name(example), needed, have, Math.max(0,needed-have));
    }
    void build(IItemSource inventory, int budget) {
        build(inventory,budget,0,false);
    }
    int build(IItemSource inventory, int budget, long previous, boolean batch) {
        int placed = 0;
        MaterialBill bill = new MaterialBill();
        for (Cell cell : cells) {
            if (batch && placed >= budget) break;
            if (room && (!world.blockExists(cell.x,cell.y,cell.z)
                || !world.isAirBlock(cell.x,cell.y,cell.z) || world.getTileEntity(cell.x,cell.y,cell.z) != null)) {
                preserved++;
                continue;
            }
            ItemStack example = new ItemStack(cell.block,1,cell.meta);
            if (!world.canMineBlock(actor,cell.x,cell.y,cell.z) || !actor.canPlayerEdit(cell.x,cell.y,cell.z,1,example)) {
                denied++;
                continue;
            }
            // Precise mode stops after one budget. Include all untouched cells in the bill.
            if (placed >= budget) {
                if (!actor.capabilities.isCreativeMode) bill.add(example);
                continue;
            }
            IItemSource source = actor.capabilities.isCreativeMode
                ? (filter, simulate, count) -> filter.test(example) ? Collections.singletonMap(example,1) : Collections.emptyMap()
                : inventory;
            if (StructureUtility.survivalPlaceBlock(cell.block,cell.meta,world,cell.x,cell.y,cell.z,source,actor,null)
                    == PlaceResult.ACCEPT && world.getBlock(cell.x,cell.y,cell.z) == cell.block) placed++;
            else if (!actor.capabilities.isCreativeMode) bill.add(example);
        }
        if (batch && placed == budget && cells.size() > placed) return placed;
        if (placed == cells.size() && blocked.count() == 0 && preserved == 0 && denied == 0 && unloaded == 0) {
            blocked.report(actor);
            TerminalItem.say(actor, room ? "roomDone" : manual == 0 ? "constructionDone" : "shellNeedsMuffler", previous+placed);
        } else {
            TerminalItem.say(actor, "shellPlaced", previous+placed, cells.size() - placed);
            feedback();
            bill.report(actor,me);
        }
        return 0;
    }
    private void feedback() {
        if (manual != 0) TerminalItem.say(actor,"muffler");
        blocked.report(actor);
        if (preserved != 0) TerminalItem.say(actor,"roomPreserved",preserved);
        if (denied != 0) TerminalItem.say(actor,"shellDenied",denied);
        if (unloaded != 0) TerminalItem.say(actor,"unloaded",unloaded);
    }
    private static final class Cell {
        final int x,y,z,meta;
        final Block block;
        Cell(int x,int y,int z,Block block,int meta) {
            this.x=x; this.y=y; this.z=z; this.block=block; this.meta=meta;
        }
    }
}
