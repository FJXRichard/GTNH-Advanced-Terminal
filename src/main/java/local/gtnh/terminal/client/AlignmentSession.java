package local.gtnh.terminal.client;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import local.gtnh.terminal.AlignmentPlan;
import local.gtnh.terminal.AlignmentPlan.Rule;
import local.gtnh.terminal.ProjectionBounds;
import local.gtnh.terminal.ReferenceQuery;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/** The active projection owns this transient editor. Only picking a GT controller sends a packet. */
final class AlignmentSession {
    private final WorldProjection view;
    private final Minecraft mc = Minecraft.getMinecraft();
    AlignmentPlan plan;
    private AlignmentPlan previous;
    private Selection selected, prior;
    private WorldProjection.Pose before, undo;
    private Selection undoSelection;
    private AlignmentPlan undoPlan;
    private Point first, pending;
    private int pick, request, timeout, hitSide;
    private boolean dirty, resumeDraft;
    String hint;
    private int validityTicks;

    private static final class Point {
        final ChunkCoordinates at;
        final Block block;
        final int meta;
        final TileEntity tile;
        Point(World world, MovingObjectPosition hit) {
            this(world,hit.blockX,hit.blockY,hit.blockZ);
        }
        Point(World world,int x,int y,int z) {
            at = new ChunkCoordinates(x,y,z);
            block = world.getBlock(x,y,z);
            meta = world.getBlockMetadata(x,y,z);
            tile = world.getTileEntity(x,y,z);
        }
        boolean valid(World world) {
            int x = at.posX, y = at.posY, z = at.posZ;
            return world.blockExists(x,y,z) && world.getBlock(x,y,z) == block && !world.isAirBlock(x,y,z)
                && world.getBlockMetadata(x,y,z) == meta && (tile == null || !tile.isInvalid() && world.getTileEntity(x,y,z) == tile);
        }
    }

    private static final class Selection {
        final Point a, b;
        final String label;
        final ForgeDirection face;
        final int id;
        boolean mirror;
        Selection(Point a, Point b, String label, ForgeDirection face, int id) {
            this.a = a; this.b = b; this.label = label; this.face = face; this.id = id;
        }
        boolean valid(World world) {
            if (!a.valid(world) || b != null && !b.valid(world)) return false;
            if (face == null) return true;
            if (!(a.tile instanceof IGregTechTileEntity)) return false;
            IGregTechTileEntity gt = (IGregTechTileEntity)a.tile;
            return gt.getMetaTileID() == id && gt.getFrontFacing() == face;
        }
    }

    /** A reference survives closing the UI. It never confers placement rights or moves a new projection. */
    static final class Reference {
        final World world;
        final Selection selection;
        final AlignmentPlan settings;

        Reference(World world, Selection selection, AlignmentPlan plan) {
            this.world = world;
            this.selection = selection;
            settings = new AlignmentPlan(plan);
        }

        boolean valid() { return usable(world,selection,settings); }
    }

    private static boolean usable(World world, Selection selection, AlignmentPlan plan) {
        ProjectionBounds b = plan.reference;
        return selection != null && selection.valid(world)
            && world.checkChunksExist(b.min(0),b.min(1),b.min(2),b.max(0),b.max(1),b.max(2));
    }

    private void remember() {
        view.remembered = plan != null && usable(mc.theWorld,selected,plan)
            ? new Reference(mc.theWorld,selected,plan) : null;
    }

    String rememberedLabel() {
        return view.remembered == null ? null : view.remembered.selection.label;
    }

    AlignmentSession(WorldProjection view) { this.view = view; }
    boolean editing() { return before != null; }
    boolean picking() { return pick != 0; }
    boolean undoable() { return dirty || undo != null; }
    boolean mirrored() { return selected != null && selected.mirror; }
    String label() { return selected == null ? tr("align") : selected.label; }
    private ProjectionBounds shape() { return view.layers().bounds(); }
    private static String tr(String key) { return WorldProjection.tr(key); }

    void enter() {
        before = view.snapshot();
        previous = plan;
        prior = selected;
        dirty = false;
        Reference saved = view.remembered;
        if (saved != null && (saved.world != mc.theWorld || !saved.valid())) {
            saved = view.remembered = null;
            hint = tr("alignLost");
        }
        if (saved != null && (resumeDraft || plan == null)) {
            selected = saved.selection;
            plan = new AlignmentPlan(saved.settings);
            preview();
        } else if (plan != null) plan = new AlignmentPlan(plan);
        resumeDraft = false;
    }

