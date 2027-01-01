package local.gtnh.terminal;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.gtnewhorizon.structurelib.alignment.IAlignment;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import net.minecraft.util.ChunkCoordinates;
import com.gtnewhorizon.structurelib.structure.IItemSource;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.ForgeEventFactory;

/** Only the clicked support and orientation cross the wire. The server supplies all blocks and settings. */
public final class ProjectionPlacement implements IMessage, IMessageHandler<ProjectionPlacement, IMessage> {
    private static final Map<EntityPlayerMP, ProjectionPlacement> pending = new ConcurrentHashMap<>();
    static SimpleNetworkWrapper network;
    private static final int AIR = -1;
    private int x, y, z, side, facing, dimension, controller, tier;
    private float hitX, hitY, hitZ;
    private boolean build, mirror, inverted;
    private int focus;
    private int request, expectedX, expectedY, expectedZ;
    private boolean committed;

    static void register() {
        network = NetworkRegistry.INSTANCE.newSimpleChannel("gtterm_place");
        network.registerMessage(ProjectionPlacement.class, ProjectionPlacement.class, 0, Side.SERVER);
        network.registerMessage(Receipt.class, Receipt.class, 1, Side.CLIENT);
        network.registerMessage(ReferenceQuery.class, ReferenceQuery.class, 2, Side.SERVER);
        network.registerMessage(ReferenceQuery.Answer.class, ReferenceQuery.Answer.class, 3, Side.CLIENT);
        network.registerMessage(ObstructionReport.class, ObstructionReport.class, 4, Side.CLIENT);
        FMLCommonHandler.instance().bus().register(new ProjectionPlacement());
    }

    public static void send(ItemStack terminal, int dimension, MovingObjectPosition hit, ForgeDirection face, boolean build) {
        send(terminal, dimension, hit, face, build, 0, false);
    }

    public static void send(ItemStack terminal, int dimension, MovingObjectPosition hit, ForgeDirection face,
            boolean build, int focus, boolean mirror) {
        send(terminal, dimension, hit, face, build, focus, mirror, false, 0, 0, 0, 0);
    }

    public static void send(ItemStack terminal, int dimension, MovingObjectPosition hit, ForgeDirection face,
            boolean build, int focus, boolean mirror, boolean inverted, int request, int px, int py, int pz) {
        ProjectionPlacement p = new ProjectionPlacement();
        p.request = request;
        p.expectedX = px;
        p.expectedY = py;
        p.expectedZ = pz;
        p.focus = focus;
        p.mirror = mirror;
        p.inverted = inverted;
        if (hit == null) {
            p.x=px; p.y=py; p.z=pz;
            p.side=AIR;
            p.hitX=p.hitY=p.hitZ=.5f;
        } else {
            p.x = hit.blockX;
            p.y = hit.blockY;
            p.z = hit.blockZ;
            p.side = hit.sideHit;
            p.hitX = (float)(hit.hitVec.xCoord - p.x);
            p.hitY = (float)(hit.hitVec.yCoord - p.y);
            p.hitZ = (float)(hit.hitVec.zCoord - p.z);
        }
        p.facing = face.ordinal();
        p.dimension = dimension;
        p.controller = Settings.channel(terminal, ControllerProfile.CHANNEL);
        p.tier = layoutKey(terminal);
        p.build = build;
        network.sendToServer(p);
    }

    // A cleanroom has no tier. Use the existing layout check to veto stale dimension requests.
    private static int layoutKey(ItemStack terminal) {
        return Cleanroom.matches(ControllerProfile.selected(terminal)) ? -Cleanroom.read(terminal).signature()
            : Settings.channel(terminal,ControllerProfile.TIER);
    }

    @Override public void toBytes(ByteBuf buf) {
        buf.writeInt(x).writeInt(y).writeInt(z).writeByte(side).writeByte(facing)
            .writeFloat(hitX).writeFloat(hitY).writeFloat(hitZ)
            .writeInt(dimension).writeInt(controller).writeInt(tier).writeBoolean(build).writeByte(inverted ? focus | 0x80 : focus).writeBoolean(mirror);
        buf.writeInt(request).writeInt(expectedX).writeInt(expectedY).writeInt(expectedZ);
    }

    @Override public void fromBytes(ByteBuf buf) {
        x = buf.readInt();
        y = buf.readInt();
        z = buf.readInt();
        side = buf.readByte();
        facing = buf.readByte();
        hitX = buf.readFloat();
        hitY = buf.readFloat();
        hitZ = buf.readFloat();
        dimension = buf.readInt();
        controller = buf.readInt();
        tier = buf.readInt();
        build = buf.readBoolean();
        // Older servers reject negative pivot IDs instead of silently building upright.
        int pivot = buf.readUnsignedByte();
        inverted = (pivot & 0x80) != 0;
        focus = pivot & 0x7f;
        mirror = buf.readBoolean();
        request = buf.readInt();
        expectedX = buf.readInt();
        expectedY = buf.readInt();
        expectedZ = buf.readInt();
    }

