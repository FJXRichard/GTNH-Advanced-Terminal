package local.gtnh.terminal.mixin;

import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import local.gtnh.terminal.FluidElements;
import net.minecraft.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Desc;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// BlocksToPlace converts blocks to items, which loses the identity of water and lava.
@Mixin(value = StructureUtility.class, remap = false)
public abstract class FluidElementMixin {
    @Inject(target = @Desc(value = "ofBlock", ret = IStructureElement.class,
        args = {Block.class, int.class, Block.class, int.class}), at = @At("RETURN"))
    private static void terminalExactFluid(Block block, int meta, Block fallback, int fallbackMeta,
            CallbackInfoReturnable<IStructureElement<?>> result) {
        if (meta == 0 && block == fallback) FluidElements.register(result.getReturnValue(), block);
    }

    @Inject(target = @Desc(value = "ofBlockAnyMeta", ret = IStructureElement.class,
        args = {Block.class, Block.class, int.class}), at = @At("RETURN"))
    private static void terminalFluid(Block block, Block fallback, int fallbackMeta,
            CallbackInfoReturnable<IStructureElement<?>> result) {
        if (block == fallback) FluidElements.register(result.getReturnValue(), block);
    }
}
