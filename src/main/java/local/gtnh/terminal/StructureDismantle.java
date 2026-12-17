package local.gtnh.terminal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.gtnewhorizon.structurelib.ChannelDescription;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.structure.AutoPlaceEnvironment;
import com.gtnewhorizon.structurelib.structure.ISpecialItemBlock;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElement.BlocksToPlace;
import com.gtnewhorizon.structurelib.structure.IStructureElementNoPlacement;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.common.blocks.BlockFrameBox;
import gtPlusPlus.xmod.gregtech.common.tileentities.machines.multi.storage.MTEPowerSubStation;
import kekztech.common.tileentities.MTELapotronicSuperCapacitor;
import kekztech.common.tileentities.MTETankTFFT;
import gtnhintergalactic.tile.TileEntitySpaceElevatorCable;
import gtnhintergalactic.tile.multi.elevator.ElevatorUtil;
import gtnhintergalactic.tile.multi.elevator.TileEntitySpaceElevator;
import net.minecraft.block.Block;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.World;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.fluids.FluidTankInfo;
import net.minecraftforge.fluids.IFluidHandler;
import org.apache.logging.log4j.LogManager;

public final class StructureDismantle {
    private static final ThreadLocal<Plan> CHECKING = new ThreadLocal<>();
    private static final ThreadLocal<DropCapture> DROPS = new ThreadLocal<>();

    static void request(IConstructable target, TileEntity controller, EntityPlayerMP actor, ItemStack trigger) {
        dismantle(target, controller, actor, trigger, Collections.emptySet());
    }

    private static void dismantle(IConstructable target, TileEntity controller, EntityPlayerMP actor,
        ItemStack trigger, Set<TileEntity> approved) {
        if (!apply(target, controller, actor, trigger, approved)) TerminalItem.say(actor, "dismantleUnsupported");
    }

