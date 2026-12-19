package local.gtnh.terminal;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S2FPacketSetSlot;

public class TerminalContainer extends Container {
    private final int slot;
    public int projectionReach = AdvancedTerminal.projectionReach;
    /** Client-side barrier between a setting change and a projection built from that item. */
    public int pendingActions;

    @Override public void addCraftingToCrafters(net.minecraft.inventory.ICrafting listener) {
        super.addCraftingToCrafters(listener);
        listener.sendProgressBarUpdate(this, 0, AdvancedTerminal.projectionReach);
    }

    @Override @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    public void updateProgressBar(int id, int value) {
        if (id == 0) projectionReach = value;
        if (id == 1 && pendingActions > 0) pendingActions--;
    }

    public TerminalContainer(EntityPlayer player) {
        slot = player.inventory.currentItem;
        // The vanilla block-use handler looks up the held slot in the newly opened container.
        addSlotToContainer(new Slot(player.inventory, slot, -10000, -10000) {
            @Override public boolean canTakeStack(EntityPlayer player) { return false; }
            @Override public boolean isItemValid(ItemStack stack) { return false; }
        });
    }
    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return player.isEntityAlive() && player.inventory.currentItem == slot && player.getHeldItem() != null
            && player.getHeldItem().getItem() == AdvancedTerminal.ITEM;
    }
    @Override
    public boolean enchantItem(EntityPlayer player, int action) {
        if (!(player instanceof EntityPlayerMP) || !canInteractWith(player) || action < 0
            || (action > 9 && action != 17 && (action < Settings.BUILD || action > Settings.SPEED + 2))) return false;
        ItemStack held = player.getHeldItem();
        Settings.migrate(held);
        new Settings(held).adjust(held, action);
        player.inventory.markDirty();
        ((EntityPlayerMP) player).playerNetServerHandler.sendPacket(new S2FPacketSetSlot(0, 36 + slot, held));
        ((EntityPlayerMP) player).sendProgressBarUpdate(this, 1, action);
        return true;
    }
}
