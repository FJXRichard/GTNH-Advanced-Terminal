package local.gtnh.terminal.client;

import org.lwjgl.opengl.GL11;
import org.lwjgl.input.Keyboard;
import cpw.mods.fml.common.gameevent.InputEvent;
import net.minecraft.client.settings.KeyBinding;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import local.gtnh.terminal.ControllerProfile;
import local.gtnh.terminal.ProjectionPlacement;
import local.gtnh.terminal.ProjectionShape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;

public final class WorldProjection {
    private static final WorldProjection INSTANCE = new WorldProjection();
    private static final ForgeDirection[] FACES = {ForgeDirection.NORTH, ForgeDirection.EAST,
        ForgeDirection.SOUTH, ForgeDirection.WEST};
    private final Minecraft mc = Minecraft.getMinecraft();
    private ProjectionShape shape;
    private World world;
    private ItemStack held;
    private int slot, rotation, x, y, z, stride;
    private ChunkCoordinates[] cells;
    private boolean blocked, mirror;
    private int focus;
    private ChunkCoordinates anchor;
    private String obstacle;
    private String name;

    static void register() {
        MinecraftForge.EVENT_BUS.register(INSTANCE);
        FMLCommonHandler.instance().bus().register(INSTANCE);
    }

    private int reach;
    private MovingObjectPosition hit;

    static boolean begin(ItemStack terminal, int distance) {
        INSTANCE.reach = distance;
        return INSTANCE.start(terminal);
    }

    private boolean start(ItemStack terminal) {
        if (ControllerProfile.selected(terminal) == null) {
            mc.thePlayer.addChatMessage(new ChatComponentTranslation("terminal.controllerDrop"));
            return false;
        }
        ProjectionShape next = ProjectionShape.read(terminal);
        if (next == null) {
            mc.thePlayer.addChatMessage(new ChatComponentTranslation("terminal.projectUnsupported"));
            return false;
        }
        focus = 0;
        mirror = false;
        shape = next;
        world = mc.theWorld;
        held = terminal.copy();
        slot = mc.thePlayer.inventory.currentItem;
        name = ControllerProfile.selected(held).getDisplayName();
        rotate(MathHelper.floor_double(mc.thePlayer.rotationYaw / 90.0 + .5));
        return true;
    }

    private void rotate(int index) {
        rotation = index & 3;
        anchor = shape.anchor(FACES[rotation], mirror, focus);
        cells = shape.offsets(FACES[rotation], mirror);
        stride = Math.max(1, (cells.length + 4095) / 4096);
    }

    private void clear() {
        shape = null;
        cells = null;
        world = null;
        held = null;
    }

