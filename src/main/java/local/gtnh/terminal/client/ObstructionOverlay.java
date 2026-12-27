package local.gtnh.terminal.client;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import local.gtnh.terminal.ObstructionReport;
import local.gtnh.terminal.ObstructionReport.Mark;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import org.lwjgl.opengl.GL11;

/** Remains visible after placement closes the projection, even behind a machine wall. */
public final class ObstructionOverlay {
    private static final AtomicReference<ObstructionReport> incoming = new AtomicReference<>();
    private static final List<Mark> marks = new ArrayList<>();
    private static World world;
    private static final int DURATION = 15 * 20;
    private static int ticks;

    static void register() {
        ObstructionOverlay overlay = new ObstructionOverlay();
        FMLCommonHandler.instance().bus().register(overlay);
        MinecraftForge.EVENT_BUS.register(overlay);
    }

    static void receive(ObstructionReport result) { incoming.set(result); }

    static void clear() {
        incoming.set(null);
        reset();
    }

    private static void reset() {
        world = null;
        marks.clear();
        ticks = 0;
    }

    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        ObstructionReport update = incoming.getAndSet(null);
        if (mc.theWorld == null || mc.thePlayer == null || !mc.thePlayer.isEntityAlive()) {
            if (world != null) reset();
            return;
        }
        if (world != mc.theWorld && world != null) reset();
        if (update != null && update.dimension == mc.thePlayer.dimension) {
            reset();
            if (update.marks.length != 0) {
                world = mc.theWorld;
                ticks = DURATION;
                for (Mark m : update.marks) if (m.present(world)) marks.add(m);
            }
        }
        if (world == null) return;
        marks.removeIf(m -> !m.present(world));
        if (marks.isEmpty() || --ticks <= 0) reset();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void render(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (marks.isEmpty() || world != mc.theWorld || mc.renderViewEntity == null) return;
        Mark base = marks.get(0);
        WorldProjection.beginWorld(event,base.x,base.y,base.z);
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            Tessellator mesh = Tessellator.instance;
            mesh.startDrawingQuads();
            mesh.setColorRGBA_I(0xff2828,32);
            for (Mark m : marks) {
                double x = m.x-base.x, y = m.y-base.y, z = m.z-base.z;
                WorldProjection.box(mesh,x,y,z,x+1,y+1,z+1);
            }
            mesh.draw();
            // Dark rim keeps the edges readable against bright casings and the sky.
            outline(mesh,base,4f,0x390707,205);
            outline(mesh,base,2f,0xff3932,255);
        } finally {
            WorldProjection.endWorld();
        }
    }

    private static void outline(Tessellator mesh, Mark base, float width, int color, int alpha) {
        GL11.glLineWidth(width);
        mesh.startDrawing(GL11.GL_LINES);
        mesh.setColorRGBA_I(color,alpha);
        for (Mark m : marks) WorldProjection.outline(mesh,m.x-base.x,m.y-base.y,m.z-base.z);
        mesh.draw();
    }
}
