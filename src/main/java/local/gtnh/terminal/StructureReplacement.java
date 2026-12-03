package local.gtnh.terminal;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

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
    private final IConstructable target;
    private final World world;
    private final AutoPlaceEnvironment environment;
    private final Map<String, Map<Item, Map<Integer, Integer>>> variants = new LinkedHashMap<>();
    private final Map<ChunkCoordinates, Swap> swaps = new LinkedHashMap<>();

    private StructureReplacement(IConstructable target, TileEntity controller, EntityPlayerMP actor, MeMaterials me) {
        this.target = target;
        world = controller.getWorldObj();
        IItemSource source = me == null ? TerminalItem.backpack(actor) : me;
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
        if (result == StructureTraversal.Result.UNLOADED) {
            TerminalItem.say(actor, "structureUnloaded");
            return true;
        }
        if (result != StructureTraversal.Result.COMPLETE) return false;
        plan.execute(actor, me);
        return true;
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

    private static int placementMeta(Block block, ItemStack stack) {
        ItemBlock item = (ItemBlock) stack.getItem();
        if (!(item instanceof ISpecialItemBlock)) return item.getMetadata(stack.getItemDamage());
        for (int meta = 0; meta < 16; meta++) {
            if (((ISpecialItemBlock) item).getItemMetaFromBlockMeta(block, meta) == stack.getItemDamage()) return meta;
        }
        return -1;
    }

    private void execute(EntityPlayerMP actor, MeMaterials me) {
        Map<Change, Integer> changed = new LinkedHashMap<>();
        Map<Failure, Integer> failures = new LinkedHashMap<>();
        for (Map.Entry<ChunkCoordinates, Swap> entry : swaps.entrySet()) {
            Swap swap = entry.getValue();
            ChunkCoordinates pos = entry.getKey();
            Failure failure = replace(world, pos.posX, pos.posY, pos.posZ, swap, actor, me);
            if (failure == null) changed.merge(swap.change, 1, Integer::sum);
            else failures.merge(failure, 1, Integer::sum);
        }
        if (!changed.isEmpty()) {
            actor.inventory.markDirty();
            actor.inventoryContainer.detectAndSendChanges();
            if (target instanceof MTEEnhancedMultiBlockBase) {
                MTEEnhancedMultiBlockBase<?> machine = (MTEEnhancedMultiBlockBase<?>) target;
                machine.checkStructure(true, machine.getBaseMetaTileEntity());
            }
        }
        changed.forEach((change, count) -> TerminalItem.say(actor, "structureReplaced", count,
            componentName(change.channel), change.from, change.to));
        failures.forEach((failure, count) -> TerminalItem.say(actor, failure.message, count));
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
            if (meSupply == null) return Failure.MATERIALS;
        } else {
            for (int slot = 0; slot < inventory.length; slot++) {
                ItemStack stack = inventory[slot];
                if (supplies(stack, replacement) && (source < 0 || stack.stackSize == 1)) source = slot;
                if (stack == null && destination < 0) destination = slot;
                if (matches(stack, refund) && stack.stackSize < stack.getMaxStackSize()
                    && stack.stackSize < actor.inventory.getInventoryStackLimit()) destination = slot;
            }
            if (source < 0) return Failure.MATERIALS;
            if (destination < 0 && inventory[source].stackSize == 1) destination = source;
            if (destination < 0) return Failure.SPACE;
        }
        if (ForgeHooks.onBlockBreakEvent(world, actor.theItemInWorldManager.getGameType(), actor, x, y, z).isCanceled()
            || world.getBlock(x, y, z) != swap.oldBlock || world.getBlockMetadata(x, y, z) != swap.oldMeta
            || world.getTileEntity(x, y, z) != null) return Failure.WORLD;
        BlockSnapshot snapshot = BlockSnapshot.getBlockSnapshot(world, x, y, z);
        boolean placed = swap.oldBlock == swap.newBlock
            ? world.setBlockMetadataWithNotify(x, y, z, swap.newMeta, 0)
            : world.setBlock(x, y, z, swap.newBlock, swap.newMeta, 0);
        if (!placed) return Failure.WORLD;
        boolean allowed = !ForgeEventFactory.onPlayerBlockPlace(actor, snapshot, ForgeDirection.UP).isCanceled()
            && world.getBlock(x, y, z) == swap.newBlock && world.getBlockMetadata(x, y, z) == swap.newMeta;
        Failure failure = allowed ? null : Failure.WORLD;
        if (allowed && me != null) {
            if (!me.exchange(meSupply, refund)) failure = Failure.NETWORK;
        }
        else if (allowed) {
            if (!supplies(inventory[source], replacement)) failure = Failure.MATERIALS;
            else if (!canRefund(inventory, source, destination, refund, actor)) failure = Failure.SPACE;
            else {
                if (--inventory[source].stackSize == 0) inventory[source] = null;
                if (inventory[destination] == null) inventory[destination] = refund;
                else inventory[destination].stackSize++;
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

    private static final class Swap {
        final Block oldBlock, newBlock;
        final int oldMeta, newMeta;
        final ItemStack refund, replacement;
        final Change change;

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
