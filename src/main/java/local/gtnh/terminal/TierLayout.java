package local.gtnh.terminal;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.structure.AutoPlaceEnvironment;
import com.gtnewhorizon.structurelib.structure.ISpecialItemBlock;
import com.gtnewhorizon.structurelib.structure.IStructureElement.BlocksToPlace;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import gregtech.api.util.GlassTier;
import gregtech.common.blocks.BlockFrameBox;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.World;

/** One complete native construct call, in world coordinates including the controller's flip and rotation. */
final class TierLayout {
    final int tier;
    // An opaque element occupies a position but must never be treated as air or a removable part.
    final Map<ChunkCoordinates, Part> cells = new LinkedHashMap<>();
    final Set<ChunkCoordinates> occupiedAir = new HashSet<>();

    TierLayout(int tier) { this.tier = tier; }

    StructureTraversal.Result read(IConstructable target, TileEntity controller, ItemStack chosen, EntityPlayerMP actor) {
        World world = controller.getWorldObj();
        ItemStack trigger = chosen.copy();
        trigger.stackSize = tier;
        // Compare shells independently of inventory contents and the current hatch quota.
        Settings.setChannel(trigger, Settings.HATCH, 0);
        AutoPlaceEnvironment empty = AutoPlaceEnvironment.fromLegacy(
            (filter, simulate, count) -> Collections.emptyMap(), actor, chat -> {});
        return StructureTraversal.scan(target, world, trigger, (machine, element, stack, x, y, z) -> {
            if (x == controller.xCoord && y == controller.yCoord && z == controller.zCoord) return;
            if (element == StructureUtility.isAir()) {
                if (tier == chosen.stackSize && !world.isAirBlock(x,y,z))
                    occupiedAir.add(new ChunkCoordinates(x,y,z));
                return;
            }
            ChunkCoordinates pos = new ChunkCoordinates(x,y,z);
            Part part = single(element.getBlocksToPlace(machine, world, x,y,z,stack,empty));
            // A PCB factory may contain any accepted glass, even if the terminal has never
            // selected a glass channel. Prove the installed variant with the same master tier.
            Block installed = world.getBlock(x,y,z);
            if (part != Part.OPAQUE && installed != Blocks.air && !part.installed(world,pos)
                && world.getTileEntity(x,y,z) == null) {
                int glass = glassChannel(installed,world.getBlockMetadata(x,y,z));
                if (glass > 0) {
                    ItemStack probe = stack.copy();
                    Settings.setChannel(probe,Settings.GLASS,glass);
                    Part variant = single(element.getBlocksToPlace(machine,world,x,y,z,probe,empty));
                    if (variant.installed(world,pos)) part = variant;
                }
            }
            if (cells.containsKey(pos) && !part.same(cells.get(pos))) part = Part.OPAQUE;
            cells.put(pos, part);
        });
    }

    // A partially converted overlap may already contain target parts. An isolated matching
    // casing in an adjacent machine cannot establish the source layout by itself.
    int match(World world, TierLayout desired, Set<ChunkCoordinates> independent) {
        int matched = 0;
        for (Map.Entry<ChunkCoordinates,Part> entry : cells.entrySet()) {
            ChunkCoordinates p = entry.getKey();
            Part old = entry.getValue();
            if (old == Part.OPAQUE || independent.contains(p)) continue;
            if (old.installed(world,p)) {
                matched++;
                continue;
            }
            Part next = desired.cells.get(p);
            if (next != null && next.installed(world,p)) continue;
            if (TerminalItem.isHatchAt(world.getTileEntity(p.posX,p.posY,p.posZ))) continue;
            return 0;
        }
        return matched;
    }

    private static int glassChannel(Block block, int meta) {
        int channel = 0;
        for (org.apache.commons.lang3.tuple.Pair<Block,Integer> entry : GlassTier.getGlassList()) {
            channel++;
            if (entry.getLeft() == block && entry.getRight() == meta) return channel;
        }
        return 0;
    }

    private static Part single(BlocksToPlace choices) {
        if (choices == null || choices.getStacks() == null) return Part.OPAQUE;
        Part part = null;
        for (ItemStack stack : choices.getStacks()) {
            if (stack == null || TerminalItem.isHatch(stack)) continue;
            if (!(stack.getItem() instanceof ItemBlock) || stack.hasTagCompound()) return Part.OPAQUE;
            Block block = Block.getBlockFromItem(stack.getItem());
            if (block == null || block == Blocks.air) return Part.OPAQUE;
            int meta = block instanceof BlockFrameBox ? stack.getItemDamage() : StructureReplacement.placementMeta(block, stack);
            if (meta < 0 || meta > (block instanceof BlockFrameBox ? BlockFrameBox.MATERIAL_MASK : 15)
                || block.hasTileEntity(meta)) return Part.OPAQUE;
            // Reject lossy item metadata (including wildcard inputs). Do not refund an
            // expensive variant for a plain block whose item maps several variants to zero.
            if (!(block instanceof BlockFrameBox) && !(stack.getItem() instanceof ISpecialItemBlock)
                && block.damageDropped(meta) != stack.getItemDamage()) return Part.OPAQUE;
            if (part != null && (part.block != block || part.meta != meta || !part.item.isItemEqual(stack)))
                return Part.OPAQUE;
            ItemStack unit = stack.copy();
            unit.stackSize = 1;
            part = new Part(block, meta, unit);
        }
        return part == null ? Part.OPAQUE : part;
    }

    static final class Part {
        static final Part OPAQUE = new Part(null, -1, null);
        final Block block;
        final int meta;
        final ItemStack item;

        Part(Block block, int meta, ItemStack item) {
            this.block = block;
            this.meta = meta;
            this.item = item;
        }

        boolean same(Part other) {
            return other != null && block == other.block && meta == other.meta;
        }

        boolean installed(World world, ChunkCoordinates p) {
            return this != OPAQUE && world.getBlock(p.posX,p.posY,p.posZ) == block
                && world.getBlockMetadata(p.posX,p.posY,p.posZ) == meta
                && world.getTileEntity(p.posX,p.posY,p.posZ) == null;
        }
    }
}
