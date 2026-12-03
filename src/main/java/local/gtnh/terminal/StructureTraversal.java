package local.gtnh.terminal;

import org.apache.logging.log4j.LogManager;

import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

public final class StructureTraversal {
    private static final ThreadLocal<StructureTraversal> ACTIVE = new ThreadLocal<>();
    private final IConstructable target;
    private final World world;
    private final Visitor visitor;
    private boolean visited;
    private boolean unloaded;

    public enum Result { COMPLETE, UNLOADED, UNSUPPORTED }

    private StructureTraversal(IConstructable target, World world, Visitor visitor) {
        this.target = target;
        this.world = world;
        this.visitor = visitor;
    }

    static Result scan(IConstructable target, World world, ItemStack trigger, Visitor visitor) {
        if (ACTIVE.get() != null) return Result.UNSUPPORTED;
        StructureTraversal traversal = new StructureTraversal(target, world, visitor);
        ACTIVE.set(traversal);
        try {
            target.construct(trigger, true);
            if (traversal.unloaded) return Result.UNLOADED;
            return traversal.visited ? Result.COMPLETE : Result.UNSUPPORTED;
        } catch (RuntimeException exception) {
            LogManager.getLogger(AdvancedTerminal.ID).warn("Could not read terminal structure", exception);
            return Result.UNSUPPORTED;
        } finally {
            ACTIVE.remove();
        }
    }

    public static boolean isScanning(Object machine, World world) {
        StructureTraversal traversal = ACTIVE.get();
        if (traversal == null || traversal.target != machine || traversal.world != world) return false;
        traversal.visited = true;
        return true;
    }

    @SuppressWarnings("unchecked")
    public static <T> boolean visit(T machine, IStructureElement<T> element, ItemStack trigger, int x, int y, int z) {
        StructureTraversal traversal = ACTIVE.get();
        if (!traversal.world.blockExists(x, y, z)) {
            traversal.unloaded = true;
            return false;
        }
        traversal.visitor.visit(machine, (IStructureElement<Object>) element, trigger, x, y, z);
        return true;
    }

    interface Visitor {
        void visit(Object machine, IStructureElement<Object> element, ItemStack trigger, int x, int y, int z);
    }
}
