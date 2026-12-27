package local.gtnh.terminal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;

import com.gtnewhorizon.structurelib.alignment.IAlignment;
import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.structure.AutoPlaceEnvironment;
import com.gtnewhorizon.structurelib.structure.IItemSource;
import com.gtnewhorizon.structurelib.structure.ISpecialItemBlock;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElement.BlocksToPlace;
import com.gtnewhorizon.structurelib.util.ItemStackPredicate.NBTMode;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.ForgeEventFactory;

public final class StructureReplacement {
    // A large downgrade can fill several backpacks. Resume only the exact unrecovered cells
    // on this live controller, after checking the completed target again. Never scan a box.
    private static final Map<TileEntity, Remainder> LEFTOVERS = new WeakHashMap<>();
    private final IConstructable target;
    private final World world;
    private final TileEntity controller;
    private final Map<ChunkCoordinates, TierLayout.Part> retire = new LinkedHashMap<>();
    private Change layoutChange;
    private final ObstructionReport.Scan obstructed = new ObstructionReport.Scan();
    private final AutoPlaceEnvironment environment;
    private final Map<String, Map<Item, Map<Integer, Integer>>> variants = new LinkedHashMap<>();
    private final Map<ChunkCoordinates, Swap> swaps = new LinkedHashMap<>();

    private StructureReplacement(IConstructable target, TileEntity controller, EntityPlayerMP actor, MeMaterials me) {
        this.target = target;
        this.controller = controller;
        world = controller.getWorldObj();
        IItemSource source = TerminalItem.materials(actor, me);
        environment = AutoPlaceEnvironment.fromLegacy(
            (filter, simulate, count) -> source.take(filter, true, count), actor, chat -> {});
    }

    static boolean apply(IConstructable target, TileEntity controller, EntityPlayerMP actor,
        ItemStack held, ItemStack trigger, Settings settings, MeMaterials me) {
        StructureReplacement plan = new StructureReplacement(target, controller, actor, me);
        plan.loadVariants(Settings.COIL);
        Settings.setChannel(trigger, Settings.COIL, settings.coil + 1);
        ChannelDataAccessor.iterateChannelData(held).forEach(entry -> {
            String key = entry.getKey();
            if (entry.getValue() > 0 && !ControllerProfile.isReference(key) && !Settings.COIL.equals(key) && !Settings.HEIGHT.equals(key)
                && !Settings.LENGTH.equals(key) && !Settings.HATCH.equals(key)) plan.loadVariants(key);
        });
        StructureTraversal.Result result = StructureTraversal.scan(target, plan.world, trigger, plan::planSwap);
        if (result == StructureTraversal.Result.COMPLETE && Settings.channel(held, ControllerProfile.TIER) > 0) {
            result = plan.planTier(actor, held, trigger);
        }
        if (result == StructureTraversal.Result.UNLOADED) {
            TerminalItem.say(actor, "structureUnloaded");
            return true;
        }
        if (result != StructureTraversal.Result.COMPLETE) return false;
        plan.execute(actor, me);
        return true;
    }

