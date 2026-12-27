package local.gtnh.terminal.mixin;

import com.gtnewhorizon.structurelib.structure.IStructureElement;
import gregtech.api.util.HatchElementBuilder;
import local.gtnh.terminal.InstalledHatches;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Remember the existing-tile test, without changing GT's construction or structure checks. */
@Mixin(value = HatchElementBuilder.class, remap = false)
public abstract class HatchElementMixin<T> {
    @SuppressWarnings("unchecked")
    @Inject(method = "build", at = @At("RETURN"))
    private void terminalRememberHatch(CallbackInfoReturnable<IStructureElement<T>> result) {
        HatchElementBuilder<T> builder = (HatchElementBuilder<T>)(Object)this;
        InstalledHatches.register(result.getReturnValue(), builder.getShouldSkip());
    }
}
