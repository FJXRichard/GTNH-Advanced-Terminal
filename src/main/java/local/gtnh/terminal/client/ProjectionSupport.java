package local.gtnh.terminal.client;

import local.gtnh.terminal.ProjectionShape;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/** Find a real, visible block face for exactly this pose. A pivot is not a permission to place in air. */
final class ProjectionSupport {
    private static final ForgeDirection[] NORMALS = {ForgeDirection.UP, ForgeDirection.NORTH,
        ForgeDirection.SOUTH, ForgeDirection.EAST, ForgeDirection.WEST, ForgeDirection.DOWN};
    final MovingObjectPosition hit;
    final int focus;

    ProjectionSupport(MovingObjectPosition hit, int focus) {
        this.hit = hit;
        this.focus = focus;
    }

    static ProjectionSupport find(World world, Vec3 eye, int reach, ProjectionShape shape, ForgeDirection facing,
            boolean mirror, boolean inverted, int focus, int x, int y, int z, ProjectionSupport previous) {
        // Keep an exact off-centre hit (pipes, slabs) if it still describes the same controller.
        if (previous != null) {
            MovingObjectPosition h = previous.hit;
            ForgeDirection normal = ForgeDirection.getOrientation(h.sideHit);
            ChunkCoordinates p = shape.anchor(facing, mirror, inverted, previous.focus);
            if (h.blockX + normal.offsetX == x + p.posX && h.blockY + normal.offsetY == y + p.posY
                && h.blockZ + normal.offsetZ == z + p.posZ && world.blockExists(h.blockX,h.blockY,h.blockZ)) {
                Vec3 inside = h.hitVec.addVector(-.001 * normal.offsetX, -.001 * normal.offsetY, -.001 * normal.offsetZ);
                if (eye.distanceTo(inside) <= reach + .05) {
                    MovingObjectPosition ray = world.rayTraceBlocks(eye, inside);
                    if (matches(ray, h.blockX,h.blockY,h.blockZ,normal)) return new ProjectionSupport(ray, previous.focus);
                }
            }
        }
        // The player can walk around a locked preview. Use another of the legal anchors
        // when the original support is hidden, without changing the visible rotation pivot.
        for (int i = -1; i < ProjectionShape.ANCHOR_COUNT; i++) {
            if (i == focus) continue;
            int index = i < 0 ? focus : i;
            ChunkCoordinates p = shape.anchor(facing, mirror, inverted, index);
            int a = x+p.posX, b = y+p.posY, c = z+p.posZ;
            if (eye.squareDistanceTo(a+.5,b+.5,c+.5) > (reach+1)*(reach+1)) continue;
            for (ForgeDirection n : NORMALS) {
                int sx = a-n.offsetX, sy = b-n.offsetY, sz = c-n.offsetZ;
                if (!world.blockExists(sx,sy,sz) || world.isAirBlock(sx,sy,sz)) continue;
                Vec3 point = Vec3.createVectorHelper(sx+.5+.499*n.offsetX,sy+.5+.499*n.offsetY,sz+.5+.499*n.offsetZ);
                MovingObjectPosition ray = world.rayTraceBlocks(eye, point);
                if (matches(ray,sx,sy,sz,n) && eye.distanceTo(ray.hitVec) <= reach)
                    return new ProjectionSupport(ray, index);
                // Try the centre too, for half-height faces.
                point = point.addVector(-.499*n.offsetX,-.499*n.offsetY,-.499*n.offsetZ);
                ray = world.rayTraceBlocks(eye, point);
                if (matches(ray,sx,sy,sz,n) && eye.distanceTo(ray.hitVec) <= reach)
                    return new ProjectionSupport(ray, index);
            }
        }
        return null;
    }

    private static boolean matches(MovingObjectPosition ray, int x, int y, int z, ForgeDirection normal) {
        return ray != null && ray.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
            && ray.blockX == x && ray.blockY == y && ray.blockZ == z && ray.sideHit == normal.ordinal();
    }
}