    private StructureTraversal.Result planTier(EntityPlayerMP actor, ItemStack held, ItemStack trigger) {
        ItemStack model = ControllerProfile.selected(held);
        if (model == null || !(target instanceof MTEEnhancedMultiBlockBase)
            || ((MTEEnhancedMultiBlockBase<?>)target).getBaseMetaTileEntity() != controller
            || ((MTEEnhancedMultiBlockBase<?>)target).getBaseMetaTileEntity().getMetaTileID() != model.getItemDamage()
            || Settings.channel(held, ControllerProfile.TIER) != trigger.stackSize) return StructureTraversal.Result.COMPLETE;
        List<Integer> levels = StructureTiers.choices(model);
        if (!levels.contains(trigger.stackSize)) return StructureTraversal.Result.COMPLETE;

        TierLayout desired = new TierLayout(trigger.stackSize);
        StructureTraversal.Result result = desired.read(target, controller, trigger, actor);
        if (result != StructureTraversal.Result.COMPLETE) return result;
        List<TierLayout> alternatives = new ArrayList<>();
        TierLayout source = null;
        int best = 0;
        for (int level : levels) {
            if (level == desired.tier) continue;
            TierLayout other = new TierLayout(level);
            result = other.read(target, controller, trigger, actor);
            if (result != StructureTraversal.Result.COMPLETE) return result;
            alternatives.add(other);
            int score = other.match(world, desired, swaps.keySet());
            if (score > best) {
                source = other;
                best = score;
            }
        }
        Remainder previousRun = LEFTOVERS.get(controller);
        if (previousRun != null && previousRun.change.to != desired.tier) LEFTOVERS.remove(controller);
        if (previousRun != null && previousRun.matches(actor,target,desired.tier)
            && desired.match(world,desired,Collections.emptySet()) > 0) {
            layoutChange = previousRun.change;
            previousRun.parts.forEach((p,part) -> {
                if (!desired.cells.containsKey(p) && part.installed(world,p)) retire.put(p,part);
            });
            if (retire.isEmpty()) LEFTOVERS.remove(controller);
            return StructureTraversal.Result.COMPLETE;
        }
        // Some machines change materials in place, others add entire pieces or move the main piece.
        // For the latter, never infer ownership from the union of all possible footprints.
        boolean reshape = source != null && !source.cells.keySet().equals(desired.cells.keySet());
        if (reshape) {
            layoutChange = new Change(ControllerProfile.TIER, source.tier, desired.tier);
            for (Map.Entry<ChunkCoordinates,TierLayout.Part> entry : source.cells.entrySet()) {
                ChunkCoordinates pos = entry.getKey();
                if (!desired.cells.containsKey(pos) && entry.getValue().installed(world, pos))
                    retire.put(pos,entry.getValue());
            }
            for (ChunkCoordinates pos : desired.occupiedAir) {
                if (!desired.cells.containsKey(pos) && !retire.containsKey(pos))
                    obstructed.add(pos.posX,pos.posY,pos.posZ);
            }
        }
        List<TierLayout> candidates = new ArrayList<>();
        for (TierLayout other : alternatives) {
            if (other.cells.keySet().equals(desired.cells.keySet())) candidates.add(other);
        }
        if (source == null && candidates.size() < alternatives.size()
            && desired.match(world,desired,swaps.keySet()) == 0) TerminalItem.say(actor,"tierUnknown");
        if (source != null) {
            candidates.remove(source);
            candidates.add(0,source);
        }
        for (Map.Entry<ChunkCoordinates,TierLayout.Part> entry : desired.cells.entrySet()) {
            ChunkCoordinates pos = entry.getKey();
            TierLayout.Part next = entry.getValue();
            if (next == TierLayout.Part.OPAQUE || next.installed(world,pos) || swaps.containsKey(pos)) continue;
            int x=pos.posX, y=pos.posY, z=pos.posZ;
            if (TerminalItem.isHatchAt(world.getTileEntity(x,y,z))) continue;
            if (world.getBlock(x,y,z) == Blocks.air) {
                if (reshape && !source.cells.containsKey(pos)) {
                    swaps.put(pos,new Swap(Blocks.air,0,null,next.block,next.meta,next.item,layoutChange));
                }
                continue;
            }
            for (TierLayout previous : candidates) {
                TierLayout.Part old = previous.cells.get(pos);
                if (old == null || !old.installed(world,pos)) continue;
                swaps.put(pos,new Swap(old.block,old.meta,old.item,next.block,next.meta,next.item,
                    new Change(ControllerProfile.TIER,previous.tier,desired.tier)));
                break;
            }
            if (reshape && !swaps.containsKey(pos)) obstructed.add(x,y,z);
        }
        return StructureTraversal.Result.COMPLETE;
    }