    private void done() {
        before = null;
        previous = null;
        prior = null;
        hint = null;
        dirty = false;
        stopPicking();
    }

    void cancel() {
        if (!editing()) return;
        if (dirty && plan != null) {
            remember();
            resumeDraft = true;
        }
        restorePrevious();
    }

    private void restorePrevious() {
        plan = previous;
        selected = prior;
        view.restore(before);
        done();
    }

    void forget() {
        if (editing()) restorePrevious();
        view.remembered = null;
        selected = undoSelection = null;
        plan = undoPlan = null;
        undo = null;
        resumeDraft = false;
    }

    void apply() {
        if (plan == null || !valid()) return;
        preview();
        undo = before;
        undoPlan = previous;
        undoSelection = prior;
        remember();
        done();
        view.notice("alignApplied");
    }

    void undo() {
        if (dirty) { restorePrevious(); remember(); return; }
        if (undo == null) return;
        plan = undoPlan;
        selected = undoSelection;
        view.restore(undo);
        undo = null; undoPlan = null; undoSelection = null;
        remember();
        done();
    }

    void choose(int type) {
        pick = type;
        first = null;
        hint = null;
        mc.displayGuiScreen(null);
    }

    private void stopPicking() {
        pick = request = timeout = 0;
        first = pending = null;
    }

    ProjectionScreen returnScreen() {
        stopPicking();
        return new ProjectionScreen(view,true);
    }

    String pickLabel() {
        if (request != 0) return tr("alignReading");
        return tr("alignPick" + pick);
    }

    private MovingObjectPosition aim() {
        MovingObjectPosition hit = mc.thePlayer.rayTrace(view.reach(),1f);
        return hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
            && mc.theWorld.blockExists(hit.blockX,hit.blockY,hit.blockZ) ? hit : null;
    }

    void click(int button) {
        if (button == 0) { mc.displayGuiScreen(returnScreen()); return; }
        if (button != 1 || request != 0) return;
        MovingObjectPosition hit = aim();
        if (hit == null) { hint = tr("projectAim"); return; }
        Point p = new Point(mc.theWorld,hit);
        if (pick == 6) {
            view.heightEditor.floor(hit.blockY);
            mc.displayGuiScreen(returnScreen());
            return;
        }
        if (pick == 1 || pick==5 || pick==7) {
            hitSide=hit.sideHit;
            if (pick==1 && !(p.tile instanceof IGregTechTileEntity)) { fail("alignManual"); return; }
            pending = p;
            request = view.nextId();
            timeout = 100;
            ReferenceQuery.send(request,mc.thePlayer.dimension,hit,pick!=1);
            return;
        }
        if (pick == 3) { first = p; pick = 4; hint = null; return; }
        Point a = first == null ? p : first;
        if (!a.valid(mc.theWorld)) { fail("alignLost"); return; }
        selected = new Selection(a,p,tr(first == null ? "alignBlock" : "alignBox"),null,0);
        select(new AlignmentPlan(new ProjectionBounds(a.at.posX,a.at.posY,a.at.posZ,p.at.posX,p.at.posY,p.at.posZ),null,null));
    }

    private void fail(String key) {
        hint = tr(key);
        if (pick==7 && view.heightEditor!=null) view.heightEditor.reference(null);
        mc.displayGuiScreen(returnScreen());
    }

    void tick(ReferenceQuery.Answer result) {
        if (request != 0) {
            if (result != null && result.id == request) {
                if (result.bounds == null || !pending.valid(mc.theWorld)) { fail("alignManual"); return; }
                if (!mc.theWorld.blockExists(result.cx,result.cy,result.cz)) { fail("alignLost"); return; }
                Point controller = new Point(mc.theWorld,result.cx,result.cy,result.cz);
                String label = new ItemStack(GregTechAPI.sBlockMachines,1,result.model).getDisplayName();
                Selection next = new Selection(controller,pick==5 ? pending:null,label,result.face,result.model);
                next.mirror = result.mirror;
                if (!next.valid(mc.theWorld)) { fail("alignLost"); return; }
                if (pick==7) {
                    view.heightEditor.reference(result.bounds);
                    mc.displayGuiScreen(returnScreen());
                    return;
                }
                selected = next;
                select(new AlignmentPlan(result.bounds,controller.at,result.face));
            } else if (--timeout <= 0) fail("alignManual");
        }
        if (plan != null && --validityTicks <= 0) {
            validityTicks = 10;
            valid();
        }
    }

