package local.gtnh.terminal.mixin;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureWalker;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = StructureUtility.class, remap = false)
public interface StructureUtilityAccessor {
    @Invoker("iterateV2")
    static <T> boolean visit(IStructureElement<T>[] elements, World world, ExtendedFacing facing,
        int x, int y, int z, int a, int b, int c, IStructureWalker<T> walker, String operation) {
        throw new AssertionError();
    }
}
