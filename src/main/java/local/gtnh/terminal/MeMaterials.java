package local.gtnh.terminal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.PlayerSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEFluidStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import com.gtnewhorizon.structurelib.structure.IItemSource;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/** A per-operation view of the bound, loaded ME network. */
final class MeMaterials implements IItemSource {
    enum Access { BIND, TAKE, EXCHANGE, RECOVER }

    private final IMEMonitor<IAEItemStack> items;
    private final PlayerSource source;
    private final IStorageGrid storage;

    private final boolean canReturn;
    private boolean batching;
    private ItemStack reserve;

    private MeMaterials(IStorageGrid storage, IMEMonitor<IAEItemStack> items, EntityPlayerMP player, boolean canReturn) {
        this.canReturn = canReturn;
        this.storage = storage;
        this.items = items;
        source = new PlayerSource(player, null);
    }

    // Only charge after Forge accepts the tentative placement. A storage provider
    // may still return less than simulated, e.g. when power runs out mid-transfer.
    int fluidAmount(Fluid fluid, int requested, boolean simulate) {
        IMEMonitor<IAEFluidStack> tank = storage.getFluidInventory();
        if (tank == null) return 0;
        IAEFluidStack request = AEApi.instance().storage().createFluidStack(new FluidStack(fluid, requested));
        IAEFluidStack output = tank.extractItems(request, action(simulate), source);
        if (output == null) return 0;
        if (simulate || output.getStackSize() == requested) return (int) output.getStackSize();
        IAEFluidStack remainder = canReturn ? tank.injectItems(output, Actionable.MODULATE, source) : output;
        return remainder == null ? 0 : (int) remainder.getStackSize();
    }

    static void bind(ItemStack terminal, EntityPlayerMP player, TileEntity tile, int side) {
        ForgeDirection direction = ForgeDirection.getOrientation(side);
        IGridNode node = nodeAt(tile, direction);
        if (node == null) {
            direction = ForgeDirection.UNKNOWN;
            node = nodeAt(tile, direction);
        }
        if (open(node, player, Access.BIND) == null) return;

        NBTTagCompound link = new NBTTagCompound();
        link.setInteger("Dimension", tile.getWorldObj().provider.dimensionId);
        link.setInteger("X", tile.xCoord);
        link.setInteger("Y", tile.yCoord);
        link.setInteger("Z", tile.zCoord);
        link.setInteger("Side", direction.ordinal());
        Settings.bindME(terminal, link);
        player.inventory.markDirty();
        TerminalItem.say(player, "aeBound", tile.xCoord, tile.yCoord, tile.zCoord);
    }

    static MeMaterials resolve(ItemStack terminal, World world, EntityPlayerMP player, Access access) {
        NBTTagCompound data = terminal.getTagCompound();
        if (data == null || !data.hasKey(Settings.LINK_TAG, 10)) {
            if (access != Access.RECOVER) TerminalItem.say(player, "aeUnbound");
            return null;
        }
        NBTTagCompound link = data.getCompoundTag(Settings.LINK_TAG);
        // Only use the saved dimension. Never initialize a dimension or force-load its chunks.
        int dimension = link.getInteger("Dimension");
        if (dimension != world.provider.dimensionId) world = net.minecraftforge.common.DimensionManager.getWorld(dimension);
        int x = link.getInteger("X"), y = link.getInteger("Y"), z = link.getInteger("Z");
        TileEntity tile = world != null && world.blockExists(x, y, z) ? world.getTileEntity(x, y, z) : null;
        return open(nodeAt(tile, ForgeDirection.getOrientation(link.getInteger("Side"))), player, access);
    }

    private static IGridNode nodeAt(TileEntity tile, ForgeDirection side) {
        return tile instanceof IGridHost && !tile.isInvalid() ? ((IGridHost) tile).getGridNode(side) : null;
    }

    private static MeMaterials open(IGridNode node, EntityPlayerMP player, Access access) {
        IGrid grid = node == null ? null : node.getGrid();
        if (grid == null || !node.isActive()) {
            if (access != Access.RECOVER) TerminalItem.say(player, "aeOffline");
            return null;
        }
        ISecurityGrid security = grid.getCache(ISecurityGrid.class);
        boolean extract = security != null && security.hasPermission(player, SecurityPermissions.EXTRACT);
        boolean inject = security != null && security.hasPermission(player, SecurityPermissions.INJECT);
        boolean allowed;
        switch (access) {
            case TAKE: allowed = extract; break;
            case EXCHANGE: allowed = extract && inject; break;
            case RECOVER: allowed = inject; break;
            default: allowed = extract || inject; break;
        }
        if (!allowed) {
            if (access != Access.RECOVER) TerminalItem.say(player, access == Access.EXCHANGE ? "aeReplaceDenied"
                : access == Access.TAKE ? "aeExtractDenied" : "aeRecoverDenied");
            return null;
        }
        IStorageGrid storage = grid.getCache(IStorageGrid.class);
        IMEMonitor<IAEItemStack> items = storage == null ? null : storage.getItemInventory();
        if (items == null) {
            if (access != Access.RECOVER) TerminalItem.say(player, "aeOffline");
            return null;
        }
        return new MeMaterials(storage, items, player, inject);
    }

