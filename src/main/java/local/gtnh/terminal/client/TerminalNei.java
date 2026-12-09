package local.gtnh.terminal.client;

import codechicken.nei.api.IStackStringifyHandler;
import codechicken.nei.api.API;
import codechicken.nei.api.INEIGuiAdapter;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.recipe.StackInfo;
import local.gtnh.terminal.AdvancedTerminal;
import net.minecraft.item.ItemStack;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.nbt.NBTTagCompound;

final class TerminalNei implements IStackStringifyHandler {
    private static final String ITEM_NAME = AdvancedTerminal.ID + ":advanced_terminal";

    static void register() {
        StackInfo.stackStringifyHandlers.add(new TerminalNei());
        API.registerNEIGuiHandler(new INEIGuiAdapter() {
            @Override
            public boolean handleDragNDrop(GuiContainer gui, int mouseX, int mouseY, ItemStack item, int button) {
                if (button != 0 || !(gui instanceof TerminalScreen)) return false;
                return ((TerminalScreen) gui).dropController(item, mouseX, mouseY);
            }
        });
    }

    static void drawIcon(ItemStack stack, int x, int y) {
        GuiContainerManager.drawItem(x, y, stack);
    }

    @Override
    public NBTTagCompound convertItemStackToNBT(ItemStack stack, boolean saveStackSize) {
        if (stack.getItem() != AdvancedTerminal.ITEM) return null;
        NBTTagCompound data = new NBTTagCompound();
        data.setString("strId", ITEM_NAME);
        data.setInteger("Damage", stack.getItemDamage());
        data.setInteger("Count", saveStackSize ? stack.stackSize : 1);
        if (stack.hasTagCompound() && !stack.getTagCompound().hasNoTags()) {
            data.setTag("tag", stack.getTagCompound().copy());
        }
        return data;
    }

    @Override
    public ItemStack convertNBTToItemStack(NBTTagCompound data) {
        if (!ITEM_NAME.equals(data.getString("strId"))) return null;
        // The terminal is registered on both sides. Avoid NEI's numeric-ID NBT round trip after a server remap.
        int count = (int) Math.max(0, Math.min(Integer.MAX_VALUE, data.getLong("Count")));
        ItemStack stack = new ItemStack(AdvancedTerminal.ITEM, count, data.getInteger("Damage"));
        if (data.hasKey("tag", 10)) stack.setTagCompound((NBTTagCompound) data.getCompoundTag("tag").copy());
        return stack;
    }
}
