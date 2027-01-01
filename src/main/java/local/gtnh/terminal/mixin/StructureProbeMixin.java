package local.gtnh.terminal.mixin;

import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import local.gtnh.terminal.StructureTiers;
import local.gtnh.terminal.MeasuredStructure;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MTEEnhancedMultiBlockBase.class, remap = false)
public abstract class StructureProbeMixin implements MeasuredStructure.Source {
    @Unique private MeasuredStructure gtnhterminal$measurement;

    @Override public MeasuredStructure terminalMeasurement() { return gtnhterminal$measurement; }

    @Inject(method = "onStructureCheckFinished", at = @At("HEAD"), require = 0)
    private void captureTerminalBounds(IGregTechTileEntity tile, CallbackInfo info) {
        gtnhterminal$measurement = MeasuredStructure.read(this);
        MeasuredStructure.record(tile,gtnhterminal$measurement);
    }

    @Inject(method = "buildPiece", at = @At("HEAD"), cancellable = true)
    private void captureTerminalPiece(String name, ItemStack trigger, boolean hintsOnly, int a, int b, int c,
        CallbackInfoReturnable<Boolean> result) {
        if (StructureTiers.capture(this, name, trigger, a, b, c)) result.setReturnValue(true);
    }
}
