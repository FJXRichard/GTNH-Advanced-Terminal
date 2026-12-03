package local.gtnh.terminal;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import org.apache.commons.lang3.tuple.Pair;

import com.gtnewhorizon.structurelib.ChannelDescription;
import cpw.mods.fml.common.registry.GameRegistry;
import goodgenerator.loader.Loaders;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.util.GlassTier;
import gregtech.common.tileentities.machines.multi.MTEElectricImplosionCompressor;
import gtnhintergalactic.tile.multi.elevator.ElevatorUtil;
import kekztech.common.tileentities.MTETankTFFT;
import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

public final class StructureVariants {
    private StructureVariants() {}

    public static void forEach(String channel, BiConsumer<ItemStack, Integer> consumer) {
        if (Settings.GLASS.equals(channel)) GlassTier.getGlassList();
        ChannelDescription description = ChannelDescription.getAll().get(channel);
        if (description != null) {
            for (Map.Entry<ItemStack, Integer> entry : description.getItems().entrySet()) {
                consumer.accept(entry.getKey(), entry.getValue());
            }
        }
        // These machines declare tiers inline and do not register them as projector indicators.
        switch (channel) {
            case "motor": add(consumer, ElevatorUtil.getMotorTiers()); break;
            case "piston_block": add(consumer, MTEElectricImplosionCompressor.getTierBlockList()); break;
            case "essentia_cell":
                for (int i = 0; i < 4; i++) add(consumer, i + 1, Loaders.essentiaCell, i);
                break;
            case "field":
                for (MTETankTFFT.Field field : MTETankTFFT.Field.values()) {
                    int level = field.ordinal() + 1;
                    add(consumer, level, kekztech.common.Blocks.tfftStorageField, level);
                }
                break;
            case "construct":
                Block device = GameRegistry.findBlock("Thaumcraft", "blockMetalDevice");
                add(consumer, 1, device, 9);
                add(consumer, 2, device, 3);
                break;
            case "super_chest":
                String[] voltages = {"LV", "MV", "HV", "EV", "IV"};
                for (int i = 0; i < voltages.length; i++) {
                    consumer.accept(ItemList.valueOf("Super_Chest_" + voltages[i]).get(1), i + 1);
                    consumer.accept(ItemList.valueOf("Quantum_Chest_" + voltages[i]).get(1), i + 6);
                }
                break;
            case "casing":
                for (int i = 0; i < 3; i++) add(consumer, i + 1, GregTechAPI.sBlockCasings12, 10 + i);
                break;
            default: break;
        }
    }

    private static void add(BiConsumer<ItemStack, Integer> consumer, List<Pair<Block, Integer>> variants) {
        for (int i = 0; i < variants.size(); i++) {
            add(consumer, i + 1, variants.get(i).getLeft(), variants.get(i).getRight());
        }
    }

    private static void add(BiConsumer<ItemStack, Integer> consumer, int value, Block block, int meta) {
        if (block != null) consumer.accept(new ItemStack(block, 1, meta), value);
    }
}
