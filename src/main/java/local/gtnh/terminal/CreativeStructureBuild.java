package local.gtnh.terminal;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

import com.gtnewhorizon.structurelib.StructureLibAPI;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.World;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.ForgeEventFactory;

final class CreativeStructureBuild {
    static boolean apply(IConstructable target, TileEntity controller, EntityPlayerMP actor, ItemStack held,
        ItemStack trigger, boolean shellOnly) {
        World world = controller.getWorldObj();
        Map<ChunkCoordinates, BooleanSupplier> placements = new LinkedHashMap<>();
        StructureTraversal.Result result = StructureTraversal.scan(target, world, trigger, (machine, element, settings, x, y, z) -> {
            if (x == controller.xCoord && y == controller.yCoord && z == controller.zCoord) return;
            if (!world.blockExists(x, y, z)) return;
            placements.putIfAbsent(new ChunkCoordinates(x, y, z),
                () -> element.placeBlock(machine, world, x, y, z, settings));
        });
        if (result == StructureTraversal.Result.UNLOADED) {
            TerminalItem.say(actor, "structureUnloaded");
            return true;
        }
        if (result != StructureTraversal.Result.COMPLETE) return false;
        int placed = 0;
        for (Map.Entry<ChunkCoordinates, BooleanSupplier> entry : placements.entrySet()) {
            ChunkCoordinates pos = entry.getKey();
            if (place(world, pos.posX, pos.posY, pos.posZ, actor, held, entry.getValue(), shellOnly)) placed++;
        }
        if (placed > 0 && target instanceof MTEEnhancedMultiBlockBase) {
            MTEEnhancedMultiBlockBase<?> machine = (MTEEnhancedMultiBlockBase<?>) target;
            machine.checkStructure(true, machine.getBaseMetaTileEntity());
        }
        boolean complete = ConstructionStatus.complete(target, controller, trigger, actor, shellOnly);
        TerminalItem.say(actor, placed == 0 ? "creativeUnchanged"
            : complete ? "constructionDone" : "creativePlaced", placed);
        return true;
    }

    private static boolean place(World world, int x, int y, int z, EntityPlayerMP actor, ItemStack held,
        BooleanSupplier placement, boolean shellOnly) {
        if (!world.canMineBlock(actor, x, y, z) || !actor.canPlayerEdit(x, y, z, 1, held)
            || world.getTileEntity(x, y, z) != null
            || !StructureLibAPI.isBlockTriviallyReplaceable(world, x, y, z, actor)) return false;
        BlockSnapshot snapshot = BlockSnapshot.getBlockSnapshot(world, x, y, z);
        placement.getAsBoolean();
        if (world.getBlock(x, y, z) == snapshot.replacedBlock
            && world.getBlockMetadata(x, y, z) == snapshot.meta) return false;
        if ((shellOnly && TerminalItem.isHatchAt(world.getTileEntity(x, y, z)))
            || ForgeEventFactory.onPlayerBlockPlace(actor, snapshot, ForgeDirection.UP).isCanceled()) {
            snapshot.restore(true, false);
            world.markBlockForUpdate(x, y, z);
            return false;
        }
        return true;
    }
}
