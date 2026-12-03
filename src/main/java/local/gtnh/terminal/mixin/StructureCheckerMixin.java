package local.gtnh.terminal.mixin;

import com.gtnewhorizon.structurelib.structure.IStructureElement;
import gregtech.api.structure.StructureChecker;
import local.gtnh.terminal.StructureDismantle;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Desc;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = StructureChecker.class, remap = false)
public abstract class StructureCheckerMixin<T> {
    @Shadow T instance;

    @Inject(target = @Desc(value = "visit", ret = boolean.class,
        args = {IStructureElement.class, World.class, int.class, int.class, int.class, int.class, int.class, int.class}),
        at = @At("RETURN"))
    private void captureCheckedBlock(IStructureElement<T> element, World world, int x, int y, int z,
        int a, int b, int c, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValue()) StructureDismantle.checked(instance, element, world, x, y, z);
    }

    @Inject(target = @Desc(value = "blockNotLoaded", ret = boolean.class,
        args = {IStructureElement.class, World.class, int.class, int.class, int.class, int.class, int.class, int.class}),
        at = @At("HEAD"))
    private void captureUnloadedBlock(IStructureElement<T> element, World world, int x, int y, int z,
        int a, int b, int c, CallbackInfoReturnable<Boolean> result) {
        StructureDismantle.checkedUnloaded(instance, world);
    }
}
