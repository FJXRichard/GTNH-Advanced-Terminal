package local.gtnh.terminal;

import net.minecraft.util.ChunkCoordinates;

/** Inclusive block coordinates. Bounds may be relative to a controller or absolute in the world. */
public final class ProjectionBounds {
    private final int[] low, high;

    public ProjectionBounds(int x1, int y1, int z1, int x2, int y2, int z2) {
        low = new int[]{Math.min(x1,x2), Math.min(y1,y2), Math.min(z1,z2)};
        high = new int[]{Math.max(x1,x2), Math.max(y1,y2), Math.max(z1,z2)};
    }

    public int min(int axis) { return low[axis]; }
    public int max(int axis) { return high[axis]; }
    public int size(int axis) { return high[axis] - low[axis] + 1; }
    public int centerTwice(int axis) { return low[axis] + high[axis]; }

    public ProjectionBounds offset(int x, int y, int z) {
        return new ProjectionBounds(low[0]+x,low[1]+y,low[2]+z, high[0]+x,high[1]+y,high[2]+z);
    }

    public static int component(ChunkCoordinates p, int axis) {
        return axis == 0 ? p.posX : axis == 1 ? p.posY : p.posZ;
    }
}
