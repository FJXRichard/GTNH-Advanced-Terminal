package local.gtnh.terminal;

import java.util.LinkedHashSet;
import java.util.Set;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.alignment.enumerable.Flip;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraftforge.common.util.ForgeDirection;

/** Capture GT's native sequence of pieces without a tile, world or hint particles. */
public final class ProjectionShape {
    private static final ThreadLocal<ProjectionShape> ACTIVE = new ThreadLocal<>();
    private final MTEEnhancedMultiBlockBase<?> probe;
    private final Set<ChunkCoordinates> cells = new LinkedHashSet<>();
    private int budget = 500000;
    private int left, right, top, bottom, front, back;

    private ProjectionShape(MTEEnhancedMultiBlockBase<?> prototype) {
        probe = (MTEEnhancedMultiBlockBase<?>) prototype.newMetaEntity(null);
        if (probe == prototype || probe.getBaseMetaTileEntity() != null) throw new IllegalStateException("Attached probe");
    }

    public static ProjectionShape read(ItemStack terminal) {
        ItemStack controller = ControllerProfile.selected(terminal);
        if (controller == null || ACTIVE.get() != null) return null;
        try {
            ProjectionShape shape = new ProjectionShape(ControllerProfile.machine(controller));
            ACTIVE.set(shape);
            ItemStack trigger = new Settings(terminal).trigger(terminal, shape.probe, controller.getItemDamage());
            shape.probe.construct(trigger, true);
            return shape.cells.isEmpty() ? null : shape;
        } catch (RuntimeException | LinkageError unsupported) {
            org.apache.logging.log4j.LogManager.getLogger(AdvancedTerminal.ID).debug("Cannot project controller", unsupported);
            return null;
        } finally {
            ACTIVE.remove();
        }
    }

    static boolean capture(Object machine, String name, int a, int b, int c) {
        ProjectionShape shape = ACTIVE.get();
        if (shape == null || machine != shape.probe) return false;
        // Mirror StructureLib.iterateV2 navigation, including negative offsets and row resets.
        int i = -a, j = -b, k = -c;
        for (IStructureElement<?> element : shape.probe.getStructureDefinition().getStructureFor(name)) {
            if (--shape.budget < 0) throw new IllegalStateException("Projection too large");
            if (element.isNavigating()) {
                i = (element.resetA() ? -a : i) + element.getStepA();
                j = (element.resetB() ? -b : j) + element.getStepB();
                k = (element.resetC() ? -c : k) + element.getStepC();
            } else {
                if (element != StructureUtility.isAir() && (i != 0 || j != 0 || k != 0)) {
                    shape.cells.add(new ChunkCoordinates(i, j, k));
                    shape.left = Math.min(i, shape.left);
                    shape.right = Math.max(i, shape.right);
                    shape.top = Math.min(j, shape.top);
                    shape.bottom = Math.max(j, shape.bottom);
                    shape.front = Math.min(k, shape.front);
                    shape.back = Math.max(k, shape.back);
                }
                i++;
            }
        }
        return true;
    }

    static ExtendedFacing facing(ForgeDirection direction, boolean mirror) {
        ExtendedFacing base = ExtendedFacing.of(direction);
        return mirror ? base.with(Flip.HORIZONTAL) : base;
    }

    public ChunkCoordinates anchor(ForgeDirection direction, boolean mirror, int index) {
        if (index == 0) return new ChunkCoordinates(0,0,0);
        int corner = index - 1;
        boolean far = (corner & 2) != 0;
        int[] abc = { ((corner & 1) != 0) ^ far ? right : left,
            corner < 4 ? bottom : top, far ? back : front };
        int[] xyz = new int[3];
        facing(direction, mirror).getWorldOffset(abc, xyz);
        return new ChunkCoordinates(xyz[0],xyz[1],xyz[2]);
    }

    public int width() { return right - left + 1; }
    public int height() { return bottom - top + 1; }
    public int depth() { return back - front + 1; }

    public boolean sampled() { return cells.size() > 4096; }

    public ChunkCoordinates[] preview(ForgeDirection direction, boolean mirror) {
        ExtendedFacing transform = facing(direction, mirror);
        // Sample before transforming. Rotating a large machine should never allocate
        // hundreds of thousands of coordinates which will not be rendered.
        int stride = Math.max(1,(cells.size()+4095)/4096);
        ChunkCoordinates[] result = new ChunkCoordinates[(cells.size()+stride-1)/stride];
        int[] abc = new int[3], xyz = new int[3];
        int index = 0, visited = 0;
        for (ChunkCoordinates cell : cells) {
            if (visited++ % stride != 0) continue;
            abc[0] = cell.posX;
            abc[1] = cell.posY;
            abc[2] = cell.posZ;
            transform.getWorldOffset(abc, xyz);
            result[index++] = new ChunkCoordinates(xyz[0], xyz[1], xyz[2]);
        }
        return result;
    }
}
