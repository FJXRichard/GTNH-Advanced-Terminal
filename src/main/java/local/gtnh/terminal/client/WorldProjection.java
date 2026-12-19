package local.gtnh.terminal.client;

import org.lwjgl.opengl.GL11;
import cpw.mods.fml.client.registry.ClientRegistry;
import local.gtnh.terminal.Settings;
import net.minecraft.client.settings.GameSettings;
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
    private int slot, rotation, x, y, z;
    private ChunkCoordinates[] cells;
    private byte[] occupancy;
    private int scanX, scanY, scanZ, scanTicks;
    static final KeyBinding EDIT = new KeyBinding("terminal.key.edit", Keyboard.KEY_K, "terminal.title");
    private boolean blocked, mirror, locked;
    private int focus, reach;
    private ChunkCoordinates anchor;
    private ProjectionSupport support;
    private String obstacle, name;
    private boolean buildAllowed;
    private int sequence, waiting, waitTicks, supportTicks, feedbackTicks;
    private volatile int receipt;
    private String feedback;
    private int startX, startY, startZ, startFocus, startRotation;
    private boolean startMirror;

    static void register() {
        ClientRegistry.registerKeyBinding(EDIT);
        MinecraftForge.EVENT_BUS.register(INSTANCE);
        FMLCommonHandler.instance().bus().register(INSTANCE);
    }

    static void receive(int request, boolean placed) {
        // Netty never touches world or screen state.
        INSTANCE.receipt = placed ? request : -request;
    }

    static boolean begin(ItemStack terminal, int distance) {
        INSTANCE.reach = distance;
        return INSTANCE.start(terminal);
    }

    private boolean start(ItemStack terminal) {
        ItemStack model = ControllerProfile.selected(terminal);
        if (model == null) {
            mc.thePlayer.addChatMessage(new ChatComponentTranslation("terminal.controllerDrop"));
            return false;
        }
        ProjectionShape next = ProjectionShape.read(terminal);
        if (next == null) {
            mc.thePlayer.addChatMessage(new ChatComponentTranslation("terminal.projectUnsupported"));
            return false;
        }
        clear();
        Settings settings = new Settings(terminal);
        buildAllowed = !settings.replaceBlocks && !settings.dismantle;
        focus = 0;
        mirror = false;
        shape = next;
        world = mc.theWorld;
        held = terminal.copy();
        slot = mc.thePlayer.inventory.currentItem;
        name = model.getDisplayName();
        rotate(MathHelper.floor_double(mc.thePlayer.rotationYaw / 90.0 + .5));
        return true;
    }

    private void rotate(int index) {
        rotation = index & 3;
        ChunkCoordinates next = shape.anchor(FACES[rotation], mirror, focus);
        if (locked) {
            x += anchor.posX - next.posX;
            y += anchor.posY - next.posY;
            z += anchor.posZ - next.posZ;
        }
        anchor = next;
        cells = shape.preview(FACES[rotation], mirror);
        occupancy = new byte[cells.length];
        changed();
    }

    private void clear() {
        shape = null;
        cells = null;
        occupancy = null;
        world = null;
        held = null;
        support = null;
        obstacle = null;
        locked = false;
        waiting = receipt = feedbackTicks = 0;
    }

    private boolean active() {
        if (shape == null) return false;
        if (world != mc.theWorld || mc.thePlayer == null || !mc.thePlayer.isEntityAlive()
            || (mc.currentScreen != null && !(mc.currentScreen instanceof ProjectionScreen))
            || slot != mc.thePlayer.inventory.currentItem || !ItemStack.areItemStacksEqual(held, mc.thePlayer.getHeldItem())) {
            clear();
            return false;
        }
        return true;
    }

    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (active()) {
            if (scanTicks > 0) scanTicks--;
            if (feedbackTicks > 0) feedbackTicks--;
            if (pending()) {
                int r = receipt;
                if (r == waiting) clear();
                else if (r == -waiting || --waitTicks <= 0) {
                    waiting = 0;
                    notice(r < 0 && waitTicks > 0 ? "placementDenied" : "placementTimeout");
                }
            }
            if (shape != null && locked && !pending() && --supportTicks <= 0) checkSupport();
        }
        if (shape == null && mc.currentScreen instanceof ProjectionScreen) mc.displayGuiScreen(null);
    }

    private void notice(String key) {
        feedback = tr(key);
        feedbackTicks = 70;
    }

    @SubscribeEvent public void key(InputEvent.KeyInputEvent event) {
        if (mc.currentScreen != null || !active() || !Keyboard.getEventKeyState() || Keyboard.isRepeatEvent()) return;
        int key = Keyboard.getEventKey();
        if (key != 0 && key == EDIT.getKeyCode()) {
            openPanel();
        } else if (key == Keyboard.KEY_TAB && !pending()) {
            KeyBinding.setKeyBindState(Keyboard.KEY_TAB, false);
            if (Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT)) cycle(-1);
            else nextFocus();
        }
    }

    private void nextFocus() { cycle(1); }

    void cycle(int step) {
        focus = (focus + step + 9) % 9;
        anchor = shape.anchor(FACES[rotation], mirror, focus);
        changed();
    }

    private void openPanel() {
        if (!locked) {
            if (!aim()) { notice("projectAim"); return; }
            lock();
        }
        mc.displayGuiScreen(new ProjectionScreen(this));
    }

    private void lock() {
        locked = true;
        startX = x; startY = y; startZ = z;
        startRotation = rotation; startMirror = mirror; startFocus = focus;
        checkSupport();
    }

    void follow() {
        locked = false;
        support = null;
        changed();
    }

    void reset() {
        locked = false;
        x = startX; y = startY; z = startZ;
        focus = startFocus; mirror = startMirror;
        rotate(startRotation);
        locked = true;
        checkSupport();
    }

    void move(ForgeDirection direction) {
        x += direction.offsetX;
        y += direction.offsetY;
        z += direction.offsetZ;
        changed();
    }

    void turn(int step) { rotate(rotation + step); }
    void flip() { mirror = !mirror; rotate(rotation); }

    private void changed() {
        obstacle = null;
        scanTicks = 0;
        feedbackTicks = 0;
        if (locked) checkSupport();
    }

    private void checkSupport() {
        supportTicks = 4;
        aim();
        support = ProjectionSupport.find(world, mc.thePlayer.getPosition(1), reach, shape,
            FACES[rotation], mirror, focus, x,y,z, support);
    }

    private boolean aim() {
        if (!locked) {
            MovingObjectPosition hit = mc.thePlayer.rayTrace(reach, 1.0f);
            if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
                support = null;
                obstacle = null;
                scanTicks = 0;
                return false;
            }
            support = new ProjectionSupport(hit, focus);
            ForgeDirection normal = ForgeDirection.getOrientation(hit.sideHit);
            x = hit.blockX + normal.offsetX - anchor.posX;
            y = hit.blockY + normal.offsetY - anchor.posY;
            z = hit.blockZ + normal.offsetZ - anchor.posZ;
        }
        blocked = !world.blockExists(x,y,z) || !world.isAirBlock(x,y,z) || world.getTileEntity(x,y,z) != null
            || !world.checkNoEntityCollision(AxisAlignedBB.getBoundingBox(x,y,z,x+1,y+1,z+1));
        return true;
    }

    boolean pending() { return waiting != 0; }
    boolean ready() { return !pending() && support != null && !blocked; }
    boolean canBuild() { return buildAllowed; }
    String title() { return name; }
    String facingLabel() { return tr("projectFace" + rotation); }
    String pivotLabel() { return tr("focus" + focus); }
    boolean mirrored() { return mirror; }
    int coordinate(int axis) { return axis == 0 ? x : axis == 1 ? y : z; }

    void confirm(boolean build) {
        if (pending() || !active() || !aim()) return;
        if (build && !buildAllowed) { notice("projectMode"); return; }
        if (blocked) return;
        if (locked) checkSupport();
        else lock();
        if (support == null) return;
        feedbackTicks = receipt = 0;
        if (++sequence <= 0) sequence = 1;
        waiting = sequence;
        waitTicks = 200;
        ProjectionPlacement.send(held, mc.thePlayer.dimension, support.hit, FACES[rotation], build,
            support.focus, mirror, waiting,x,y,z);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void mouse(MouseEvent event) {
        if (mc.currentScreen != null || !active()) return;
        if (event.button >= 3 && EDIT.getKeyCode() == event.button - 100) {
            event.setCanceled(true);
            if (event.buttonstate) openPanel();
        } else if (event.dwheel != 0) {
            event.setCanceled(true);
            if (!pending()) turn(Integer.signum(event.dwheel));
        } else if (event.buttonstate && event.button >= 0 && event.button <= 2) {
            event.setCanceled(true);
            if (pending()) return;
            if (event.button == 0) clear();
            else if (event.button == 2) flip();
            else confirm(!mc.thePlayer.isSneaking());
        }
    }

    String status() {
        if (pending()) return "§e" + tr("placementWaiting");
        if (feedbackTicks > 0) return "§6" + feedback;
        if (!locked && support == null) return "§e" + tr("projectAim");
        if (blocked) return "§c" + tr(!world.blockExists(x,y,z) ? "controllerUnloaded" : "controllerBlocked");
        if (support == null) return "§e" + StatCollector.translateToLocalFormatted("terminal.noSupport", reach);
        if (obstacle != null) return "§6" + obstacle;
        return "§a" + tr("controllerFree");
    }

    @SubscribeEvent public void hud(RenderGameOverlayEvent.Text event) {
        if (mc.currentScreen != null || !active()) return;
        String at = aim() ? (blocked ? "§c" : "§f") + x + "  " + y + "  " + z : "";
        event.left.add("§6" + name + " §f· " + facingLabel() + "  " + at);
        event.left.add((locked ? "§e" + tr("pinned") : "§f" + tr("tracking")) + "  §f" + pivotLabel()
            + (mirror ? "  §f" + tr("mirrored") : ""));
    }

    @SubscribeEvent public void instructions(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || mc.currentScreen != null || !active()) return;
        int right = event.resolution.getScaledWidth() - 5;
        int row = event.resolution.getScaledHeight() - 72;
        String key = EDIT.getKeyCode() == 0 ? tr("bindEdit") : GameSettings.getKeyDisplayString(EDIT.getKeyCode());
        row = message(tr(buildAllowed ? "projectHelp" : "onlyHelp"), right, row);
        row = message("§e" + key + " " + tr(locked ? "fineTune" : "lockEdit") + "   §f" + tr("focusHelp"), right, row);
        if (shape.sampled()) row = message(tr("projectSample"), right, row);
        if (!ready() || obstacle != null || feedbackTicks > 0) message(status(), right, row);
    }

    private int message(String text, int right, int row) {
        java.util.List<?> lines = mc.fontRenderer.listFormattedStringToWidth(text, right - 8);
        for (int i = lines.size() - 1; i >= 0; i--) {
            String line = (String)lines.get(i);
            int left = right - mc.fontRenderer.getStringWidth(line);
            net.minecraft.client.gui.Gui.drawRect(left - 3, row - 1, right + 3, row + 10, 0x80000000);
            mc.fontRenderer.drawStringWithShadow(line, left, row, 0xffffff);
            row -= 11;
        }
        return row;
    }

    static String tr(String key) { return StatCollector.translateToLocal("terminal." + key); }

    // Keep motion immediate. Only stationary, informational shell hints can be a few ticks old.
    private void scan() {
        if (scanTicks > 0 && x == scanX && y == scanY && z == scanZ) return;
        scanTicks = 4;
        scanX = x; scanY = y; scanZ = z;
        obstacle = null;
        for (int i=0; i<cells.length; i++) {
            ChunkCoordinates p = cells[i];
            int a = x+p.posX, b = y+p.posY, c = z+p.posZ;
            boolean loaded = world.blockExists(a,b,c);
            occupancy[i] = (byte)(!loaded ? 2 : world.isAirBlock(a,b,c) ? 0 : 1);
            if (occupancy[i] != 0 && obstacle == null)
                obstacle = StatCollector.translateToLocalFormatted(loaded ? "terminal.occupiedAt" : "terminal.unknownAt",a,b,c);
        }
    }

    @SubscribeEvent public void render(RenderWorldLastEvent event) {
        if (!active() || !aim()) return;
        scan();
        Entity eye = mc.renderViewEntity;
        float t = event.partialTicks;
        GL11.glPushMatrix();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT
            | GL11.GL_CURRENT_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_LINE_BIT);
        try {
            GL11.glTranslated(x - eye.lastTickPosX - (eye.posX - eye.lastTickPosX) * t,
                y - eye.lastTickPosY - (eye.posY - eye.lastTickPosY) * t,
                z - eye.lastTickPosZ - (eye.posZ - eye.lastTickPosZ) * t);
            net.minecraft.client.renderer.OpenGlHelper.setActiveTexture(net.minecraft.client.renderer.OpenGlHelper.lightmapTexUnit);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            net.minecraft.client.renderer.OpenGlHelper.setActiveTexture(net.minecraft.client.renderer.OpenGlHelper.defaultTexUnit);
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
            int count = 0;
            for (ChunkCoordinates p : cells) {
                int a = p.posX, b = p.posY, c = p.posZ;
                boolean empty = occupancy[count] == 0;
                mesh.setColorRGBA_I(empty ? 0x27e0ff : occupancy[count] == 1 ? 0xff7040 : 0xb8bbd0, empty ? 24 : 78);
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
            GL11.glLineWidth(1.0f);
            mesh.startDrawing(GL11.GL_LINES);
            for (int i=0; i<cells.length; i++) {
                ChunkCoordinates p = cells[i];
                mesh.setColorRGBA_I(occupancy[i] == 0 ? 0x57eeff : occupancy[i] == 1 ? 0xff8b31 : 0xb8bbd0,
                    occupancy[i] == 0 ? 195 : 255);
                outline(mesh, p.posX, p.posY, p.posZ);
            }
            mesh.draw();
            GL11.glLineWidth(2.0f);
            mesh.startDrawing(GL11.GL_LINES);
            mesh.setColorRGBA_I(blocked ? 0xff2737 : 0xffda47, 255);
            outline(mesh, 0, 0, 0);
            // A direction chevron remains legible from above when the front face is hidden.
            double tx = .5 + f.offsetX * 1.16, tz = .5 + f.offsetZ * 1.16;
            for (int side = -1; side <= 1; side += 2) {
                mesh.addVertex(tx, .52, tz);
                mesh.addVertex(.5 + .68*f.offsetX + side*.31*f.offsetZ, .52,
                    .5 + .68*f.offsetZ + side*.31*f.offsetX);
            }
            if (locked && support != null) {
                MovingObjectPosition h = support.hit;
                mesh.setColorRGBA_I(0xffffff, 230);
                outline(mesh,h.blockX-x,h.blockY-y,h.blockZ-z);
            }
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
