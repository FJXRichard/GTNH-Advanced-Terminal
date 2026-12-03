package local.gtnh.terminal;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;

final class DismantleRecovery {
    static boolean recover(EntityPlayerMP player, MeMaterials me, List<ItemStack> drops) {
        InventoryPlayer inventory = player.inventory;
        if (me == null) return pack(inventory, drops, true);
        if (!pack(inventory, drops, false)) {
            drops = reserveBackpack(inventory, me, drops);
            if (drops == null) return false;
        }
        List<ItemStack> remainder = new ArrayList<>();
        for (ItemStack drop : drops) {
            ItemStack balance = me.deposit(drop);
            if (balance != null) remainder.add(balance);
        }
        return pack(inventory, remainder, true);
    }

    private static List<ItemStack> reserveBackpack(InventoryPlayer inventory, MeMaterials me, List<ItemStack> drops) {
        // ME inserts are not atomic across stacks. One item can be transferred without a partial result.
        for (int i = 0; i < drops.size(); i++) {
            ItemStack single = drops.get(i).copy();
            single.stackSize = 1;
            List<ItemStack> remainder = new ArrayList<>(drops);
            ItemStack smaller = drops.get(i).copy();
            if (--smaller.stackSize == 0) {
                remainder.remove(i);
            } else {
                remainder.set(i, smaller);
            }
            if (pack(inventory, remainder, false) && me.deposit(single) == null) {
                return remainder;
            }
        }
        return null;
    }

    private static boolean pack(InventoryPlayer inventory, List<ItemStack> drops, boolean commit) {
        if (drops.isEmpty()) return true;
        ItemStack[] packed = inventory.mainInventory.clone();
        for (ItemStack drop : drops) {
            int remaining = drop.stackSize;
            int limit = Math.min(drop.getMaxStackSize(), inventory.getInventoryStackLimit());
            if (drop.isStackable()) {
                for (int i = 0; i < packed.length && remaining > 0; i++) {
                    ItemStack stack = packed[i];
                    if (stack == null || stack.stackSize >= limit || !drop.isItemEqual(stack)
                        || !ItemStack.areItemStackTagsEqual(drop, stack)) continue;
                    int amount = Math.min(remaining, limit - stack.stackSize);
                    packed[i] = stack.copy();
                    packed[i].stackSize += amount;
                    remaining -= amount;
                }
            }
            for (int i = 0; i < packed.length && remaining > 0; i++) {
                if (packed[i] != null) continue;
                packed[i] = drop.copy();
                packed[i].stackSize = Math.min(remaining, limit);
                remaining -= packed[i].stackSize;
            }
            if (remaining > 0) return false;
        }
        if (commit) System.arraycopy(packed, 0, inventory.mainInventory, 0, packed.length);
        return true;
    }
}
