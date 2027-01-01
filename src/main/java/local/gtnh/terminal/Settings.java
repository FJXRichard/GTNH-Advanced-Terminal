package local.gtnh.terminal;

import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.structure.IChannelDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import gregtech.api.enums.HeatingCoilLevel;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.common.misc.GTStructureChannels;
import gregtech.common.tileentities.machines.multi.MTEDistillationTower;
import gtnhlanth.common.tileentity.MTELINAC;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

public final class Settings {
    public static final String COIL = GTStructureChannels.HEATING_COIL.get();
    public static final String GLASS = GTStructureChannels.BOROGLASS.get();
    public static final String HEIGHT = GTStructureChannels.STRUCTURE_HEIGHT.get();
    public static final String LENGTH = GTStructureChannels.STRUCTURE_LENGTH.get();
    public static final String HATCH = "gt_hatch";
    private static final String LEGACY_NO_HATCH = "gt_no_hatch";
    static final boolean HAS_MACHINE_CHANNELS = hasMachineChannels();
    public static final int MAX_REPEAT = 256;

    // Saved build preferences travel in the normal StructureLib channel update, never a client NBT blob.
    static final String PREFERENCES = "gtnhterminal_preferences";
    private static final String REPEAT_TAG = "RepeatPieces";
    private static final String REPLACE_TAG = "ReplaceCoils";
    private static final String DISMANTLE_TAG = "Dismantle";
    private static final String AE_TAG = "UseAE";
    static final String LINK_TAG = "MENetwork";
    public enum BuildMode { SMART, FAST, PRECISE }
    public static final int BUILD = 19, REPLACE = 20, DISMANTLE = 21;
    public static final int SPEED = 22;
    private static final String BUILD_TAG = "BuildMode";
    public final BuildMode buildMode;
    public final int coil;
    public final int repeat;
    public final boolean shellOnly;
    public final boolean replaceBlocks;
    public final boolean dismantle;
    public final boolean useAE;
    public final boolean hasMELink;

    public Settings(ItemStack stack) {
        NBTTagCompound data = stack.getTagCompound();
        int mode = data == null ? 0 : data.getInteger(BUILD_TAG);
        int profile=channel(stack,PREFERENCES)-1;
        boolean saved=profile>=0 && profile<6*MAX_REPEAT;
        if (saved) mode=(profile/MAX_REPEAT)%3;
        buildMode = mode == 1 ? BuildMode.FAST : mode == 2 ? BuildMode.PRECISE : BuildMode.SMART;
        coil = clamp(channel(stack, COIL) - 1, 0, HeatingCoilLevel.getMaxTier());
        repeat = saved ? profile%MAX_REPEAT+1 : clamp(data == null ? 1 : data.getInteger(REPEAT_TAG), 1, MAX_REPEAT);
        shellOnly = channel(stack, HATCH) == 0;
        dismantle = data != null && data.getBoolean(DISMANTLE_TAG);
        replaceBlocks = !dismantle && data != null && data.getBoolean(REPLACE_TAG);
        useAE = saved ? profile>=3*MAX_REPEAT : data != null && data.getBoolean(AE_TAG);
        hasMELink = data != null && data.hasKey(LINK_TAG, 10);
    }

    public static void preferences(ItemStack stack,int repeat,int speed,boolean ae) {
        setChannel(stack,PREFERENCES,clamp(repeat,1,MAX_REPEAT)+MAX_REPEAT*(clamp(speed,0,2)+(ae?3:0)));
    }

    public HeatingCoilLevel material() {
        return HeatingCoilLevel.getFromTier((byte) coil);
    }

    public int operation() {
        return dismantle ? DISMANTLE : replaceBlocks ? REPLACE : BUILD;
    }

    public static int channel(ItemStack stack, String name) {
        return ChannelDataAccessor.hasSubChannel(stack, name)
            ? Math.max(0, ChannelDataAccessor.getChannelData(stack, name)) : 0;
    }

    public static void setChannel(ItemStack stack, String name, int value) {
        if (value > 0) ChannelDataAccessor.setChannelData(stack, name, value);
        else ChannelDataAccessor.unsetChannelData(stack, name);
    }

    static void migrate(ItemStack stack) {
        NBTTagCompound data = stack.getTagCompound();
        if (data == null || !(data.hasKey("Coil") || data.hasKey("Height") || data.hasKey("ShellOnly"))) return;
        if (!ChannelDataAccessor.hasSubChannel(stack)) {
            if (data.hasKey("Coil")) setChannel(stack, COIL, clamp(data.getInteger("Coil") + 1, 1, HeatingCoilLevel.getMaxTier() + 1));
            if (data.hasKey("ShellOnly") && !data.getBoolean("ShellOnly")) setChannel(stack, HATCH, 1);
        }
        if (data.hasKey("Height") && !data.hasKey(REPEAT_TAG)) {
            data.setInteger(REPEAT_TAG, clamp(data.getInteger("Height"), 3, 12) - 2);
        }
        data.removeTag("Coil");
        data.removeTag("Height");
        data.removeTag("ShellOnly");
    }

