package local.gtnh.terminal.mixin;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureWalker;
import local.gtnh.terminal.StructureTraversal;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Desc;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = IStructureDefinition.class, remap = false)
public interface StructureDefinitionMixin {
    @Inject(
        target = @Desc(value = "iterate", ret = boolean.class, args = {Object.class, ItemStack.class,
            IStructureElement[].class, World.class, ExtendedFacing.class, int.class, int.class, int.class,
            int.class, int.class, int.class, boolean.class, Boolean.class}),
        at = @At("HEAD"), cancellable = true)
    static <T> void collectTerminalPiece(T machine, ItemStack trigger, IStructureElement<T>[] elements,
        World world, ExtendedFacing facing, int x, int y, int z, int a, int b, int c,
        boolean hintsOnly, Boolean checkMode, CallbackInfoReturnable<Boolean> result) {
        if (checkMode == null && StructureTraversal.isScanning(machine, world)) {
            result.setReturnValue(StructureUtilityAccessor.visit(elements, world, facing, x, y, z, a, b, c,
                IStructureWalker.ignoreBlockUnloaded((element, w, px, py, pz, pa, pb, pc) ->
                    StructureTraversal.visit(machine, element, trigger, px, py, pz)), "gtnhterminal"));
        }
    }
}
