package local.gtnh.terminal;

import com.gtnewhorizon.structurelib.StructureLibAPI;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.common.blocks.ItemMachines;
import gregtech.common.tileentities.machines.multi.MTECleanroom;
import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

/** GT checks the roof outwards from its controller and the floor downwards.
 * Its native stack-size constructor only builds squares. All terminal paths share this layout. */
public final class Cleanroom {
    static final String CHANNEL = "gtnhterminal_room";
    static final int CASING = 2, FILTER = 11;
    public static final Cleanroom DEFAULT = new Cleanroom(5,5,5);
    public enum Axis {
        LENGTH(3,"roomLength"), WIDTH(3,"roomWidth"), HEIGHT(4,"roomHeight");
        public final int min;
        public final String label;
        Axis(int min,String label) { this.min = min; this.label = label; }
        public boolean valid(int n) { return n >= min && n <= 15; }
    }
    public final int length, width, height;

    public static boolean matches(ItemStack model) {
        if (model == null) return false;
        Object machine = ItemMachines.getMetaTileEntity(model);
        return machine != null && machine.getClass() == MTECleanroom.class;
    }

    private Cleanroom(int length, int width, int height) {
        this.length = length;
        this.width = width;
        this.height = height;
    }

    // One terminal-only channel keeps the three dimensions atomic and separate from tower height.
    public static Cleanroom read(ItemStack stack) {
        int value = Settings.channel(stack,CHANNEL);
        int l = value >>> 8, w = value >> 4 & 15, h = value & 15;
        return Axis.LENGTH.valid(l) && Axis.WIDTH.valid(w) && Axis.HEIGHT.valid(h)
            ? new Cleanroom(l,w,h) : DEFAULT;
    }

    int signature() { return length << 8 | width << 4 | height; }
    public int get(Axis axis) { return axis == Axis.LENGTH ? length : axis == Axis.WIDTH ? width : height; }
    public void set(ItemStack stack, Axis axis, int value) {
        if (!axis.valid(value)) return;
        Cleanroom next = new Cleanroom(axis == Axis.LENGTH ? value : length,
            axis == Axis.WIDTH ? value : width, axis == Axis.HEIGHT ? value : height);
        Settings.setChannel(stack,CHANNEL,next.signature());
    }
    public static void reset(ItemStack stack) { Settings.setChannel(stack,CHANNEL,0); }
    public int filters() { return (length-2)*(width-2)-1; }
    public int casings() { return length*width + (length+width-2)*2*(height-1); }

    interface Visitor { void visit(int a, int b, int c, boolean filter); }

    void visit(Visitor visitor) {
        // StructureLib local +B points down. An even span has one extra block on the positive side.
        for (int b=0;b<height;b++) for (int z=0;z<length;z++) for (int x=0;x<width;x++) {
            boolean edge = x==0 || z==0 || x==width-1 || z==length-1;
            if (!edge && b!=0 && b!=height-1) continue;
            int a=x-(width-1)/2, c=z-(length-1)/2;
            if (a!=0 || b!=0 || c!=0) visitor.visit(a,b,c,b==0 && !edge);
        }
    }

    void world(TileEntity tile, Visitor visitor) {
        ExtendedFacing facing = ProjectionShape.facing(((IGregTechTileEntity)tile).getFrontFacing(),false);
        int[] abc = new int[3], xyz = new int[3];
        visit((a,b,c,filter) -> {
            abc[0]=a; abc[1]=b; abc[2]=c;
            facing.getWorldOffset(abc,xyz);
            visitor.visit(tile.xCoord+xyz[0],tile.yCoord+xyz[1],tile.zCoord+xyz[2],filter);
        });
    }

    static Block block(boolean filter) { return filter ? GregTechAPI.sBlockCasings3 : GregTechAPI.sBlockReinforced; }
    static int meta(boolean filter) { return filter ? FILTER : CASING; }

    void hints(TileEntity tile) {
        World world = tile.getWorldObj();
        world(tile,(x,y,z,filter) -> {
            if (world.blockExists(x,y,z) && world.isAirBlock(x,y,z))
                StructureLibAPI.hintParticle(world,x,y,z,block(filter),meta(filter));
        });
    }
}
