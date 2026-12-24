package local.gtnh.terminal;

import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

/** Free placement is measured to the controller itself. A distant corner cannot extend reach. */
public enum AirPlacement {
    READY, TOO_FAR, OBSCURED, UNLOADED;

    public static AirPlacement check(World world, Vec3 eye, int reach, int x, int y, int z) {
        if (x < -30000000 || x >= 30000000 || z < -30000000 || z >= 30000000
            || y < 0 || y >= world.getHeight()) return UNLOADED;
        Vec3 center = Vec3.createVectorHelper(x+.5,y+.5,z+.5);
        if (eye.squareDistanceTo(center) > (double)reach*reach) return TOO_FAR;
        int ex = MathHelper.floor_double(eye.xCoord), ez = MathHelper.floor_double(eye.zCoord);
        if (!world.checkChunksExist(Math.min(x,ex),0,Math.min(z,ez),Math.max(x,ex),y,Math.max(z,ez)))
            return UNLOADED;
        return world.rayTraceBlocks(eye,center) == null ? READY : OBSCURED;
    }
}