    private void loadVariants(String channel) {
        Map<Item, Map<Integer, Integer>> values = new LinkedHashMap<>();
        StructureVariants.forEach(channel, (stack, value) -> {
            if (value > 0 && stack != null && stack.getItem() instanceof ItemBlock && !stack.hasTagCompound()) {
                values.computeIfAbsent(stack.getItem(), item -> new LinkedHashMap<>()).put(stack.getItemDamage(), value);
            }
        });
        if (!values.isEmpty()) variants.put(channel, values);
    }

    private <T> void planSwap(T machine, IStructureElement<T> element, ItemStack trigger, int x, int y, int z) {
        Block block = world.getBlock(x, y, z);
        Item item = Item.getItemFromBlock(block);
        if (!(item instanceof ItemBlock)) return;
        int meta = world.getBlockMetadata(x, y, z);
        if (block.hasTileEntity(meta) || world.getTileEntity(x, y, z) != null) return;
        ItemStack old = new ItemStack(item, 1, item instanceof ISpecialItemBlock
            ? ((ISpecialItemBlock) item).getItemMetaFromBlockMeta(block, meta) : block.damageDropped(meta));
        BlocksToPlace requested = null;
        for (Map.Entry<String, Map<Item, Map<Integer, Integer>>> entry : variants.entrySet()) {
            String channel = entry.getKey();
            Map<Item, Map<Integer, Integer>> values = entry.getValue();
            Integer from = variant(values, old);
            if (from == null) continue;
            if (requested == null) requested = element.getBlocksToPlace(machine, world, x, y, z, trigger, environment);
            if (requested == null || requested.getStacks() == null || contains(requested, old)) return;

            // Verify that this position accepts the installed block when only this channel changes.
            ItemStack previousTrigger = trigger.copy();
            Settings.setChannel(previousTrigger, channel, from);
            BlocksToPlace previous = element.getBlocksToPlace(machine, world, x, y, z, previousTrigger, environment);
            if (!contains(previous, old)) continue;
            Swap candidate = null;
            for (ItemStack stack : requested.getStacks()) {
                Integer to = variant(values, stack);
                if (to == null || from.equals(to) || stack.hasTagCompound() || contains(previous, stack)) continue;
                Block nextBlock = Block.getBlockFromItem(stack.getItem());
                int nextMeta = placementMeta(nextBlock, stack);
                if (nextMeta < 0 || nextMeta > 15 || nextBlock.hasTileEntity(nextMeta)) continue;
                ItemStack replacement = stack.copy();
                replacement.stackSize = 1;
                if (candidate == null || old.getItem() == replacement.getItem()) {
                    candidate = new Swap(block, meta, old, nextBlock, nextMeta, replacement, new Change(channel, from, to));
                }
                if (old.getItem() == replacement.getItem()) break;
            }
            if (candidate != null) {
                swaps.putIfAbsent(new ChunkCoordinates(x, y, z), candidate);
                return;
            }
        }
    }

    private static Integer variant(Map<Item, Map<Integer, Integer>> values, ItemStack stack) {
        Map<Integer, Integer> metas = stack == null ? null : values.get(stack.getItem());
        return metas == null ? null : metas.get(stack.getItemDamage());
    }

    private static boolean contains(BlocksToPlace choices, ItemStack wanted) {
        if (choices == null || choices.getStacks() == null) return false;
        for (ItemStack stack : choices.getStacks()) if (matches(stack, wanted)) return true;
        return false;
    }

    static int placementMeta(Block block, ItemStack stack) {
        ItemBlock item = (ItemBlock) stack.getItem();
        if (!(item instanceof ISpecialItemBlock)) return item.getMetadata(stack.getItemDamage());
        for (int meta = 0; meta < 16; meta++) {
            if (((ISpecialItemBlock) item).getItemMetaFromBlockMeta(block, meta) == stack.getItemDamage()) return meta;
        }
        return -1;
    }

