package local.gtnh.terminal.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import org.apache.commons.lang3.tuple.Pair;

import com.gtnewhorizon.structurelib.ChannelDescription;
import com.gtnewhorizon.structurelib.StructureLibAPI;
import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import gregtech.api.enums.GTValues;
import gregtech.api.util.GlassTier;
import gregtech.common.misc.GTStructureChannels;
import local.gtnh.terminal.Settings;
import local.gtnh.terminal.ControllerProfile;
import local.gtnh.terminal.StructureVariants;
import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

final class ChannelCatalog {
    private static final String FARM_TIER = "if_tier";
    private static final String FARM_SEED_BED = "if_tier.seed_bed";
    private static final String FARM_GROWTH = "if_tier.growth";
    private static final String FARM_SUPPORT = "if_tier.support";
    private static final List<String> FARM_GROUPS = Arrays.asList(FARM_SEED_BED, FARM_GROWTH, FARM_SUPPORT);

    static final class Choice {
        final int value;
        final ItemStack item;
        final String name;

        Choice(int value, ItemStack item, String name) {
            this.value = value;
            this.item = item;
            this.name = name;
        }
    }

    static List<String> materials(ItemStack held, boolean onlyMachine) {
        ItemStack controller = ControllerProfile.selected(held);
        Set<String> channels = new TreeSet<>(machineChannels(controller));
        if (!onlyMachine) {
            channels.addAll(otherChannels(held));
            channels.add(Settings.COIL);
            channels.add(Settings.GLASS);
        }
        channels.remove(Settings.HEIGHT);
        channels.remove(Settings.LENGTH);
        List<String> sorted = new ArrayList<>();
        if (channels.remove(Settings.COIL)) sorted.add(Settings.COIL);
        if (channels.remove(Settings.GLASS)) sorted.add(Settings.GLASS);
        sorted.addAll(channels);
        return sorted;
    }

    private static Set<String> otherChannels(ItemStack held) {
        Set<String> channels = new TreeSet<>();
        for (GTStructureChannels channel : GTStructureChannels.values()) channels.add(channel.get());
        channels.addAll(ChannelDescription.getAll().keySet());
        ChannelDataAccessor.iterateChannelData(held).forEach(entry -> channels.add(entry.getKey()));
        channels.removeIf(ControllerProfile::isReference);
        channels.remove(Settings.GLASS);
        channels.remove(Settings.COIL);
        channels.remove(Settings.HEIGHT);
        channels.remove(Settings.LENGTH);
        return visibleChannels(channels);
    }

    static Set<String> machineChannels(ItemStack controller) {
        return visibleChannels(ControllerProfile.channels(controller));
    }

    private static Set<String> visibleChannels(Set<String> channels) {
        channels.remove(Settings.HATCH);
        channels.remove("gt_no_hatch");
        channels.remove(StructureLibAPI.CHANNEL_SHOW_ERROR);
        channels.remove("if_upgrade");
        if (channels.remove(FARM_TIER) && ChannelDescription.getAll().containsKey(FARM_TIER)) {
            channels.addAll(FARM_GROUPS);
        }
        return channels;
    }

    static boolean isFarmGroup(String channel) {
        return FARM_GROUPS.contains(channel);
    }

    static String nativeChannel(String channel) {
        return isFarmGroup(channel) ? FARM_TIER : channel;
    }

    static String valueLabel(String channel, int value) {
        // CropsNH uses the number of repeat pieces as its channel value, starting at one for MV.
        return isFarmGroup(channel) && value < GTValues.VN.length - 1 ? voltage(value + 1) : Integer.toString(value);
    }

    static String label(String channel) {
        String key = "terminal.channel." + channel;
        if (StatCollector.canTranslate(key)) return StatCollector.translateToLocal(key);
        for (GTStructureChannels nativeChannel : GTStructureChannels.values()) {
            if (nativeChannel.get().equals(channel)) {
                String nativeKey = "channels.gregtech.subchannel." + nativeChannel.name().toLowerCase(Locale.ROOT);
                if (StatCollector.canTranslate(nativeKey)) return StatCollector.translateToLocal(nativeKey);
            }
        }
        return channel.replace('_', ' ');
    }

    static String voltage(int tier) {
        return tier >= 0 && tier < GTValues.VN.length ? GTValues.VN[tier] : Integer.toString(tier);
    }

    static Set<Integer> glassTiers() {
        Set<Integer> tiers = new TreeSet<>();
        for (Pair<Block, Integer> glass : GlassTier.getGlassList()) {
            Integer tier = GlassTier.getGlassBlockTier(glass.getLeft(), glass.getRight());
            if (tier != null) tiers.add(tier);
        }
        return tiers;
    }

    static Integer glassTier(int value) {
        List<Pair<Block, Integer>> glasses = GlassTier.getGlassList();
        if (value < 1 || value > glasses.size()) return null;
        Pair<Block, Integer> glass = glasses.get(value - 1);
        return GlassTier.getGlassBlockTier(glass.getLeft(), glass.getRight());
    }

    static ItemStack glassItem(int value) {
        List<Pair<Block, Integer>> glasses = GlassTier.getGlassList();
        if (value < 1 || value > glasses.size()) return null;
        Pair<Block, Integer> glass = glasses.get(value - 1);
        return new ItemStack(glass.getLeft(), 1, glass.getRight());
    }

    static List<Choice> choices(String channel, Integer glassTier) {
        List<Choice> choices = new ArrayList<>();
        if (Settings.GLASS.equals(channel)) {
            List<Pair<Block, Integer>> glasses = GlassTier.getGlassList();
            for (int index = 0; index < glasses.size(); index++) {
                Pair<Block, Integer> glass = glasses.get(index);
                if (glassTier == null || glassTier.equals(GlassTier.getGlassBlockTier(glass.getLeft(), glass.getRight()))) {
                    add(choices, index + 1, glass.getLeft(), glass.getRight());
                }
            }
        } else {
            boolean farmGroup = isFarmGroup(channel);
            StructureVariants.forEach(nativeChannel(channel), (item, value) -> {
                if (!farmGroup || channel.equals(farmGroup(item))) add(choices, value, item);
            });
        }
        choices.sort(Comparator.comparingInt((Choice choice) -> choice.value).thenComparing(choice -> choice.name));
        return choices;
    }

    private static String farmGroup(ItemStack item) {
        String block = Block.blockRegistry.getNameForObject(Block.getBlockFromItem(item.getItem()));
        if ("cropsnh:cropsnh.seedBed".equals(block)) return FARM_SEED_BED;
        if ("cropsnh:cropsnh.growthAccelerationUnit".equals(block)
            || "cropsnh:cropsnh.overclockedGrowthAccelerationUnit".equals(block)) return FARM_GROWTH;
        return FARM_SUPPORT;
    }

    private static void add(List<Choice> choices, int value, Block block, int meta) {
        if (block != null) add(choices, value, new ItemStack(block, 1, meta));
    }

    private static void add(List<Choice> choices, int value, ItemStack item) {
        if (value < 1 || item == null || item.getItem() == null) return;
        for (Choice choice : choices) if (choice.value == value && item.isItemEqual(choice.item)) return;
        choices.add(new Choice(value, item, item.getDisplayName()));
    }
}
