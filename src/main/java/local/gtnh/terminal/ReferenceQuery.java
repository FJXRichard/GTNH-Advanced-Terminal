package local.gtnh.terminal;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

/** One aimed controller, one read-only reply. No client-supplied bounds are used by placement. */
public final class ReferenceQuery implements IMessage, IMessageHandler<ReferenceQuery,IMessage> {
    static final Map<EntityPlayerMP,ReferenceQuery> pending = new ConcurrentHashMap<>();
    private int id, dimension, x, y, z, side;
    private float hx, hy, hz;
    private boolean surface;

    public static void send(int id, int dimension, MovingObjectPosition hit, boolean surface) {
        ReferenceQuery q = new ReferenceQuery();
        q.id = id;
        q.surface = surface;
        q.dimension = dimension;
        q.x = hit.blockX; q.y = hit.blockY; q.z = hit.blockZ; q.side = hit.sideHit;
        q.hx = (float)(hit.hitVec.xCoord-q.x);
        q.hy = (float)(hit.hitVec.yCoord-q.y);
        q.hz = (float)(hit.hitVec.zCoord-q.z);
        ProjectionPlacement.network.sendToServer(q);
    }

    @Override public void toBytes(ByteBuf b) {
        b.writeInt(id).writeInt(dimension).writeInt(x).writeInt(y).writeInt(z).writeByte(side)
            .writeFloat(hx).writeFloat(hy).writeFloat(hz).writeBoolean(surface);
    }

    @Override public void fromBytes(ByteBuf b) {
        id = b.readInt(); dimension = b.readInt(); x = b.readInt(); y = b.readInt(); z = b.readInt();
        side = b.readByte(); hx = b.readFloat(); hy = b.readFloat(); hz = b.readFloat(); surface = b.readBoolean();
    }

    @Override public IMessage onMessage(ReferenceQuery q, MessageContext context) {
        pending.put(context.getServerHandler().playerEntity,q);
        return null;
    }

    static void tick(EntityPlayerMP player) {
        ReferenceQuery q = pending.remove(player);
        if (q == null) return;
        Answer reply = new Answer();
        reply.id = q.id;
        try {
            q.measure(player,reply);
        } catch (RuntimeException unsupported) {
            reply.bounds = null;
        }
        ProjectionPlacement.network.sendTo(reply,player);
    }

    private void measure(EntityPlayerMP player, Answer result) {
        ItemStack held = player.getHeldItem();
        World world = player.worldObj;
        if (player instanceof FakePlayer || !player.isEntityAlive() || player.openContainer != player.inventoryContainer
            || held == null || held.getItem() != AdvancedTerminal.ITEM || player.dimension != dimension
            || side < 0 || side >= 6 || !(hx >= 0 && hx <= 1 && hy >= 0 && hy <= 1 && hz >= 0 && hz <= 1)) return;
        ForgeDirection n = ForgeDirection.getOrientation(side);
        Vec3 eye = Vec3.createVectorHelper(player.posX,player.posY+player.getEyeHeight(),player.posZ);
        Vec3 end = Vec3.createVectorHelper(x+(double)hx-.001*n.offsetX,y+(double)hy-.001*n.offsetY,z+(double)hz-.001*n.offsetZ);
        if (eye.distanceTo(end) > AdvancedTerminal.projectionReach+.05 || !world.blockExists(x,y,z)
            || !world.checkChunksExist((int)Math.floor(Math.min(eye.xCoord,x)),y,(int)Math.floor(Math.min(eye.zCoord,z)),
                (int)Math.floor(Math.max(eye.xCoord,x)),y,(int)Math.floor(Math.max(eye.zCoord,z)))
            || !world.canMineBlock(player,x,y,z) || !player.canPlayerEdit(x,y,z,side,held)) return;
        MovingObjectPosition hit = world.rayTraceBlocks(eye,end);
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
            || hit.blockX != x || hit.blockY != y || hit.blockZ != z || hit.sideHit != side) return;
        TileEntity tile = world.getTileEntity(x,y,z);
        if (surface && (!(tile instanceof IGregTechTileEntity) ||
            !(((IGregTechTileEntity)tile).getMetaTileEntity() instanceof MTEEnhancedMultiBlockBase))) {
            tile=MeasuredStructure.surface(world,x,y,z,side);
        }
        if (!(tile instanceof IGregTechTileEntity) || tile.isInvalid()
            || !world.canMineBlock(player,tile.xCoord,tile.yCoord,tile.zCoord)
            || !player.canPlayerEdit(tile.xCoord,tile.yCoord,tile.zCoord,side,held)) return;
        IGregTechTileEntity gt = (IGregTechTileEntity)tile;
        Object machine = gt.getMetaTileEntity();
        if (!(machine instanceof MTEEnhancedMultiBlockBase) || !(machine instanceof MeasuredStructure.Source)) return;
        MTEEnhancedMultiBlockBase<?> multi = (MTEEnhancedMultiBlockBase<?>)machine;
        MeasuredStructure saved = ((MeasuredStructure.Source)machine).terminalMeasurement();
        if (saved == null || !multi.mMachine || multi.mStructureChanged || multi.getExtendedFacing() != saved.facing) return;
        ProjectionBounds b = saved.bounds;
        int[] at = {x,y,z};
        for (int a=0;a<3;a++) if (b.min(a)>at[a] || b.max(a)<at[a] || b.size(a)>1024 || b.size(a)<=0) return;
        if (!world.checkChunksExist(b.min(0),b.min(1),b.min(2),b.max(0),b.max(1),b.max(2))) return;
        result.cx=tile.xCoord; result.cy=tile.yCoord; result.cz=tile.zCoord;
        result.model = gt.getMetaTileID();
        result.face = gt.getFrontFacing();
        result.mirror = multi.getFlip().isHorizontallyFlipped();
        result.bounds = b;
    }

    public static final class Answer implements IMessage, IMessageHandler<Answer,IMessage> {
        public int id, model, cx,cy,cz;
        public ProjectionBounds bounds;
        public ForgeDirection face;
        public boolean mirror;

        @Override public void toBytes(ByteBuf b) {
            b.writeInt(id).writeBoolean(bounds != null);
            if (bounds == null) return;
            b.writeInt(cx).writeInt(cy).writeInt(cz).writeInt(model).writeByte(face.ordinal()).writeBoolean(mirror);
            for (int a=0;a<3;a++) b.writeInt(bounds.min(a));
            for (int a=0;a<3;a++) b.writeInt(bounds.max(a));
        }
        @Override public void fromBytes(ByteBuf b) {
            id = b.readInt();
            if (!b.readBoolean()) return;
            cx=b.readInt(); cy=b.readInt(); cz=b.readInt();
            model = b.readInt();
            face = ForgeDirection.getOrientation(b.readByte());
            mirror = b.readBoolean();
            bounds = new ProjectionBounds(b.readInt(),b.readInt(),b.readInt(),b.readInt(),b.readInt(),b.readInt());
        }
        @Override public IMessage onMessage(Answer reply, MessageContext context) {
            AdvancedTerminal.gui.referenceResult(reply);
            return null;
        }
    }
}