    void adjust(ItemStack stack, int action) {
        if (channel(stack,PREFERENCES)>0) {
            data(stack).setInteger(REPEAT_TAG,repeat);
            data(stack).setInteger(BUILD_TAG,buildMode.ordinal());
            data(stack).setBoolean(AE_TAG,useAE);
            setChannel(stack,PREFERENCES,0);
        }
        switch (action) {
            case 0: setChannel(stack, COIL, Math.max(1, coil)); break;
            case 1: setChannel(stack, COIL, Math.min(HeatingCoilLevel.getMaxTier() + 1, coil + 2)); break;
            case 2: changeRepeat(stack, -1); break;
            case 3: changeRepeat(stack, 1); break;
            case 4: setChannel(stack, HATCH, shellOnly ? 1 : 0); break;
            case 5:
                data(stack).setBoolean(REPLACE_TAG, !replaceBlocks);
                if (!replaceBlocks) data(stack).removeTag(DISMANTLE_TAG);
                break;
            case 6: changeRepeat(stack, -10); break;
            case 7: changeRepeat(stack, 10); break;
            case 8: data(stack).setBoolean(AE_TAG, !useAE); break;
            case BUILD: case REPLACE: case DISMANTLE:
                data(stack).setBoolean(REPLACE_TAG, action == REPLACE);
                data(stack).setBoolean(DISMANTLE_TAG, action == DISMANTLE);
                break;
            case SPEED: case SPEED + 1: case SPEED + 2:
                data(stack).setInteger(BUILD_TAG, action - SPEED);
                break;
            case 17:
                data(stack).setInteger(BUILD_TAG, (buildMode.ordinal() + 1) % BuildMode.values().length);
                break;
            case 9:
                data(stack).setBoolean(DISMANTLE_TAG, !dismantle);
                if (!dismantle) data(stack).removeTag(REPLACE_TAG);
                break;
            default: break;
        }
    }

    static void bindME(ItemStack stack, NBTTagCompound link) {
        NBTTagCompound tags = data(stack);
        tags.setTag(LINK_TAG, link);
        tags.setBoolean(AE_TAG, true);
    }

    private void changeRepeat(ItemStack stack, int delta) {
        setChannel(stack, HEIGHT, 0);
        setChannel(stack, LENGTH, 0);
        data(stack).setInteger(REPEAT_TAG, clamp(repeat + delta, 1, MAX_REPEAT));
    }

    public ItemStack trigger(ItemStack held, IConstructable target) {
        int id = -1;
        if (target instanceof MTEEnhancedMultiBlockBase) {
            MTEEnhancedMultiBlockBase<?> machine = (MTEEnhancedMultiBlockBase<?>) target;
            if (machine.getBaseMetaTileEntity() != null) id = machine.getBaseMetaTileEntity().getMetaTileID();
        }
        return trigger(held, target, id);
    }

    ItemStack trigger(ItemStack held, IConstructable target, int id) {
        ItemStack result = held.copy();
        ControllerProfile.clear(result);
        setChannel(result,PREFERENCES,0);
        if (!(target instanceof gregtech.common.tileentities.machines.multi.MTECleanroom))
            Cleanroom.reset(result);
        if (!HAS_MACHINE_CHANNELS) {
            setChannel(result, LEGACY_NO_HATCH, shellOnly ? 1 : 0);
            setChannel(result, HATCH, 0);
            if (target instanceof MTEDistillationTower && channel(result, HEIGHT) == 0) {
                setChannel(result, HEIGHT, Math.min(12, repeat + 2));
            }
        }
        result.stackSize = 1;
        String masterDimension = masterDimension(target);
        if (masterDimension != null) {
            int copied = channel(result, masterDimension);
            result.stackSize = copied > 0 ? copied : repeat;
            // These machines use the projector's quantity for shape. Keep their independent material defaults.
            if (channel(result, GLASS) == 0) setChannel(result, GLASS, 1);
            if (channel(result, "essentia_cell") == 0) setChannel(result, "essentia_cell", 1);
            return result;
        }
        IStructureDefinition<?> structure = target instanceof MTEEnhancedMultiBlockBase
            ? ((MTEEnhancedMultiBlockBase<?>) target).getStructureDefinition() : null;
        applyRepeat(result, structure, HEIGHT, false);
        // The LINAC's UI advertises physical length, but its constructor uses a relative slice index.
        applyRepeat(result, structure, LENGTH, target instanceof MTELINAC);
        int tier = channel(held, ControllerProfile.TIER);
        if (tier >= 1 && tier <= StructureTiers.MAX_INPUT && structure != null) {
            ItemStack selected = ControllerProfile.selected(held);
            if (selected != null && id == selected.getItemDamage()
                && StructureTiers.choices(selected).contains(tier)) {
                StructureTiers.pinChannels(structure, result);
                result.stackSize = tier;
            }
        }
        return result;
    }

    static String masterDimension(IConstructable target) {
        switch (target.getClass().getName()) {
            case "goodgenerator.blocks.tileEntity.MTEYottaFluidTank":
            case "bartworks.common.tileentities.multis.MTEManualTrafo":
                return HEIGHT;
            case "goodgenerator.blocks.tileEntity.MTELargeEssentiaSmeltery":
            case "tectech.thing.metaTileEntity.multi.MTEQuantumComputer":
            case "gregtech.common.tileentities.machines.multi.MTEResearchCompleter":
                return LENGTH;
            default: return null;
        }
    }

    private void applyRepeat(ItemStack trigger, IStructureDefinition<?> structure, String name, boolean relative) {
        if (channel(trigger, name) > 0) return;
        IChannelDefinition definition = structure == null || !HAS_MACHINE_CHANNELS ? null : structure.getChannelDefinition(name);
        if (definition == null || relative) {
            if (repeat > 1) setChannel(trigger, name, repeat);
        } else {
            int minimum = definition.getMinimumValue();
            setChannel(trigger, name, (int) Math.min(definition.getMaximumValue(), (long) minimum + repeat - 1));
        }
    }

    private static boolean hasMachineChannels() {
        try {
            IStructureDefinition.class.getMethod("getChannelDefinitions");
            return true;
        } catch (NoSuchMethodException ignored) {
            return false;
        }
    }

    private static NBTTagCompound data(ItemStack stack) {
        if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
        return stack.getTagCompound();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