    private boolean valid() {
        if (usable(mc.theWorld,selected,plan)) return true;
        if (view.remembered != null && view.remembered.selection == selected) view.remembered = null;
        if (dirty && before != null) view.restore(before);
        if (prior == selected) { prior = null; previous = null; }
        selected = null; plan = null; dirty = false;
        hint = tr("alignLost");
        view.notice("alignLost");
        return false;
    }

    private void select(AlignmentPlan next) {
        if (plan != null) { next.gap = plan.gap; next.radius = plan.radius; next.snap = plan.snap; }
        plan = next;
        plan.recommend(shape().offset(view.coordinate(0),view.coordinate(1),view.coordinate(2)),view.face());
        if (pick==5) {
            plan.side=hitSide<2 ? hitSide+2 : hitSide<4 ? hitSide+2 : hitSide-4;
            plan.rules[1]=Rule.LOW;
        }
        preview();
        mc.displayGuiScreen(returnScreen());
    }

    int target(int a) { return plan.target(a,shape(),view.face()); }

    void preview() {
        if (plan == null) return;
        hint = null;
        dirty = true;
        view.position(target(0),target(1),target(2));
    }

    int[] deviation() {
        if (plan == null || !valid()) return null;
        return new int[]{view.coordinate(0)-target(0),view.coordinate(1)-target(1),view.coordinate(2)-target(2)};
    }

    void rotated(int[] delta) {
        if (editing()) preview();
        else {
            view.position(target(0)+delta[0],target(1)+delta[1],target(2)+delta[2]);
            view.notice("alignRotated");
        }
    }

    void nudge(ForgeDirection direction, boolean bypass) {
        int a = direction.offsetX != 0 ? 0 : direction.offsetY != 0 ? 1 : 2;
        int step = direction.offsetX + direction.offsetY + direction.offsetZ;
        int old = view.coordinate(a), value = old+step;
        String attachment = null;
        if (!bypass && plan != null && plan.snap && plan.radius > 0 && valid()) {
            if (a == plan.axis()) {
                int distance = (target(a)-old)*step;
                if (distance > 0 && distance <= plan.radius+1) {
                    value = target(a);
                    attachment = tr("alignGap") + " " + plan.gap;
                }
            } else {
                Rule r = plan.nearest(a,old,step,shape(),view.face());
                if (r != null) {
                    value = plan.aligned(a,r,shape(),view.face());
                    attachment = "XYZ".charAt(a) + " " + ruleLabel(a,r);
                }
            }
        }
        view.position(a==0 ? value : view.coordinate(0),a==1 ? value : view.coordinate(1),a==2 ? value : view.coordinate(2));
        if (attachment != null) view.feedback(tr("alignSnapped") + " " + attachment);
    }

    String ruleLabel(int axis, Rule r) {
        switch (r) {
            case LOW: return tr("alignEdge"+(axis*2));
            case HIGH: return tr("alignEdge"+(axis*2+1));
            case CONTROLLER: return tr("alignCore");
            case FRONT: return tr("alignFront");
            default: return tr("alignCenter") + (!plan.odd(axis,shape()) ? "" : r == Rule.CENTER ? " -" : " +");
        }
    }

    void outline(Tessellator mesh, int x, int y, int z) {
        if (!editing()) return;
        if (picking()) {
            MovingObjectPosition h = aim();
            mesh.setColorRGBA_I(0xffdf83,255);
            if (h != null) frame(mesh,h.blockX-x,h.blockY-y,h.blockZ-z,1,1,1);
            if (first != null) frame(mesh,first.at.posX-x,first.at.posY-y,first.at.posZ-z,1,1,1);
        } else if (plan != null) {
            mesh.setColorRGBA_I(0xffdc78,235);
            ProjectionBounds b = plan.reference;
            frame(mesh,b.min(0)-x,b.min(1)-y,b.min(2)-z,b.size(0),b.size(1),b.size(2));
            mesh.setColorRGBA_I(0xf5f5f5,200);
            b = shape();
            frame(mesh,b.min(0),b.min(1),b.min(2),b.size(0),b.size(1),b.size(2));
        }
    }

    private static void frame(Tessellator m, double x, double y, double z, int w, int h, int d) {
        x-=.015; y-=.015; z-=.015;
        double u=w+.03, v=h+.03, t=d+.03;
        for (int i=0;i<4;i++) {
            int a=i&1, b=i>>1;
            m.addVertex(x,y+a*v,z+b*t); m.addVertex(x+u,y+a*v,z+b*t);
            m.addVertex(x+a*u,y,z+b*t); m.addVertex(x+a*u,y+v,z+b*t);
            m.addVertex(x+a*u,y+b*v,z); m.addVertex(x+a*u,y+b*v,z+t);
        }
    }
}