    private boolean active() {
        if (shape == null) return false;
        if (world != mc.theWorld || mc.thePlayer == null || !mc.thePlayer.isEntityAlive() || mc.currentScreen != null
            || slot != mc.thePlayer.inventory.currentItem || !ItemStack.areItemStacksEqual(held, mc.thePlayer.getHeldItem())) {
            clear();
            return false;
        }
        return true;
    }

    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) active();
    }

    @SubscribeEvent public void key(InputEvent.KeyInputEvent event) {
        if (!active() || Keyboard.getEventKey() != Keyboard.KEY_TAB || !Keyboard.getEventKeyState()
            || Keyboard.isRepeatEvent()) return;
        KeyBinding.setKeyBindState(Keyboard.KEY_TAB, false);
        nextFocus();
    }

    private void nextFocus() {
        focus = (focus + 1) % 9;
        anchor = shape.anchor(FACES[rotation], mirror, focus);
    }

    private boolean aim() {
        hit = mc.thePlayer.rayTrace(reach, 1.0f);
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return false;
        ForgeDirection normal = ForgeDirection.getOrientation(hit.sideHit);
        x = hit.blockX + normal.offsetX - anchor.posX;
        y = hit.blockY + normal.offsetY - anchor.posY;
        z = hit.blockZ + normal.offsetZ - anchor.posZ;
        blocked = !world.blockExists(x,y,z) || !world.isAirBlock(x,y,z)
            || !world.checkNoEntityCollision(AxisAlignedBB.getBoundingBox(x,y,z,x+1,y+1,z+1));
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void mouse(MouseEvent event) {
        if (!active()) return;
        if (event.dwheel != 0) {
            event.setCanceled(true);
            rotate(rotation + Integer.signum(event.dwheel));
        } else if (event.buttonstate && event.button == 2) {
            event.setCanceled(true);
            mirror = !mirror;
            rotate(rotation);
        } else if (event.buttonstate && (event.button == 0 || event.button == 1)) {
            event.setCanceled(true);
            if (event.button == 0) clear();
            else if (aim() && !blocked) {
                ProjectionPlacement.send(held, mc.thePlayer.dimension, hit,
                    FACES[rotation], !mc.thePlayer.isSneaking(), focus, mirror);
                clear();
            } else mc.thePlayer.addChatMessage(new ChatComponentTranslation("terminal.projectBlocked"));
        }
    }

    @SubscribeEvent public void hud(RenderGameOverlayEvent.Text event) {
        if (!active()) return;
        String at = aim() ? (blocked ? "§c" : "§b") + x + "  " + y + "  " + z
            : "§e" + tr("projectAim");
        event.left.add("§6" + name + " §f· " + tr("projectFace" + rotation) + "  " + at);
        event.left.add("§a" + tr("focus" + focus) + (mirror ? "  §d" + tr("mirrored") : "") + "  §f" + tr("focusHelp"));
    }

    @SubscribeEvent public void instructions(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || !active()) return;
        int right = event.resolution.getScaledWidth() - 5;
        int row = event.resolution.getScaledHeight() - 72;
        row = message(tr("projectHelp"), right, row);
        if (stride > 1) row = message(tr("projectSample"), right, row);
        if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            if (blocked) message("§c" + tr("projectBlocked"), right, row);
            else if (obstacle != null) message("§6" + obstacle, right, row);
        }
    }

    private int message(String text, int right, int row) {
        java.util.List<?> lines = mc.fontRenderer.listFormattedStringToWidth(text, right - 8);
        for (int i = lines.size() - 1; i >= 0; i--) {
            String line = (String)lines.get(i);
            int left = right - mc.fontRenderer.getStringWidth(line);
            net.minecraft.client.gui.Gui.drawRect(left - 3, row - 1, right + 3, row + 10, 0xb0101822);
            mc.fontRenderer.drawStringWithShadow(line, left, row, 0xffffff);
            row -= 11;
        }
        return row;
    }

    private static String tr(String key) { return StatCollector.translateToLocal("terminal." + key); }

    @SubscribeEvent public void render(RenderWorldLastEvent event) {
        if (!active() || !aim()) return;
        Entity eye = mc.renderViewEntity;
        float t = event.partialTicks;
        GL11.glPushMatrix();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL11.glTranslated(x - eye.lastTickPosX - (eye.posX - eye.lastTickPosX) * t,
                y - eye.lastTickPosY - (eye.posY - eye.lastTickPosY) * t,
                z - eye.lastTickPosZ - (eye.posZ - eye.lastTickPosZ) * t);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDepthMask(false);
            Tessellator mesh = Tessellator.instance;
            mesh.startDrawingQuads();
            obstacle = null;
            int count = 0;
            for (int i = 0; i < cells.length; i += stride) {
                ChunkCoordinates p = cells[i];
                int a = p.posX, b = p.posY, c = p.posZ;
                boolean empty = world.blockExists(x+a,y+b,z+c) && world.isAirBlock(x+a,y+b,z+c);
                mesh.setColorRGBA_I(empty ? 0x27e0ff : 0xff7040, empty ? 18 : 54);
                if (!empty && obstacle == null) obstacle = StatCollector.translateToLocalFormatted(
                    "terminal.occupiedAt", x+a,y+b,z+c);
                double d = empty ? .024 : -.006;
                box(mesh,a+d,b+d,c+d,a+1-d,b+1-d,c+1-d);
                if (++count % 512 == 0) {
                    mesh.draw();
                    mesh.startDrawingQuads();
                }
            }
            mesh.setColorRGBA_I(blocked ? 0xff2737 : 0xffbd24, 150);
            box(mesh, -.012,-.012,-.012,1.012,1.012,1.012);
            ForgeDirection f = FACES[rotation];
            mesh.setColorRGBA_I(0xffffca, 230);
            double dx = .53 * f.offsetX, dz = .53 * f.offsetZ;
            box(mesh,.32+dx,.32,.32+dz,.68+dx,.68,.68+dz);
            mesh.draw();
            mesh.startDrawing(GL11.GL_LINES);
            mesh.setColorRGBA_I(0x57eeff, 145);
            for (int i = 0; i < cells.length; i += stride) {
                ChunkCoordinates p = cells[i];
                outline(mesh, p.posX, p.posY, p.posZ);
            }
            mesh.setColorRGBA_I(blocked ? 0xff2737 : 0xffda47, 255);
            outline(mesh, 0, 0, 0);
            if (focus != 0) {
                mesh.setColorRGBA_I(0x68ff59, 255);
                outline(mesh,anchor.posX,anchor.posY,anchor.posZ);
            }
            mesh.draw();
        } finally {
            GL11.glPopAttrib();
            GL11.glPopMatrix();
        }
    }

    private static void outline(Tessellator m, double x, double y, double z) {
        for (int i = 0; i < 4; i++) {
            double a = i % 2, b = i / 2;
            m.addVertex(x,y+a,z+b); m.addVertex(x+1,y+a,z+b);
            m.addVertex(x+a,y,z+b); m.addVertex(x+a,y+1,z+b);
            m.addVertex(x+a,y+b,z); m.addVertex(x+a,y+b,z+1);
        }
    }

    private static void box(Tessellator m, double x, double y, double z, double a, double b, double c) {
        for (int i = 0; i < 2; i++) {
            double u = i == 0 ? x : a, v = i == 0 ? y : b, w = i == 0 ? z : c;
            m.addVertex(u,y,z); m.addVertex(u,b,z); m.addVertex(u,b,c); m.addVertex(u,y,c);
            m.addVertex(x,v,z); m.addVertex(a,v,z); m.addVertex(a,v,c); m.addVertex(x,v,c);
            m.addVertex(x,y,w); m.addVertex(a,y,w); m.addVertex(a,b,w); m.addVertex(x,b,w);
        }
    }
}
