package local.gtnh.terminal;

import java.util.Set;
import java.util.TreeSet;

import com.gtnewhorizon.structurelib.structure.IChannelDefinition;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.common.blocks.ItemMachines;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

public final class ControllerProfile {
    static final String CHANNEL = "gtnhterminal_controller";

    private ControllerProfile() {}

    public static boolean select(ItemStack terminal, ItemStack controller) {
        if (machine(controller) == null) return false;
        Settings.setChannel(terminal, CHANNEL, controller.getItemDamage() + 1);
        return true;
    }

    public static void clear(ItemStack terminal) {
        Settings.setChannel(terminal, CHANNEL, 0);
    }

    public static ItemStack selected(ItemStack terminal) {
        if (terminal == null) return null;
        int key = Settings.channel(terminal, CHANNEL);
        Item item = Item.getItemFromBlock(GregTechAPI.sBlockMachines);
        if (key <= 0 || item == null) return null;
        ItemStack controller = new ItemStack(item, 1, key - 1);
        return machine(controller) == null ? null : controller;
    }

    public static Set<String> channels(ItemStack controller) {
        Set<String> names = new TreeSet<>();
        MTEEnhancedMultiBlockBase<?> machine = machine(controller);
        if (machine == null) return names;
        if (Settings.HAS_MACHINE_CHANNELS) {
            for (IChannelDefinition definition : machine.getStructureDefinition().getChannelDefinitions()) {
                names.add(definition.getChannel());
            }
        }
        String dimension = Settings.masterDimension(machine);
        if (dimension != null) names.add(dimension);
        return names;
    }

    public static boolean isReference(String channel) {
        return CHANNEL.equals(channel);
    }

    private static MTEEnhancedMultiBlockBase<?> machine(ItemStack stack) {
        Object machine = ItemMachines.getMetaTileEntity(stack);
        return machine instanceof MTEEnhancedMultiBlockBase ? (MTEEnhancedMultiBlockBase<?>) machine : null;
    }
}
