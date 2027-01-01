package local.gtnh.terminal;

import java.util.Collection;
import java.util.Set;
import java.util.TreeSet;

import com.gtnewhorizon.structurelib.structure.IChannelDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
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
        if (terminal == null || terminal.getItem() != AdvancedTerminal.ITEM || !supported(controller)) return false;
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
        return supported(controller) ? controller : null;
    }

    public static boolean supported(ItemStack model) {
        return machine(model) != null || Cleanroom.matches(model);
    }

    public static Set<String> channels(ItemStack controller) {
        return machineChannels(machine(controller));
    }

    private static Set<String> machineChannels(MTEEnhancedMultiBlockBase<?> machine) {
        Set<String> names = new TreeSet<>();
        if (machine == null) return names;
        if (Settings.HAS_MACHINE_CHANNELS && !readChannels(machine,names)) {
            // Some addons only initialize their definition on the actual controller instance.
            // Probe an unattached copy. Never initialize or mutate the registry prototype.
            try {
                Object copy = machine.newMetaEntity(null);
                if (copy != machine && copy instanceof MTEEnhancedMultiBlockBase
                    && ((MTEEnhancedMultiBlockBase<?>)copy).getBaseMetaTileEntity() == null)
                    readChannels((MTEEnhancedMultiBlockBase<?>)copy,names);
            } catch (RuntimeException | LinkageError unavailable) {
                org.apache.logging.log4j.LogManager.getLogger(AdvancedTerminal.ID)
                    .debug("Cannot inspect controller " + machine.getClass().getName(),unavailable);
            }
        }
        String dimension = Settings.masterDimension(machine);
        if (dimension != null) names.add(dimension);
        return names;
    }

    private static boolean readChannels(MTEEnhancedMultiBlockBase<?> machine, Set<String> names) {
        try {
            IStructureDefinition<?> structure = machine.getStructureDefinition();
            if (structure == null) return false;
            Collection<IChannelDefinition> definitions = structure.getChannelDefinitions();
            if (definitions == null) return false;
            for (IChannelDefinition definition : definitions) {
                if (definition == null) continue;
                String name = definition.getChannel();
                if (name != null && !name.trim().isEmpty() && !isReference(name)) names.add(name);
            }
            return true;
        } catch (RuntimeException | LinkageError unavailable) {
            org.apache.logging.log4j.LogManager.getLogger(AdvancedTerminal.ID)
                .debug("Cannot read structure channels for " + machine.getClass().getName(),unavailable);
            return false;
        }
    }

    public static boolean steam(ItemStack controller) {
        return machine(controller) instanceof MTESteamMultiBlockBase;
    }

    public static boolean isReference(String channel) {
        return CHANNEL.equals(channel) || TIER.equals(channel) || Cleanroom.CHANNEL.equals(channel)
            || Settings.PREFERENCES.equals(channel);
    }

    static MTEEnhancedMultiBlockBase<?> machine(ItemStack stack) {
        if (stack == null) return null;
        Object machine = ItemMachines.getMetaTileEntity(stack);
        return machine instanceof MTEEnhancedMultiBlockBase ? (MTEEnhancedMultiBlockBase<?>) machine : null;
    }
}