    private void execute(EntityPlayerMP actor, MeMaterials me) {
        obstructed.report(actor);
        if (obstructed.count() > 0) {
            TerminalItem.say(actor, "tierObstructed", obstructed.count());
            return;
        }
        List<ItemStack> absent = new ArrayList<>();
        MaterialBill bill = new MaterialBill();
        Map<Change, Integer> changed = new LinkedHashMap<>();
        Map<Failure, Integer> failures = new LinkedHashMap<>();
        for (Map.Entry<ChunkCoordinates, Swap> entry : swaps.entrySet()) {
            Swap swap = entry.getValue();
            ChunkCoordinates pos = entry.getKey();
            // A missing glass type should not trigger thousands of full ME inventory scans.
            if (absent.stream().anyMatch(swap.replacement::isItemEqual)) {
                bill.add(swap.replacement);
                failures.merge(Failure.MATERIALS, 1, Integer::sum);
                continue;
            }
            Failure failure = replace(world, pos.posX, pos.posY, pos.posZ, swap, actor, me);
            if (failure == null) {
                changed.merge(swap.change, 1, Integer::sum);
                if (swap.refund != null) absent.removeIf(swap.refund::isItemEqual);
            } else {
                if (failure == Failure.MATERIALS) {
                    absent.add(swap.replacement);
                    bill.add(swap.replacement);
                }
                failures.merge(failure, 1, Integer::sum);
            }
        }
        int removed = 0;
        // Keep the old footprint intact on a shortage. A later click can still identify the source.
        if (failures.isEmpty() && !retire.isEmpty()) {
            Map<ChunkCoordinates,TierLayout.Part> remaining = new LinkedHashMap<>();
            for (Map.Entry<ChunkCoordinates,TierLayout.Part> entry : retire.entrySet()) {
                Failure failure = recover(entry.getKey(),entry.getValue(),actor,me);
                if (failure == null) removed++;
                else {
                    remaining.put(entry.getKey(),entry.getValue());
                    failures.merge(failure,1,Integer::sum);
                }
            }
            if (remaining.isEmpty()) LEFTOVERS.remove(controller);
            else LEFTOVERS.put(controller,new Remainder(actor,target,layoutChange,remaining));
        }
        if (!changed.isEmpty() || removed > 0) {
            TerminalItem.syncConstructionInventory(actor);
            if (target instanceof MTEEnhancedMultiBlockBase) {
                MTEEnhancedMultiBlockBase<?> machine = (MTEEnhancedMultiBlockBase<?>) target;
                machine.checkStructure(true, machine.getBaseMetaTileEntity());
            }
        }
        if (layoutChange != null && (removed > 0 || changed.containsKey(layoutChange))) {
            TerminalItem.say(actor, "tierChanged", layoutChange.from, layoutChange.to,
                changed.getOrDefault(layoutChange,0), removed);
            changed.remove(layoutChange);
        }
        changed.forEach((change, count) -> {
            if (ControllerProfile.TIER.equals(change.channel))
                TerminalItem.say(actor, "tierReplaced", change.from, change.to, count);
            else TerminalItem.say(actor, "structureReplaced", count, componentName(change.channel), change.from, change.to);
        });
        failures.forEach((failure, count) -> TerminalItem.say(actor, failure.message, count));
        // Previously unavailable replacements may have been returned by a later swap.
        bill.report(actor,me);
    }