    @Override
    public Map<ItemStack, Integer> take(Predicate<ItemStack> filter, boolean simulate, int count) {
        Map<ItemStack, Integer> result = new LinkedHashMap<>();
        if (count <= 0) return result;
        flushReserve();
        List<IAEItemStack> candidates = new ArrayList<>();
        for (IAEItemStack stored : items.getStorageList()) {
            if (stored.getStackSize() > 0 && filter.test(stored.getItemStack())) candidates.add(stored.copy());
        }
        for (IAEItemStack candidate : candidates) {
            IAEItemStack extracted = items.extractItems(candidate.setStackSize(count), action(simulate), source);
            if (extracted == null || extracted.getStackSize() <= 0) continue;
            int amount = (int) extracted.getStackSize();
            result.put(extracted.getItemStack(), amount);
            count -= amount;
            if (count <= 0) break;
        }
        return result;
    }

    @Override
    public boolean takeOne(ItemStack stack, boolean simulate) {
        if (stack == null || stack.getItem() == null || stack.stackSize != 1) throw new IllegalArgumentException();
        if (!batching || stack.hasTagCompound() || !(stack.getItem() instanceof net.minecraft.item.ItemBlock)
                || stack.getMaxStackSize() < 2) return extract(stack, 1, simulate) == 1;
        if (reserve != null && reserve.isItemEqual(stack)) {
            if (!simulate && --reserve.stackSize == 0) reserve = null;
            return true;
        }
        if (simulate) return extract(stack, 1, true) == 1;
        flushReserve();
        int taken = extract(stack, Math.min(32, stack.getMaxStackSize()), false);
        if (taken > 1) {
            reserve = stack.copy();
            reserve.stackSize = taken - 1;
        }
        return taken > 0;
    }

    void beginBatch() { batching = canReturn; }

    void endBatch() {
        batching = false;
        flushReserve();
    }

    private void flushReserve() {
        if (reserve == null) return;
        ItemStack unused = reserve;
        reserve = null;
        restore(unused);
    }

    @Override
    public boolean takeAll(ItemStack stack, boolean simulate) {
        if (stack == null || stack.getItem() == null) throw new IllegalArgumentException();
        if (stack.stackSize == 1) return takeOne(stack, simulate);
        flushReserve();
        if (extract(stack, stack.stackSize, true) != stack.stackSize) return false;
        if (simulate) return true;
        int taken = extract(stack, stack.stackSize, false);
        if (taken == stack.stackSize) return true;
        if (taken > 0) {
            ItemStack partial = stack.copy();
            partial.stackSize = taken;
            restore(partial);
        }
        return false;
    }

    // A build can still hold part of a batch until the finally block returns it to ME.
    int available(ItemStack item) {
        int held = reserve != null && reserve.isItemEqual(item)
            && ItemStack.areItemStackTagsEqual(reserve,item) ? reserve.stackSize : 0;
        return held + extract(item,Integer.MAX_VALUE-held,true);
    }

    int extract(ItemStack stack, int count, boolean simulate) {
        IAEItemStack request = AEApi.instance().storage().createItemStack(stack);
        IAEItemStack output = items.extractItems(request.setStackSize(count), action(simulate), source);
        return output == null ? 0 : (int) output.getStackSize();
    }

    boolean exchange(ItemStack replacement, ItemStack previous) {
        if (!takeOne(replacement, false)) return false;
        if (insert(previous, false) == null) return true;
        restore(replacement);
        return false;
    }

    ItemStack deposit(ItemStack stack) {
        IAEItemStack remainder = insert(stack, false);
        return remainder == null ? null : remainder.getItemStack();
    }


    private IAEItemStack insert(ItemStack stack, boolean simulate) {
        return items.injectItems(AEApi.instance().storage().createItemStack(stack), action(simulate), source);
    }

    private void restore(ItemStack stack) {
        IAEItemStack remainder = insert(stack, false);
        if (remainder == null) return;
        ItemStack refund = remainder.getItemStack();
        source.player.inventory.addItemStackToInventory(refund);
        if (refund.stackSize > 0) source.player.entityDropItem(refund, 0.0f);
    }

    private static Actionable action(boolean simulate) {
        return simulate ? Actionable.SIMULATE : Actionable.MODULATE;
    }
}
