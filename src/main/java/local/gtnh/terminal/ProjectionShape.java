package local.gtnh.terminal;

import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Set;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.alignment.enumerable.Flip;
import com.gtnewhorizon.structurelib.alignment.enumerable.Rotation;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraftforge.common.util.ForgeDirection;

/** Capture GT's native sequence of pieces without a tile, world or hint particles. */
public final class ProjectionShape {
    // Keep the existing controller and eight corner IDs stable on the wire.
    public static final int BELOW_CONTROLLER = 9;
    public static final int ANCHOR_COUNT = BELOW_CONTROLLER + 1;
    private static final ThreadLocal<ProjectionShape> ACTIVE = new ThreadLocal<>();
    private final MTEEnhancedMultiBlockBase<?> probe;
    private final Set<ChunkCoordinates> cells = new LinkedHashSet<>();
    private Set<String> channels;
    private IdentityHashMap<IStructureElement<?>,Boolean> inspected;
    private int budget = 500000;
    private int left, right, top, bottom, front, back;

    private ProjectionShape(Cleanroom room) {
        probe = null;
        room.visit((a,b,c,filter) -> add(a,b,c));
    }

    private void add(int i,int j,int k) {
        cells.add(new ChunkCoordinates(i,j,k));
        left = Math.min(i,left);
        right = Math.max(i,right);
        top = Math.min(j,top);
        bottom = Math.max(j,bottom);
        front = Math.min(k,front);
        back = Math.max(k,back);
    }

    private ProjectionShape(MTEEnhancedMultiBlockBase<?> prototype) {
        probe = (MTEEnhancedMultiBlockBase<?>) prototype.newMetaEntity(null);
        if (probe == prototype || probe.getBaseMetaTileEntity() != null) throw new IllegalStateException("Attached probe");
    }

    public static ProjectionShape read(ItemStack terminal) {
        return read(terminal,null);
    }