    private Failure recover(ChunkCoordinates pos, TierLayout.Part old, EntityPlayerMP actor, MeMaterials me) {
        int x=pos.posX, y=pos.posY, z=pos.posZ;
        if (me == null && actor.inventory.getFirstEmptyStack() < 0) {
            boolean room = false;
            for (ItemStack stack : actor.inventory.mainInventory) {
                if (matches(stack, old.item) && stack.stackSize < stack.getMaxStackSize()
                    && stack.stackSize < actor.inventory.getInventoryStackLimit()) {
                    room = true;
                    break;
                }
            }
            if (!room) return Failure.SPACE;
        }
        if (!world.blockExists(x,y,z) || !old.installed(world,pos) || !world.canMineBlock(actor,x,y,z)
            || !actor.canPlayerEdit(x,y,z,1,actor.getHeldItem()) || old.block.getBlockHardness(world,x,y,z) < 0
            || ForgeHooks.onBlockBreakEvent(world,actor.theItemInWorldManager.getGameType(),actor,x,y,z).isCanceled()
            || !old.installed(world,pos)) return Failure.WORLD;
        BlockSnapshot snapshot = BlockSnapshot.getBlockSnapshot(world,x,y,z);
        if (!world.setBlock(x,y,z,Blocks.air,0,0)) return Failure.WORLD;
        if (!DismantleRecovery.recover(actor,me,Collections.singletonList(old.item))) {
            snapshot.restore(true,false);
            world.markBlockForUpdate(x,y,z);
            return Failure.SPACE;
        }
        world.markBlockForUpdate(x,y,z);
        world.notifyBlockChange(x,y,z,old.block);
        return null;
    }

    private static Object componentName(String channel) {
        String key = Settings.COIL.equals(channel) ? "terminal.coil"
            : Settings.GLASS.equals(channel) ? "terminal.glass" : "terminal.channel." + channel;
        return StatCollector.canTranslate(key) ? new ChatComponentTranslation(key) : channel.replace('_', ' ');
    }

    private enum Failure {
        MATERIALS("replaceMissingMaterials"), SPACE("replaceNoSpace"), WORLD("replaceWorldRejected"),
        NETWORK("replaceNetworkRejected");

        final String message;
        Failure(String message) { this.message = message; }
    }

    private static boolean supplies(ItemStack stack, ItemStack template) {
        return stack != null && stack.stackSize > 0 && stack.isItemEqual(template)
            && NBTMode.IGNORE_KNOWN_INSIGNIFICANT_TAGS.test(template.getTagCompound(), stack.getTagCompound());
    }

    private static Failure replace(World world, int x, int y, int z, Swap swap, EntityPlayerMP actor, MeMaterials me) {
        ItemStack replacement = swap.replacement;
        if (!world.blockExists(x, y, z) || !world.canMineBlock(actor, x, y, z)
            || !actor.canPlayerEdit(x, y, z, 1, replacement)) return Failure.WORLD;
        ItemStack refund = swap.refund;
        ItemStack[] inventory = actor.inventory.mainInventory;
        int source = -1;
        int destination = -1;
        ItemStack meSupply = null;
        if (me != null) {
            meSupply = me.takeOne(replacement, true) ? replacement : me.takeOne(s -> supplies(s, replacement), true);
        }
        if (meSupply == null) {
            for (int slot = 0; slot < inventory.length; slot++) {
                ItemStack stack = inventory[slot];
                if (supplies(stack, replacement) && (source < 0 || stack.stackSize == 1)) source = slot;
                if (stack == null && destination < 0) destination = slot;
                if (refund != null && matches(stack, refund) && stack.stackSize < stack.getMaxStackSize()
                    && stack.stackSize < actor.inventory.getInventoryStackLimit()) destination = slot;
            }
            if (source < 0) return Failure.MATERIALS;
            if (destination < 0 && inventory[source].stackSize == 1) destination = source;
            if (refund != null && destination < 0) return Failure.SPACE;
        }
        if (!swap.unchanged(world,x,y,z)) return Failure.WORLD;
        if (refund != null && (swap.oldBlock.getBlockHardness(world,x,y,z) < 0
            || ForgeHooks.onBlockBreakEvent(world, actor.theItemInWorldManager.getGameType(), actor, x, y, z).isCanceled()
            || !swap.unchanged(world,x,y,z))) return Failure.WORLD;
        BlockSnapshot snapshot = BlockSnapshot.getBlockSnapshot(world, x, y, z);
        boolean placed = swap.oldBlock == swap.newBlock
            ? world.setBlockMetadataWithNotify(x, y, z, swap.newMeta, 0)
            : world.setBlock(x, y, z, swap.newBlock, swap.newMeta, 0);
        if (!placed) return Failure.WORLD;
        boolean allowed = !ForgeEventFactory.onPlayerBlockPlace(actor, snapshot, ForgeDirection.UP).isCanceled()
            && world.getBlock(x, y, z) == swap.newBlock && world.getBlockMetadata(x, y, z) == swap.newMeta;
        Failure failure = allowed ? null : Failure.WORLD;
        if (allowed && meSupply != null) {
            if (!(refund == null ? me.takeOne(meSupply,false) : me.exchange(meSupply, refund))) failure = Failure.NETWORK;
        }
        else if (allowed) {
            if (!supplies(inventory[source], replacement)) failure = Failure.MATERIALS;
            else if (refund != null && !canRefund(inventory, source, destination, refund, actor)) failure = Failure.SPACE;
            else {
                if (--inventory[source].stackSize == 0) inventory[source] = null;
                if (refund != null) {
                    if (inventory[destination] == null) inventory[destination] = refund;
                    else inventory[destination].stackSize++;
                }
            }
        }
        if (failure != null) {
            snapshot.restore(true, false);
            world.markBlockForUpdate(x, y, z);
            return failure;
        }
        world.markBlockForUpdate(x, y, z);
        if (swap.oldBlock != swap.newBlock) world.notifyBlockChange(x, y, z, swap.oldBlock);
        return null;
    }

