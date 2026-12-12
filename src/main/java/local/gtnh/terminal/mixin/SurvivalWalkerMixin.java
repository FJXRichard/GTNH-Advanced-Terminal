package local.gtnh.terminal.mixin;

import com.gtnewhorizon.structurelib.structure.IStructureElement;
import local.gtnh.terminal.ConstructionJobs;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.gtnewhorizon.structurelib.structure.SurvivalBuildStructureWalker", remap = false)
public abstract class SurvivalWalkerMixin<T> {
    @Shadow @Final T object;
    @Shadow private int built;

    @Inject(method = "visit", at = @At("HEAD"), cancellable = true)
    private void terminalDeferFluid(IStructureElement<T> element, World world, int x, int y, int z,
            int a, int b, int c, CallbackInfoReturnable<Boolean> result) {
        if (ConstructionJobs.deferFluid(object, element)) result.setReturnValue(true);
    }

    @Inject(method = "visit", at = @At("RETURN"), cancellable = true)
    private void terminalYield(CallbackInfoReturnable<Boolean> result) {
        if (built > 0 && result.getReturnValueZ() && ConstructionJobs.shouldYield(object, built)) {
            result.setReturnValue(false);
        }
    }
}