    /** The settings screen can also learn channels from the actual pieces of this model. */
    public static ProjectionShape read(ItemStack terminal, Set<String> channels) {
        ItemStack controller = ControllerProfile.selected(terminal);
        if (controller == null || ACTIVE.get() != null) return null;
        if (Cleanroom.matches(controller)) return new ProjectionShape(Cleanroom.read(terminal));
        try {
            ProjectionShape shape = new ProjectionShape(ControllerProfile.machine(controller));
            if (channels != null && Settings.HAS_MACHINE_CHANNELS) {
                shape.channels = channels;
                shape.inspected = new IdentityHashMap<>();
            }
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
        com.gtnewhorizon.structurelib.structure.IStructureDefinition<?> definition = shape.probe.getStructureDefinition();
        if (definition == null) throw new IllegalStateException("No detached structure definition");
        for (IStructureElement<?> element : definition.getStructureFor(name)) {
            if (--shape.budget < 0) throw new IllegalStateException("Projection too large");
            if (element.isNavigating()) {
                i = (element.resetA() ? -a : i) + element.getStepA();
                j = (element.resetB() ? -b : j) + element.getStepB();
                k = (element.resetC() ? -c : k) + element.getStepC();
            } else {
                if (shape.inspected != null && shape.inspected.put(element,Boolean.TRUE) == null)
                    shape.collectChannels(element);
                if (element != StructureUtility.isAir() && (i != 0 || j != 0 || k != 0)) {
                    shape.add(i,j,k);
                }
                i++;
            }
        }
        return true;
    }

    private void collectChannels(IStructureElement<?> element) {
        try {
            java.util.Collection<String> keys = element.getChannels();
            if (keys != null) for (String key : keys) {
                if (key != null && !key.trim().isEmpty() && !ControllerProfile.isReference(key)) channels.add(key);
            }
        } catch (RuntimeException | LinkageError unavailable) {
            // An optional metadata provider must not make the geometry disappear.
        }
    }

    static ExtendedFacing facing(ForgeDirection direction, boolean mirror) {
        return facing(direction,mirror,false);
    }

    static ExtendedFacing facing(ForgeDirection direction, boolean mirror, boolean inverted) {
        // GT normally disallows Flip.VERTICAL. Cancel the horizontal reversal of a half turn.
        return ExtendedFacing.of(direction, inverted ? Rotation.UPSIDE_DOWN : Rotation.NORMAL,
            mirror ^ inverted ? Flip.HORIZONTAL : Flip.NONE);
    }

    public boolean permits(ForgeDirection face, boolean mirror, boolean inverted) {
        if (inverted && (probe == null || face.offsetY != 0)) return false;
        if (probe == null) return face.offsetY == 0 && !mirror;
        try {
            return probe.isNewExtendedFacingValid(facing(face,mirror,inverted));
        } catch (RuntimeException | LinkageError needsTile) {
            // The server checks the installed controller's actual alignment before charging.
            return true;
        }
    }

    public ChunkCoordinates anchor(ForgeDirection direction, boolean mirror, int index) {
        return anchor(direction,mirror,false,index);
    }

    public ChunkCoordinates anchor(ForgeDirection direction, boolean mirror, boolean inverted, int index) {
        if (index == 0) return new ChunkCoordinates(0,0,0);
        if (index == BELOW_CONTROLLER) return new ChunkCoordinates(0,bounds(direction,mirror,inverted).min(1),0);
        int corner = (index - 1) ^ (inverted ? 4 : 0); // Keep bottom and top pivots on their named levels.
        boolean far = (corner & 2) != 0;
        int[] abc = { ((corner & 1) != 0) ^ far ? right : left,
            corner < 4 ? bottom : top, far ? back : front };
        int[] xyz = new int[3];
        facing(direction, mirror, inverted).getWorldOffset(abc, xyz);
        return new ChunkCoordinates(xyz[0],xyz[1],xyz[2]);
    }

    public int width() { return right - left + 1; }
    public int height() { return bottom - top + 1; }
    public int depth() { return back - front + 1; }

    // ExtendedFacing is an axis permutation with signs. Opposite corners remain opposite in XYZ.
    public ProjectionBounds bounds(ForgeDirection direction, boolean mirror) {
        return bounds(direction,mirror,false);
    }

    public ProjectionBounds bounds(ForgeDirection direction, boolean mirror, boolean inverted) {
        ChunkCoordinates a = anchor(direction,mirror,inverted,1), b = anchor(direction,mirror,inverted,7);
        return new ProjectionBounds(a.posX,a.posY,a.posZ,b.posX,b.posY,b.posZ);
    }

    public static final class Preview {
        public final ChunkCoordinates[] offsets;
        public final int count;
        private Preview(int count) {
            this.count = count;
            offsets = new ChunkCoordinates[Math.min(4096,count)];
        }
        public boolean sampled() { return count > offsets.length; }
    }

    // Each index holds references to the unsampled local cells. Build only the axes the user visits.
    private final ChunkCoordinates[][] ordered = new ChunkCoordinates[3][];
    private ChunkCoordinates[] all;

    private static int lowerBound(ChunkCoordinates[] index, int axis, int value) {
        int lo = 0, hi = index.length;
        while (lo < hi) {
            int mid = (lo+hi) >>> 1;
            if (ProjectionBounds.component(index[mid],axis) < value) lo = mid+1;
            else hi = mid;
        }
        return lo;
    }

    /** Cut in world axes, relative to the controller, before applying the rendering budget. */
    public Preview preview(ForgeDirection direction, boolean mirror, int axis, int first, int last) {
        return preview(direction,mirror,false,axis,first,last);
    }

    public Preview preview(ForgeDirection direction, boolean mirror, boolean inverted, int axis, int first, int last) {
        ExtendedFacing transform = facing(direction,mirror,inverted);
        if (all == null) all = cells.toArray(new ChunkCoordinates[0]);
        ChunkCoordinates[] source = all;
        int from = 0, to = all.length;
        int[] abc = new int[3], xyz = new int[3];
        ProjectionBounds bounds = bounds(direction,mirror,inverted);
        if (first > bounds.min(axis) || last < bounds.max(axis)) {
            for (int i = 0; i < 3; i++) {
                abc[i] = 1;
                transform.getWorldOffset(abc,xyz);
                abc[i] = 0;
                if (xyz[axis] == 0) continue;
                final int local = i;
                if (ordered[i] == null) {
                    ordered[i] = all.clone();
                    Arrays.sort(ordered[i], Comparator.comparingInt(p -> ProjectionBounds.component(p,local)));
                }
                source = ordered[i];
                from = lowerBound(source,i,xyz[axis] > 0 ? first : -last);
                to = lowerBound(source,i,(xyz[axis] > 0 ? last : -first) + 1);
                break;
            }
        }
        Preview preview = new Preview(to-from);
        for (int i = 0; i < preview.offsets.length; i++) {
            ChunkCoordinates cell = source[from + (int)((long)i * preview.count / preview.offsets.length)];
            abc[0] = cell.posX;
            abc[1] = cell.posY;
            abc[2] = cell.posZ;
            transform.getWorldOffset(abc,xyz);
            preview.offsets[i] = new ChunkCoordinates(xyz[0],xyz[1],xyz[2]);
        }
        return preview;
    }
}