    /** The receipt is about the controller. Shell construction may still be incomplete. */
    public static final class Receipt implements IMessage, IMessageHandler<Receipt, IMessage> {
        private int request;
        private boolean placed;
        public Receipt() {}
        Receipt(int request, boolean placed) { this.request = request; this.placed = placed; }
        @Override public void toBytes(ByteBuf buf) { buf.writeInt(request).writeBoolean(placed); }
        @Override public void fromBytes(ByteBuf buf) { request = buf.readInt(); placed = buf.readBoolean(); }
        @Override public IMessage onMessage(Receipt reply, MessageContext context) {
            AdvancedTerminal.gui.placementResult(reply.request, reply.placed);
            return null;
        }
    }

    @Override public IMessage onMessage(ProjectionPlacement message, MessageContext context) {
        if (pending.putIfAbsent(context.getServerHandler().playerEntity, message) != null && message.request != 0)
            return new Receipt(message.request, false);
        return null;
    }

    static void clear() { pending.clear(); ReferenceQuery.pending.clear(); }

    @SubscribeEvent public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        pending.remove(event.player);
        ReferenceQuery.pending.remove(event.player);
    }

    @SubscribeEvent public void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !(event.player instanceof EntityPlayerMP)) return;
        EntityPlayerMP player = (EntityPlayerMP)event.player;
        ReferenceQuery.tick(player);
        ProjectionPlacement request = pending.remove(player);
        if (request == null) return;
        try {
            request.place(player);
        } catch (RuntimeException failure) {
            org.apache.logging.log4j.LogManager.getLogger(AdvancedTerminal.ID).warn("Projection placement failed", failure);
            TerminalItem.say(player, request.committed ? "projectShellFailed" : "projectFailed");
        } finally {
            if (request.request != 0) network.sendTo(new Receipt(request.request, request.committed), player);
        }
    }

    private static boolean validHit(float offset) {
        return offset >= -.001f && offset <= 1.001f;
    }

    private void place(EntityPlayerMP player) {
        ItemStack held = player.getHeldItem();
        World world = player.worldObj;
        if (player instanceof FakePlayer || !player.isEntityAlive() || player.openContainer != player.inventoryContainer
            || held == null || held.getItem() != AdvancedTerminal.ITEM || dimension != player.dimension
            || controller != Settings.channel(held, ControllerProfile.CHANNEL)
            || tier != layoutKey(held)
            || !validHit(hitX) || !validHit(hitY) || !validHit(hitZ)
            || focus < 0 || focus >= ProjectionShape.ANCHOR_COUNT || facing < 0 || facing > 5 || side < AIR || side > 5) return;
        ItemStack model = ControllerProfile.selected(held);
        if (model == null) return;
        Settings settings = new Settings(held);
        if (build && (settings.dismantle || settings.replaceBlocks)) {
            TerminalItem.say(player, "projectMode");
            return;
        }
        ForgeDirection face = ForgeDirection.getOrientation(facing);
        if (inverted && (face.offsetY != 0 || Cleanroom.matches(model))) {
            TerminalItem.say(player, "invertDenied");
            return;
        }
        boolean air = side == AIR;
        int reach = AdvancedTerminal.projectionReach;
        Vec3 eye = Vec3.createVectorHelper(player.posX, player.posY + player.getEyeHeight(), player.posZ);
        ForgeDirection normal;
        ChunkCoordinates anchor;
        if (air) {
            if (request <= 0 || focus != 0 || x != expectedX || y != expectedY || z != expectedZ) return;
            AirPlacement result = AirPlacement.check(world,eye,reach,x,y,z);
            if (result != AirPlacement.READY) {
                TerminalItem.say(player,result == AirPlacement.TOO_FAR ? "airTooFar"
                    : result == AirPlacement.OBSCURED ? "airObscured" : "controllerUnloaded",reach);
                return;
            }
            // Pass a real side to Forge, ItemBlock and the permission hooks even without a support block.
            normal = ForgeDirection.UP;
            side = normal.ordinal();
            hitX=hitY=hitZ=.5f;
            anchor = new ChunkCoordinates(x,y,z);
        } else {
            normal = ForgeDirection.getOrientation(side);
            anchor = new ChunkCoordinates(x + normal.offsetX,y + normal.offsetY,z + normal.offsetZ);
            Vec3 point = Vec3.createVectorHelper(x + (double)hitX - .001 * normal.offsetX,
                y + (double)hitY - .001 * normal.offsetY, z + (double)hitZ - .001 * normal.offsetZ);
            if (eye.distanceTo(point) > reach + .05 || !world.blockExists(x,y,z)) {
                TerminalItem.say(player, "projectBlocked");
                return;
            }
            MovingObjectPosition ray = world.rayTraceBlocks(eye, point);
            if (ray == null || ray.blockX != x || ray.blockY != y || ray.blockZ != z || ray.sideHit != side) {
                TerminalItem.say(player, "denied");
                return;
            }
        }
        ChunkCoordinates offset = new ChunkCoordinates(0,0,0);
        if (focus != 0) {
            ProjectionShape shape = ProjectionShape.read(held);
            if (shape == null) {
                TerminalItem.say(player, "projectUnsupported");
                return;
            }
            offset = shape.anchor(face, mirror, inverted, focus);
        }
        int px = anchor.posX - offset.posX, py = anchor.posY - offset.posY, pz = anchor.posZ - offset.posZ;
        if (Cleanroom.matches(model) && (face.offsetY != 0 || mirror || py-Cleanroom.read(held).height+1 < 0 || py >= world.getHeight())) {
            TerminalItem.say(player, mirror ? "mirrorDenied" : "projectBlocked");
            return;
        }
        // Reject a stale preview even if another pivot is still reachable.
        if (request != 0 && (px != expectedX || py != expectedY || pz != expectedZ)) {
            TerminalItem.say(player, "projectChanged");
            return;
        }
        if (!world.blockExists(px,py,pz)
            || !world.isAirBlock(px,py,pz) || world.getTileEntity(px,py,pz) != null
            || !world.canPlaceEntityOnSide(GregTechAPI.sBlockMachines,px,py,pz,false,side,null,model)) {
            TerminalItem.say(player, "projectBlocked");
            return;
        }
        if (!world.canMineBlock(player,px,py,pz) || !player.canPlayerEdit(px,py,pz,side,model)) {
            TerminalItem.say(player, "denied");
            return;
        }
        if (ConstructionJobs.cancel(player)) return;
        boolean creative = player.capabilities.isCreativeMode;
        MeMaterials me = !creative && settings.useAE ? MeMaterials.resolve(held,world,player,MeMaterials.Access.TAKE) : null;
        if (!creative && settings.useAE && me == null) return;
        IItemSource inventory = TerminalItem.materials(player, me);
        ItemStack actual = model.copy();
        if (!creative) {
            Map<ItemStack,Integer> available = inventory.take(model::isItemEqual, true, 1);
            if (available.isEmpty()) {
                TerminalItem.say(player, "projectMissing", MaterialBill.name(model));
                return;
            }
            actual = available.keySet().iterator().next().copy();
            actual.stackSize = 1;
        }
        BlockSnapshot before = BlockSnapshot.getBlockSnapshot(world,px,py,pz);
        TileEntity tile;
        IConstructable target;
        try {
            if (!((ItemBlock)actual.getItem()).placeBlockAt(actual.copy(),player,world,px,py,pz,side,hitX,hitY,hitZ,
                    actual.getItemDamage())) return;
            tile = world.getTileEntity(px,py,pz);
            if (!(tile instanceof IGregTechTileEntity)) return;
            IGregTechTileEntity gt = (IGregTechTileEntity) tile;
            gt.setFrontFacing(face);
            target = TerminalItem.targetAt(tile);
            if (target instanceof IAlignment) {
                IAlignment alignment = (IAlignment)target;
                com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing desired =
                    ProjectionShape.facing(face,mirror,inverted);
                if (alignment.getExtendedFacing() != desired) alignment.checkedSetExtendedFacing(desired);
                if (alignment.getExtendedFacing() != desired) {
                    TerminalItem.say(player,inverted ? "invertDenied" : mirror ? "mirrorDenied" : "faceDenied");
                    return;
                }
            } else if (mirror || inverted) {
                TerminalItem.say(player,inverted ? "invertDenied" : "mirrorDenied");
                return;
            }
            if (target == null || gt.getFrontFacing() != face || gt.getMetaTileID() != model.getItemDamage()
                || ForgeEventFactory.onPlayerBlockPlace(player,before,normal).isCanceled()
                || world.getTileEntity(px,py,pz) != tile) return;
            if (!creative && !inventory.takeOne(actual, false)) return;
            committed = true;
        } finally {
            if (!committed) {
                boolean restoring = world.restoringBlockSnapshots;
                world.restoringBlockSnapshots = true;
                try { before.restore(true, false); }
                finally { world.restoringBlockSnapshots = restoring; }
                TerminalItem.say(player, "projectFailed");
            }
            world.markBlockForUpdate(px,py,pz);
            if (!creative) TerminalItem.syncConstructionInventory(player);
        }
        if (build) TerminalItem.build(player, held, tile, target, settings.trigger(held,target), settings, side, me, true, anchor);
    }
}