    private static boolean apply(IConstructable target, TileEntity controller, EntityPlayerMP actor,
        ItemStack trigger, Set<TileEntity> approved) {
        if (CHECKING.get() != null || DROPS.get() != null) return false;
        Plan plan = new Plan(target, controller, actor, trigger);
        boolean supported = false;
        try {
            if (target instanceof MTEEnhancedMultiBlockBase) {
                MTEEnhancedMultiBlockBase<?> machine = (MTEEnhancedMultiBlockBase<?>) target;
                plan.storageCore(machine);
                CHECKING.set(plan);
                try {
                    supported = machine.checkStructure(true, machine.getBaseMetaTileEntity()) && plan.checked;
                } finally {
                    CHECKING.remove();
                }
            }
            if (plan.unloaded) {
                TerminalItem.say(actor, "structureUnloaded");
                return true;
            }
            if (!supported) {
                StructureTraversal.Result result = StructureTraversal.scan(target, plan.world, plan.trigger,
                    (machine, element, chosen, x, y, z) -> plan.consider(machine, element, chosen, x, y, z, false));
                if (result == StructureTraversal.Result.UNLOADED) {
                    TerminalItem.say(actor, "structureUnloaded");
                    return true;
                }
                supported = result == StructureTraversal.Result.COMPLETE;
            }
        } catch (RuntimeException exception) {
            LogManager.getLogger(AdvancedTerminal.ID).warn("Could not read structure for dismantling", exception);
            return false;
        }
        if (!supported) return false;

        Set<TileEntity> fluidTiles = new HashSet<>();
        for (Cell cell : plan.cells.values()) if (containsFluid(cell.tile)) fluidTiles.add(cell.tile);
        if (!approved.containsAll(fluidTiles)) {
            DismantleConfirmation.open(actor, controller,
                () -> dismantle(target, controller, actor, trigger, fluidTiles));
            return true;
        }

        ItemStack held = actor.getHeldItem();
        MeMaterials me = MeMaterials.resolve(held, plan.world, actor, MeMaterials.Access.RECOVER);
        int removed = 0, kept = 0;
        for (Cell cell : plan.cells.values()) {
            if (plan.remove(cell, actor, held, me, approved)) removed++;
            else kept++;
        }
        if (removed > 0) TerminalItem.say(actor, "dismantled", removed);
        if (kept > 0) TerminalItem.say(actor, "dismantleKept", kept);
        if (removed == 0 && kept == 0) TerminalItem.say(actor, "dismantleEmpty");
        if (removed > 0) {
            actor.inventory.markDirty();
            actor.inventoryContainer.detectAndSendChanges();
        }
        if (removed > 0 && target instanceof MTEEnhancedMultiBlockBase) {
            MTEEnhancedMultiBlockBase<?> machine = (MTEEnhancedMultiBlockBase<?>) target;
            machine.checkStructure(true, machine.getBaseMetaTileEntity());
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    public static <T> void checked(T machine, IStructureElement<T> element, World world, int x, int y, int z) {
        Plan plan = CHECKING.get();
        if (plan == null || plan.world != world || plan.target != machine) return;
        plan.checked = true;
        plan.consider(machine, (IStructureElement<Object>) element, plan.trigger, x, y, z, true);
    }

    public static void checkedUnloaded(Object machine, World world) {
        Plan plan = CHECKING.get();
        if (plan != null && plan.world == world && plan.target == machine) plan.unloaded = true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void captureDrop(EntityJoinWorldEvent event) {
        DropCapture capture = DROPS.get();
        if (capture == null || capture.world != event.world || !(event.entity instanceof EntityItem)) return;
        ItemStack drop = ((EntityItem) event.entity).getEntityItem();
        if (drop != null && drop.stackSize > 0) capture.items.add(drop.copy());
        event.setCanceled(true);
        // World can ignore cancellation for forced spawns. Such entities must be inert even if added.
        if (event.entity.forceSpawn) event.entity.setDead();
    }

    private static final class Plan {
        final IConstructable target;
        final TileEntity controller;
        final World world;
        final ItemStack trigger;
        final AutoPlaceEnvironment environment;
        final Map<ChunkCoordinates, Cell> cells = new LinkedHashMap<>();
        final Map<Item, Map<Integer, Map<String, Integer>>> variants = new LinkedHashMap<>();
        boolean checked;
        boolean unloaded;

        Plan(IConstructable target, TileEntity controller, EntityPlayerMP actor, ItemStack trigger) {
            this.target = target;
            this.controller = controller;
            world = controller.getWorldObj();
            this.trigger = trigger.copy();
            Settings.setChannel(this.trigger, Settings.HATCH, 1);
            Settings.setChannel(this.trigger, "gt_no_hatch", 0);
            environment = AutoPlaceEnvironment.fromLegacy((filter, simulate, count) -> Collections.emptyMap(),
                actor, chat -> {});
            ChannelDescription.getAll().keySet().forEach(channel -> StructureVariants.forEach(channel, (stack, value) -> {
                if (stack != null && value > 0 && stack.getItem() != null) {
                    variants.computeIfAbsent(stack.getItem(), item -> new LinkedHashMap<>())
                        .computeIfAbsent(stack.getItemDamage(), meta -> new LinkedHashMap<>()).put(channel, value);
                }
            }));
        }

        // Storage controllers check actual cells independently of the projector's tier. A partially
        // dismantled bank may no longer pass checkStructure or have its original height selected.
        void storageCore(MTEEnhancedMultiBlockBase<?> machine) {
            boolean lsc = machine instanceof MTELapotronicSuperCapacitor;
            boolean tank = machine instanceof MTETankTFFT;
            if (!lsc && !tank && !(machine instanceof MTEPowerSubStation)) return;
            int limit = tank ? 13 : lsc ? 47 : 16;
            int[] local = new int[3], offset = new int[3];
            for (int layer = 1; layer <= limit; layer++) {
                boolean found = false;
                for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                    // TFFT extends backwards. The other two start above a one- or two-layer base.
                    local[0] = a;
                    local[1] = tank ? b : -(layer + (lsc ? 1 : 0));
                    local[2] = tank ? layer : 2 + b;
                    machine.getExtendedFacing().getWorldOffset(local, offset);
                    int x = controller.xCoord + offset[0], y = controller.yCoord + offset[1],
                        z = controller.zCoord + offset[2];
                    if (y < 0 || y >= world.getHeight()) continue;
                    if (!world.blockExists(x,y,z)) {
                        unloaded = true;
                        return;
                    }
                    Block block = world.getBlock(x,y,z);
                    int meta = world.getBlockMetadata(x,y,z);
                    boolean cell = lsc ? block == kekztech.common.Blocks.lscLapotronicEnergyUnit
                            && meta > 0 && meta <= MTELapotronicSuperCapacitor.Capacitor.values().length
                        : tank ? block == kekztech.common.Blocks.tfftStorageField
                            && meta > 0 && meta <= MTETankTFFT.Field.values().length
                        : MTEPowerSubStation.getCellTier(block,meta) >= 4;
                    if (!cell || world.getTileEntity(x,y,z) != null) continue;
                    found = true;
                    cells.putIfAbsent(new ChunkCoordinates(x,y,z), new Cell(x,y,z,block,meta,null));
                }
                if (!found) break;
            }
        }

        void consider(Object machine, IStructureElement<Object> element, ItemStack chosen, int x, int y, int z,
            boolean verified) {
            if ((x == controller.xCoord && y == controller.yCoord && z == controller.zCoord)
                || !world.blockExists(x, y, z) || world.isAirBlock(x, y, z)) return;
            if (cells.containsKey(new ChunkCoordinates(x,y,z))) return;
            TileEntity tile = world.getTileEntity(x, y, z);
            Block block = world.getBlock(x, y, z);
            boolean hatch = TerminalItem.isHatchAt(tile);
            if (tile instanceof IGregTechTileEntity && !hatch && !(block instanceof BlockFrameBox)) return;
            int meta = world.getBlockMetadata(x, y, z);
            ItemStack installed = installed(block, meta, tile);
            if (installed == null) return;
            // A formed structure already accepted its installed hatch. Placement filters may reject it
            // because the machine has met its quota for that hatch type.
            // ElevatorUtil's cable element provides a placement callback but no item list.
            boolean cable = machine instanceof TileEntitySpaceElevator
                && block == gregtech.api.GregTechAPI.sSpaceElevatorCable && meta == 0
                && TileEntitySpaceElevatorCable.class.isInstance(tile)
                && element.getClass().getEnclosingClass() == ElevatorUtil.class;
            boolean matches = cable || (verified && hatch && !(element instanceof IStructureElementNoPlacement))
                || accepts(element.getBlocksToPlace(machine, world, x, y, z, chosen, environment), installed);
            if (!matches) {
                Map<String, Integer> channels = variants.getOrDefault(installed.getItem(), Collections.emptyMap())
                    .get(installed.getItemDamage());
                if (channels != null) {
                    ItemStack probe = chosen.copy();
                    channels.forEach((key, value) -> Settings.setChannel(probe, key, value));
                    matches = accepts(element.getBlocksToPlace(machine, world, x, y, z, probe, environment), installed);
                }
            }
            // Master-tier blocks (e.g. steel steam components) need not have a registered subchannel.
            // Require an exact native placement candidate, never a blanket "verified" or bounding-box match.
            if (!matches && verified && tile == null && machine instanceof MTEEnhancedMultiBlockBase) {
                ItemStack model = ((MTEEnhancedMultiBlockBase<?>)machine).getStackForm(1);
                for (int level : StructureTiers.choices(model)) {
                    if (level == chosen.stackSize) continue;
                    ItemStack probe = chosen.copy();
                    probe.stackSize = level;
                    if (accepts(element.getBlocksToPlace(machine,world,x,y,z,probe,environment),installed)) {
                        matches = true;
                        break;
                    }
                }
            }
            if (matches) cells.putIfAbsent(new ChunkCoordinates(x, y, z), new Cell(x, y, z, block, meta, tile));
        }

        private boolean remove(Cell cell, EntityPlayerMP actor, ItemStack held, MeMaterials me, Set<TileEntity> approved) {
            int x = cell.x, y = cell.y, z = cell.z;
            if (!cell.isPresent(world) || !world.canMineBlock(actor, x, y, z)
                || !actor.canPlayerEdit(x, y, z, 1, held) || cell.block.getBlockHardness(world, x, y, z) < 0
                || ForgeHooks.onBlockBreakEvent(world, actor.theItemInWorldManager.getGameType(), actor, x, y, z).isCanceled()
                || !cell.isPresent(world) || (!approved.contains(cell.tile) && containsFluid(cell.tile))) return false;
            BlockSnapshot snapshot = BlockSnapshot.getBlockSnapshot(world, x, y, z);
            DropCapture capture = new DropCapture(world);
            DROPS.set(capture);
            try {
                boolean frame = cell.block instanceof BlockFrameBox;
                if (!frame) capture.items.addAll(cell.block.getDrops(world, x, y, z, cell.meta, 0));
                // Structural glass and similar zero-drop blocks must still be returned as items.
                if (!frame && capture.items.isEmpty()) capture.items.add(installed(cell.block, cell.meta, cell.tile));
                if (!world.setBlock(x, y, z, Blocks.air, 0, 0)) return false;
                if (frame) capture.items.addAll(cell.block.getDrops(world, x, y, z, cell.meta, 0));
            } catch (RuntimeException exception) {
                snapshot.restore(true, false);
                throw exception;
            } finally {
                DROPS.remove();
            }
            if (!DismantleRecovery.recover(actor, me, capture.items)) {
                snapshot.restore(true, false);
                world.markBlockForUpdate(x, y, z);
                return false;
            }
            world.markBlockForUpdate(x, y, z);
            world.notifyBlockChange(x, y, z, cell.block);
            return true;
        }
    }

    private static boolean accepts(BlocksToPlace choices, ItemStack installed) {
        if (choices == null) return false;
        if (choices.getStacks() != null) {
            for (ItemStack stack : choices.getStacks()) if (stack != null && stack.isItemEqual(installed)) return true;
        }
        return choices.getPredicate() != null && choices.getPredicate().test(installed);
    }

    private static ItemStack installed(Block block, int meta, TileEntity tile) {
        if (block instanceof BlockFrameBox) return ((BlockFrameBox) block).getStackForm(1, meta);
        if (tile instanceof IGregTechTileEntity) {
            return ((IGregTechTileEntity) tile).getMetaTileEntity().getStackForm(1);
        }
        Item item = Item.getItemFromBlock(block);
        if (item == null) return null;
        return new ItemStack(item, 1, item instanceof ISpecialItemBlock
            ? ((ISpecialItemBlock) item).getItemMetaFromBlockMeta(block, meta) : block.damageDropped(meta));
    }

    private static boolean containsFluid(TileEntity tile) {
        if (!(tile instanceof IFluidHandler)) return false;
        for (ForgeDirection side : ForgeDirection.values()) {
            FluidTankInfo[] tanks = ((IFluidHandler) tile).getTankInfo(side);
            if (tanks == null) continue;
            for (FluidTankInfo tank : tanks) if (tank != null && tank.fluid != null && tank.fluid.amount > 0) return true;
        }
        return false;
    }

    private static final class Cell {
        final int x, y, z, meta;
        final Block block;
        final TileEntity tile;

        Cell(int x, int y, int z, Block block, int meta, TileEntity tile) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.block = block;
            this.meta = meta;
            this.tile = tile;
        }

        boolean isPresent(World world) {
            return world.blockExists(x, y, z) && world.getBlock(x, y, z) == block
                && world.getBlockMetadata(x, y, z) == meta && world.getTileEntity(x, y, z) == tile;
        }
    }

    private static final class DropCapture {
        final World world;
        final List<ItemStack> items = new ArrayList<>();

        DropCapture(World world) {
            this.world = world;
        }
    }
}
