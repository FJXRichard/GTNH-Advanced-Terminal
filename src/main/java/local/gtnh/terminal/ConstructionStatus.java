package local.gtnh.terminal;

import java.util.Collections;

import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.structure.AutoPlaceEnvironment;
import com.gtnewhorizon.structurelib.structure.IStructureElement.BlocksToPlace;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

final class ConstructionStatus {
    static boolean complete(IConstructable target, TileEntity controller, ItemStack trigger, EntityPlayerMP actor,
        boolean shellOnly) {
        return scan(target, controller, trigger, actor, shellOnly, null);
    }

    static boolean scan(IConstructable target, TileEntity controller, ItemStack trigger, EntityPlayerMP actor,
            boolean shellOnly, FluidConstruction fluids) {
        World world = controller.getWorldObj();
        AutoPlaceEnvironment environment = AutoPlaceEnvironment.fromLegacy(
            (filter, simulate, count) -> Collections.emptyMap(), actor, message -> {});
        boolean[] pending = {false};
        StructureTraversal.Result result = StructureTraversal.scan(target, world, trigger, (machine, element, chosen, x, y, z) -> {
            if (pending[0]) return;
            if (!world.blockExists(x, y, z)) {
                pending[0] = true;
                return;
            }
            if (fluids != null) {
                net.minecraftforge.fluids.Fluid fluid = FluidElements.fluid(element);
                if (fluid != null) {
                    pending[0] = !fluids.inspect(fluid,x,y,z);
                    return;
                }
            }
            if (element == StructureUtility.isAir()) {
                pending[0] = !world.isAirBlock(x, y, z);
                if (pending[0]) TerminalItem.say(actor, "blockedAt", x, y, z);
                return;
            }
            BlocksToPlace choices = element.getBlocksToPlace(machine, world, x, y, z, chosen, environment);
            if (choices == null) return;
            if (!world.isAirBlock(x, y, z) && element.couldBeValid(machine, world, x, y, z, chosen)) return;
            if (choices.getStacks() == null) {
                pending[0] = !shellOnly;
                return;
            }
            for (ItemStack stack : choices.getStacks()) {
                if (stack != null && (!shellOnly || !TerminalItem.isHatch(stack))) {
                    pending[0] = true;
                    if (!world.isAirBlock(x,y,z) && !com.gtnewhorizon.structurelib.StructureLibAPI
                            .isBlockTriviallyReplaceable(world,x,y,z,actor)) TerminalItem.say(actor,"blockedAt",x,y,z);
                    return;
                }
            }
        });
        return result == StructureTraversal.Result.COMPLETE && !pending[0];
    }
}
