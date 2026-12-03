package local.gtnh.terminal;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;

final class DismantleRecovery {
    static boolean recover(EntityPlayerMP player, MeMaterials me, List<ItemStack> drops) {
        if (!pack(player.inventory, remaining(me, drops, null), false, false)) return false;
        if (me == null) return pack(player.inventory, drops, true, false);

        List<ItemStack> deposited = new ArrayList<>();
        List<ItemStack> remainder = remaining(me, drops, deposited);
        if (pack(player.inventory, remainder, true, false)) return true;

        boolean rolledBack = true;
        for (ItemStack inserted : deposited) {
            int count = me.undoDeposit(inserted);
            if (count != inserted.stackSize) rolledBack = false;
            if (count > 0) {
                ItemStack returned = inserted.copy();
                returned.stackSize = count;
                remainder.add(returned);
            }
        }
        if (rolledBack) return false;

        // A storage provider kept some items. Restoring the block would duplicate those items.
        pack(player.inventory, remainder, true, true);
        for (ItemStack stack : remainder) if (stack.stackSize > 0) player.entityDropItem(stack, 0);
        TerminalItem.say(player, "dismantleRecoveryFallback");
        return true;
    }

    private static List<ItemStack> remaining(MeMaterials me, List<ItemStack> drops, List<ItemStack> deposited) {
        if (me == null) return drops;
        List<ItemStack> remainder = new ArrayList<>();
        for (ItemStack drop : drops) {
            ItemStack balance = me.deposit(drop, deposited == null);
            if (balance != null) remainder.add(balance);
            int accepted = drop.stackSize - (balance == null ? 0 : balance.stackSize);
            if (deposited != null && accepted > 0) {
                ItemStack inserted = drop.copy();
                inserted.stackSize = accepted;
                deposited.add(inserted);
            }
        }
        return remainder;
    }

    private static boolean pack(InventoryPlayer inventory, List<ItemStack> drops, boolean commit, boolean partial) {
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
            if (partial) drop.stackSize = remaining;
            else if (remaining > 0) return false;
        }
        if (commit) System.arraycopy(packed, 0, inventory.mainInventory, 0, packed.length);
        return true;
    }
}
