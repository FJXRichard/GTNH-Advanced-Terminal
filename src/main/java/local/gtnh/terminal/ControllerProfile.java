package local.gtnh.terminal;

import java.util.Set;
import java.util.TreeSet;

import com.gtnewhorizon.structurelib.structure.IChannelDefinition;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.common.blocks.ItemMachines;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

public final class ControllerProfile {
    static final String CHANNEL = "gtnhterminal_controller";

    public static final String TIER = "gtnhterminal_tier";

    private ControllerProfile() {}

    public static boolean select(ItemStack terminal, ItemStack controller) {
        if (machine(controller) == null) return false;
        if (Settings.channel(terminal, CHANNEL) != controller.getItemDamage() + 1) clear(terminal);
        Settings.setChannel(terminal, CHANNEL, controller.getItemDamage() + 1);
        return true;
    }

    public static void clear(ItemStack terminal) {
        Settings.setChannel(terminal, CHANNEL, 0);
        Settings.setChannel(terminal, TIER, 0);
    }

    public static ItemStack selected(ItemStack terminal) {
        if (terminal == null) return null;
        int key = Settings.channel(terminal, CHANNEL);
        Item item = Item.getItemFromBlock(GregTechAPI.sBlockMachines);
        if (key <= 0 || key > GregTechAPI.METATILEENTITIES.length || item == null) return null;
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

    public static boolean steam(ItemStack controller) {
        return machine(controller) instanceof MTESteamMultiBlockBase;
    }

    public static boolean isReference(String channel) {
        return CHANNEL.equals(channel) || TIER.equals(channel);
    }

    static MTEEnhancedMultiBlockBase<?> machine(ItemStack stack) {
        if (stack == null) return null;
        Object machine = ItemMachines.getMetaTileEntity(stack);
        return machine instanceof MTEEnhancedMultiBlockBase ? (MTEEnhancedMultiBlockBase<?>) machine : null;
    }
}
