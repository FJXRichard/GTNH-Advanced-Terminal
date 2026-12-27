package local.gtnh.terminal;

import java.util.LinkedHashSet;
import java.util.Set;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.World;

/** One private, bounded server-to-client update per completed scan. An empty list clears old marks. */
public final class ObstructionReport implements IMessage, IMessageHandler<ObstructionReport,IMessage> {
    static final int MAX = 64;
    public int dimension;
    public Mark[] marks;

    public static final class Mark {
        public final int x, y, z, block, meta;
        private Mark(int x,int y,int z,int block,int meta) {
            this.x=x; this.y=y; this.z=z; this.block=block; this.meta=meta;
        }

        public boolean present(World world) {
            return world.blockExists(x,y,z) && Block.getIdFromBlock(world.getBlock(x,y,z)) == block
                && world.getBlockMetadata(x,y,z) == meta;
        }
    }

    static final class Scan {
        private final Set<ChunkCoordinates> positions = new LinkedHashSet<>();

        void add(int x,int y,int z) { positions.add(new ChunkCoordinates(x,y,z)); }
        int count() { return positions.size(); }

        void report(EntityPlayerMP actor) {
            World world = actor.worldObj;
            ObstructionReport packet = new ObstructionReport();
            packet.dimension = actor.dimension;
            packet.marks = new Mark[Math.min(MAX,count())];
            int i = 0;
            for (ChunkCoordinates pos : positions) {
                if (i == MAX) break;
                int x = pos.posX, y = pos.posY, z = pos.posZ;
                if (!world.blockExists(x,y,z) || world.isAirBlock(x,y,z)) continue;
                packet.marks[i++] = new Mark(x,y,z,Block.getIdFromBlock(world.getBlock(x,y,z)),world.getBlockMetadata(x,y,z));
            }
            if (i != packet.marks.length) packet.marks = java.util.Arrays.copyOf(packet.marks,i);
            ProjectionPlacement.network.sendTo(packet,actor);
            if (i == 0) return;
            Mark first = packet.marks[0];
            if (i == 1) TerminalItem.say(actor,"blockedAt",first.x,first.y,first.z);
            else if (count() > MAX) TerminalItem.say(actor,"blockedLimit",first.x,first.y,first.z,count(),MAX);
            else TerminalItem.say(actor,"blockedMany",first.x,first.y,first.z,i);
        }
    }

    @Override public void toBytes(ByteBuf b) {
        b.writeInt(dimension).writeByte(marks.length);
        for (Mark m : marks) b.writeInt(m.x).writeInt(m.y).writeInt(m.z).writeInt(m.block).writeInt(m.meta);
    }

    @Override public void fromBytes(ByteBuf b) {
        dimension = b.readInt();
        int n = b.readUnsignedByte();
        if (n > MAX || b.readableBytes() != n*20) throw new IllegalArgumentException("Invalid obstruction list");
        marks = new Mark[n];
        for (int i=0;i<n;i++) marks[i] = new Mark(b.readInt(),b.readInt(),b.readInt(),b.readInt(),b.readInt());
    }

    @Override public IMessage onMessage(ObstructionReport result, MessageContext context) {
        AdvancedTerminal.gui.obstructionResult(result);
        return null;
    }
}
