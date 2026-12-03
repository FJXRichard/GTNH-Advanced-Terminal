package local.gtnh.terminal;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

final class DismantleConfirmation extends TerminalContainer {
    private static final ThreadLocal<DismantleConfirmation> OPENING = new ThreadLocal<>();
    private final EntityPlayerMP actor;
    private final TileEntity controller;
    private final ItemStack terminal;
    private final Runnable confirmation;
    private boolean answered;

    private DismantleConfirmation(EntityPlayerMP actor, TileEntity controller, Runnable confirmation) {
        super(actor);
        this.actor = actor;
        this.controller = controller;
        terminal = actor.getHeldItem().copy();
        this.confirmation = confirmation;
    }

    static void open(EntityPlayerMP actor, TileEntity controller, Runnable confirmation) {
        OPENING.set(new DismantleConfirmation(actor, controller, confirmation));
        try {
            actor.openGui(AdvancedTerminal.instance, AdvancedTerminal.DISMANTLE_CONFIRM_GUI,
                controller.getWorldObj(), controller.xCoord, controller.yCoord, controller.zCoord);
        } finally {
            OPENING.remove();
        }
    }

    static DismantleConfirmation pending(EntityPlayer player) {
        DismantleConfirmation dialog = OPENING.get();
        return dialog != null && dialog.actor == player ? dialog : null;
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        World world = controller.getWorldObj();
        int x = controller.xCoord, y = controller.yCoord, z = controller.zCoord;
        double reach = actor.theItemInWorldManager.getBlockReachDistance() + 1;
        return !answered && player == actor && super.canInteractWith(player) && player.worldObj == world
            && ItemStack.areItemStacksEqual(terminal, player.getHeldItem())
            && player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach
            && world.blockExists(x, y, z) && world.getTileEntity(x, y, z) == controller
            && world.canMineBlock(player, x, y, z) && player.canPlayerEdit(x, y, z, 1, player.getHeldItem());
    }

    @Override
    public boolean enchantItem(EntityPlayer player, int action) {
        if ((action != 0 && action != 1) || actor.openContainer != this || !canInteractWith(player)) return false;
        answered = true;
        actor.closeScreen();
        if (action == 1) confirmation.run();
        return true;
    }
}