    private static boolean canRefund(ItemStack[] inventory, int source, int destination, ItemStack refund,
        EntityPlayerMP actor) {
        ItemStack stack = inventory[destination];
        if (source == destination) return stack.stackSize == 1;
        return stack == null || (matches(stack, refund) && stack.stackSize < stack.getMaxStackSize()
            && stack.stackSize < actor.inventory.getInventoryStackLimit());
    }

    private static boolean matches(ItemStack stack, ItemStack template) {
        return stack != null && stack.stackSize > 0 && stack.isItemEqual(template)
            && ItemStack.areItemStackTagsEqual(stack, template);
    }

    private static final class Remainder {
        final UUID player;
        final Object facing;
        final Change change;
        final Map<ChunkCoordinates,TierLayout.Part> parts;

        Remainder(EntityPlayerMP actor, IConstructable target, Change change, Map<ChunkCoordinates,TierLayout.Part> parts) {
            this.player = actor.getUniqueID();
            this.facing = ((IAlignment)target).getExtendedFacing();
            this.change = change;
            this.parts = parts;
        }

        boolean matches(EntityPlayerMP actor, IConstructable target, int tier) {
            return player.equals(actor.getUniqueID()) && change.to == tier
                && facing == ((IAlignment)target).getExtendedFacing();
        }
    }

    private static final class Swap {
        final Block oldBlock, newBlock;
        final int oldMeta, newMeta;
        final ItemStack refund, replacement;
        final Change change;

        boolean unchanged(World world, int x, int y, int z) {
            return world.getBlock(x,y,z) == oldBlock && world.getBlockMetadata(x,y,z) == oldMeta
                && world.getTileEntity(x,y,z) == null;
        }

        Swap(Block oldBlock, int oldMeta, ItemStack refund, Block newBlock, int newMeta,
            ItemStack replacement, Change change) {
            this.oldBlock = oldBlock;
            this.oldMeta = oldMeta;
            this.refund = refund;
            this.newBlock = newBlock;
            this.newMeta = newMeta;
            this.replacement = replacement;
            this.change = change;
        }
    }

    private static final class Change {
        final String channel;
        final int from, to;

        Change(String channel, int from, int to) {
            this.channel = channel;
            this.from = from;
            this.to = to;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Change)) return false;
            Change change = (Change) other;
            return channel.equals(change.channel) && from == change.from && to == change.to;
        }

        @Override
        public int hashCode() {
            return Objects.hash(channel, from, to);
        }
    }
}
