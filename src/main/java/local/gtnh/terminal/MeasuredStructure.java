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
    // Only already measured, formed machines are candidates. No searches through blocks/chunks.
    private static final java.util.Map<net.minecraft.tileentity.TileEntity,MeasuredStructure> FORMED =
        new java.util.WeakHashMap<>();

    public static synchronized void record(Object controller,MeasuredStructure data) {
        if (!(controller instanceof net.minecraft.tileentity.TileEntity)) return;
        net.minecraft.tileentity.TileEntity tile=(net.minecraft.tileentity.TileEntity)controller;
        if (tile.getWorldObj()==null || tile.getWorldObj().isRemote) return;
        if (data==null) FORMED.remove(tile);
        else FORMED.put(tile,data);
    }

    static synchronized net.minecraft.tileentity.TileEntity surface(net.minecraft.world.World world,
            int x,int y,int z,int side) {
        net.minecraft.tileentity.TileEntity found=null;
        int axis=side<2?1:side<4?2:0;
        int hit=axis==0?x:axis==1?y:z;
        for (java.util.Map.Entry<net.minecraft.tileentity.TileEntity,MeasuredStructure> entry:FORMED.entrySet()) {
            net.minecraft.tileentity.TileEntity tile=entry.getKey();
            if (tile==null || tile.isInvalid() || tile.getWorldObj()!=world) continue;
            ProjectionBounds box=entry.getValue().bounds;
            if (x<box.min(0) || x>box.max(0) || y<box.min(1) || y>box.max(1)
                || z<box.min(2) || z>box.max(2) || hit!=((side&1)==0?box.min(axis):box.max(axis))) continue;
            if (!world.blockExists(tile.xCoord,tile.yCoord,tile.zCoord)
                || world.getTileEntity(tile.xCoord,tile.yCoord,tile.zCoord)!=tile) continue;
            if (found!=null) return null; // A shared wall needs an explicit controller.
            found=tile;
        }
        return found;
    }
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
