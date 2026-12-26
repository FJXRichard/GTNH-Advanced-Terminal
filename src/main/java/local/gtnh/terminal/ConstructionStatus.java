package local.gtnh.terminal;

import java.util.Collections;

import com.gtnewhorizon.structurelib.StructureLibAPI;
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
        return scan(target, controller, trigger, actor, shellOnly, null, null);
    }

    static boolean scan(IConstructable target, TileEntity controller, ItemStack trigger, EntityPlayerMP actor,
            boolean shellOnly, FluidConstruction fluids, MaterialBill bill) {
        World world = controller.getWorldObj();
        AutoPlaceEnvironment environment = AutoPlaceEnvironment.fromLegacy(
            (filter, simulate, count) -> Collections.emptyMap(), actor, message -> {});
        boolean[] pending = {false};
        boolean[] blocked = {false};
        StructureTraversal.Result result = StructureTraversal.scan(target, world, trigger, (machine, element, chosen, x, y, z) -> {
            // Creative completion only needs the first mismatch. A bill needs the entire structure.
            if (pending[0] && bill == null) return;
            if (x == controller.xCoord && y == controller.yCoord && z == controller.zCoord) return;
            if (!world.blockExists(x,y,z)) {
                pending[0] = true;
                if (bill != null) bill.incomplete();
                return;
            }
            if (fluids != null) {
                net.minecraftforge.fluids.Fluid fluid = FluidElements.fluid(element);
                if (fluid != null) {
                    if (!fluids.inspect(fluid,x,y,z)) pending[0] = true;
                    return;
                }
            }
            boolean air = world.isAirBlock(x,y,z);
            if (element == StructureUtility.isAir()) {
                if (!air) {
                    pending[0] = true;
                    if (!blocked[0]) TerminalItem.say(actor,"blockedAt",x,y,z);
                    blocked[0] = true;
                }
                return;
            }
            BlocksToPlace choices = element.getBlocksToPlace(machine,world,x,y,z,chosen,environment);
            if (choices == null || (!air && element.couldBeValid(machine,world,x,y,z,chosen))) return;
            Iterable<ItemStack> stacks = choices.getStacks();
            boolean occupied = !air && !StructureLibAPI.isBlockTriviallyReplaceable(world,x,y,z,actor);
            if (bill != null && !occupied) {
                if (bill.add(x,y,z,stacks,shellOnly)) pending[0] = true;
                return;
            }
            boolean required = stacks == null && !shellOnly;
            if (stacks != null) for (ItemStack stack : stacks) {
                if (stack != null && stack.getItem() != null && (!shellOnly || !TerminalItem.isHatch(stack))) {
                    required = true;
                    break;
                }
            }
            if (!required) return;
            pending[0] = true;
            if (occupied && !blocked[0]) {
                TerminalItem.say(actor,"blockedAt",x,y,z);
                blocked[0] = true;
            }
        });
        if (bill != null && result != StructureTraversal.Result.COMPLETE) bill.incomplete();
        return result == StructureTraversal.Result.COMPLETE && !pending[0];
    }
}
