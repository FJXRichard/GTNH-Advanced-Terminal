package local.gtnh.terminal;

import java.lang.reflect.Field;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;

/**
 * GT 2.9.3 already measures successful pieces in world coordinates. Keep those six integers
 * before its center walker discards them. Never run checkMachine or construct on a user's machine.
 */
public final class MeasuredStructure {
    public interface Source {
        MeasuredStructure terminalMeasurement();
    }

    private static final Field[] FIELDS = fields();
    public final ProjectionBounds bounds;
    final ExtendedFacing facing;

    private MeasuredStructure(ProjectionBounds bounds, ExtendedFacing facing) {
        this.bounds = bounds;
        this.facing = facing;
    }

    private static Field[] fields() {
        try {
            Field walker = MTEEnhancedMultiBlockBase.class.getDeclaredField("centerWalker");
            Field size = walker.getType().getDeclaredField("size");
            Class<?> c = size.getType();
            Field[] result = {walker,size,c.getDeclaredField("minX"),c.getDeclaredField("minY"),
                c.getDeclaredField("minZ"),c.getDeclaredField("maxX"),c.getDeclaredField("maxY"),c.getDeclaredField("maxZ")};
            for (Field f : result) f.setAccessible(true);
            return result;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            return null;
        }
    }

    public static MeasuredStructure read(Object controller) {
        if (FIELDS == null) return null;
        try {
            MTEEnhancedMultiBlockBase<?> machine = (MTEEnhancedMultiBlockBase<?>)controller;
            if (!machine.mMachine) return null;
            Object size = FIELDS[1].get(FIELDS[0].get(machine));
            if (size == null) return null;
            ProjectionBounds box = new ProjectionBounds(FIELDS[2].getInt(size), FIELDS[3].getInt(size),
                FIELDS[4].getInt(size), FIELDS[5].getInt(size), FIELDS[6].getInt(size), FIELDS[7].getInt(size));
            return new MeasuredStructure(box,machine.getExtendedFacing());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            return null;
        }
    }
}
