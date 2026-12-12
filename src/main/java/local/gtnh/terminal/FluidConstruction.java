package local.gtnh.terminal;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

import gregtech.api.util.GTUtility;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.World;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidContainerRegistry;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidContainerItem;

/** A short-lived plan derived from the final solid structure scan. */
final class FluidConstruction {
    private static final int BUCKET = FluidContainerRegistry.BUCKET_VOLUME;
    private final Map<ChunkCoordinates, Fluid> missing = new LinkedHashMap<>();
    private final EntityPlayerMP actor;
    private final World world;
    private final MeMaterials me;
    int placed;
    boolean stopped;

    FluidConstruction(EntityPlayerMP actor, MeMaterials me) {
        this.actor = actor;
        this.world = actor.worldObj;
        this.me = me;
    }

    private static Block block(Fluid fluid) {
        if (fluid == FluidRegistry.WATER) return Blocks.water;
        if (fluid == FluidRegistry.LAVA) return Blocks.lava;
        return fluid.getBlock();
    }

    boolean inspect(Fluid fluid, int x, int y, int z) {
        if (isSource(fluid,x,y,z)) return true;
        if (!replaceable(fluid,x,y,z)) return false;
        Fluid previous = missing.putIfAbsent(new ChunkCoordinates(x,y,z), fluid);
        return previous == null || previous == fluid;
    }

    private boolean isSource(Fluid fluid, int x, int y, int z) {
        Block existing = world.getBlock(x,y,z);
        return world.getBlockMetadata(x,y,z) == 0 && (existing == block(fluid)
            || fluid == FluidRegistry.WATER && existing == Blocks.flowing_water
            || fluid == FluidRegistry.LAVA && existing == Blocks.flowing_lava);
    }

    private boolean replaceable(Fluid fluid, int x, int y, int z) {
        if (world.getTileEntity(x,y,z) != null) return false;
        Block existing = world.getBlock(x,y,z);
        return existing == Blocks.air || existing == block(fluid)
            || fluid == FluidRegistry.WATER && existing == Blocks.flowing_water
            || fluid == FluidRegistry.LAVA && existing == Blocks.flowing_lava;
    }

    boolean fill(int limit, long deadline) {
        if (deadline != 0 && deadline - System.nanoTime() < 1_000_000L) deadline = System.nanoTime() + 1_000_000L;
        for (Map.Entry<ChunkCoordinates, Fluid> entry : missing.entrySet()) {
            if (placed >= limit || (placed > 0 && deadline != 0 && System.nanoTime() - deadline >= 0)) return false;
            ChunkCoordinates pos = entry.getKey();
            int x = pos.posX, y = pos.posY, z = pos.posZ;
            Fluid fluid = entry.getValue();
            if (world.blockExists(x,y,z) && isSource(fluid,x,y,z)) continue;
            if (!place(fluid,x,y,z)) {
                stopped = true;
                return false;
            }
            placed++;
        }
        return true;
    }

    private boolean place(Fluid fluid, int x, int y, int z) {
        if (!world.blockExists(x,y,z) || !replaceable(fluid,x,y,z)
                || !world.canMineBlock(actor,x,y,z) || !actor.canPlayerEdit(x,y,z,1,actor.getHeldItem())
                || (world.provider.isHellWorld && fluid == FluidRegistry.WATER)) {
            TerminalItem.say(actor, "fluidBlocked", x,y,z);
            return false;
        }
        BooleanSupplier pay = me == null ? backpack(fluid) : network(fluid);
        if (pay == null) {
            int needed = 0;
            for (Map.Entry<ChunkCoordinates, Fluid> entry : missing.entrySet()) {
                ChunkCoordinates p = entry.getKey();
                if (entry.getValue() == fluid && !isSource(fluid,p.posX,p.posY,p.posZ)) needed += BUCKET;
            }
            int available = me == null ? 0 : credit(fluid) + me.fluidAmount(fluid, needed, true);
            TerminalItem.say(actor, "fluidMissing", fluid.getLocalizedName(new FluidStack(fluid,BUCKET)),
                Math.max(0, needed - available));
            return false;
        }
        BlockSnapshot before = BlockSnapshot.getBlockSnapshot(world,x,y,z);
        boolean committed = false;
        try {
            if (!world.setBlock(x,y,z,block(fluid),0,0)
                    || ForgeEventFactory.onPlayerBlockPlace(actor,before,ForgeDirection.UP).isCanceled()
                    || !isSource(fluid,x,y,z) || !pay.getAsBoolean()) {
                TerminalItem.say(actor, "fluidBlocked", x,y,z);
                return false;
            }
            committed = true;
            return true;
        } finally {
            if (!committed) before.restore(true,false);
            world.markBlockForUpdate(x,y,z);
        }
    }

    private int credit(Fluid fluid) {
        return Math.max(0, Math.min(BUCKET-1, actor.getEntityData().getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
            .getInteger("gtnhterminal.fluid." + fluid.getName())));
    }

    private BooleanSupplier network(Fluid fluid) {
        int prior = credit(fluid);
        int cost = BUCKET - prior;
        if (me.fluidAmount(fluid,cost,true) != cost) return null;
        return () -> {
            int paid = me.fluidAmount(fluid,cost,false);
            // An extract-only network cannot always accept a partial refund. Keep
            // the remainder with the player for the next build, never on a copied item.
            if (prior != 0 || (paid > 0 && paid < cost)) {
                NBTTagCompound root = actor.getEntityData();
                NBTTagCompound data = root.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
                String key = "gtnhterminal.fluid." + fluid.getName();
                if (paid == cost) data.removeTag(key);
                else data.setInteger(key, prior + paid);
                root.setTag(EntityPlayer.PERSISTED_NBT_TAG,data);
            }
            return paid == cost;
        };
    }

    private BooleanSupplier backpack(Fluid fluid) {
        ItemStack[] slots = actor.inventory.mainInventory;
        for (int i = 0; i < slots.length; i++) {
            ItemStack stack = slots[i];
            if (stack == null || stack.stackSize < 1 || i == actor.inventory.currentItem) continue;
            ItemStack one = stack.copy();
            one.stackSize = 1;
            FluidStack drained;
            ItemStack empty;
            if (one.getItem() instanceof IFluidContainerItem) {
                drained = ((IFluidContainerItem)one.getItem()).drain(one, BUCKET, true);
                empty = one;
            } else {
                drained = GTUtility.getFluidForFilledItem(one, true);
                if (drained == null) continue;
                empty = FluidContainerRegistry.drainFluidContainer(one);
                if (empty == null) empty = GTUtility.getContainerItem(one, true);
            }
            if (drained == null || drained.amount != BUCKET || !drained.isFluidEqual(new FluidStack(fluid,BUCKET))
                    || empty == null || empty.stackSize != 1 || ItemStack.areItemStacksEqual(empty, single(stack))) continue;
            final int slot = i;
            final ItemStack original = stack.copy(), result = empty;
            return () -> {
                if (!ItemStack.areItemStacksEqual(slots[slot], original)) return false;
                if (original.stackSize == 1) slots[slot] = result;
                else {
                    slots[slot].stackSize--;
                    if (!actor.inventory.addItemStackToInventory(result) && result.stackSize > 0)
                        actor.entityDropItem(result,0);
                }
                actor.inventory.markDirty();
                return true;
            };
        }
        return null;
    }

    private static ItemStack single(ItemStack stack) {
        ItemStack one = stack.copy();
        one.stackSize = 1;
        return one;
    }
}
