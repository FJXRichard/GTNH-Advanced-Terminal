package local.gtnh.terminal;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElementChain;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.IFluidBlock;

public final class FluidElements {
    private static final Map<IStructureElement<?>, Block> BLOCKS =
        Collections.synchronizedMap(new WeakHashMap<>());

    public static void register(IStructureElement<?> element, Block block) {
        if (block == Blocks.water || block == Blocks.lava || block instanceof IFluidBlock)
            BLOCKS.put(element, block);
    }

    private static class Water {
        static final Class<?> TYPE = findType();
        private static Class<?> findType() {
            try {
                return gregtech.api.util.GTStructureUtility.ofAnyWater(false).getClass();
            } catch (LinkageError olderGregTech) {
                return null;
            }
        }
    }

    static Fluid fluid(IStructureElement<?> element) {
        // GT uses [water, air] and [lava, air] for optional pools. Never infer a
        // pool from air alone, a hatch, or a choice between unrelated materials.
        if (element instanceof IStructureElementChain) {
            IStructureElement<?>[] options = ((IStructureElementChain<?>) element).fallbacks();
            if (options.length != 2 || options[1] != StructureUtility.isAir()) return null;
            element = options[0];
        }
        if (element.getClass() == Water.TYPE) return FluidRegistry.WATER;
        Block block = BLOCKS.get(element);
        if (block == null) return null;
        if (block == Blocks.water) return FluidRegistry.WATER;
        if (block == Blocks.lava) return FluidRegistry.LAVA;
        Fluid fluid = FluidRegistry.lookupFluidForBlock(block);
        return fluid != null && fluid.getBlock() == block ? fluid : null;
    }
}
