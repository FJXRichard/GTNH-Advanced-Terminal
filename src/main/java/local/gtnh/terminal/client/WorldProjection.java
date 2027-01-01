package local.gtnh.terminal.client;

import org.lwjgl.opengl.GL11;
import local.gtnh.terminal.Settings;
import org.lwjgl.input.Keyboard;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.client.registry.ClientRegistry;
import net.minecraft.client.settings.KeyBinding;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import local.gtnh.terminal.ControllerProfile;
import local.gtnh.terminal.AdvancedTerminal;
import local.gtnh.terminal.AirPlacement;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import local.gtnh.terminal.ProjectionPlacement;
import local.gtnh.terminal.ProjectionShape;
import local.gtnh.terminal.ReferenceQuery;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.StatCollector;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;

public final class WorldProjection {
    private static final int[] PIVOTS = {0, ProjectionShape.BELOW_CONTROLLER, 1, 2, 3, 4, 5, 6, 7, 8};
    private static final WorldProjection INSTANCE = new WorldProjection();
    private static final ForgeDirection[] FACES = {ForgeDirection.NORTH, ForgeDirection.EAST,
        ForgeDirection.SOUTH, ForgeDirection.WEST, ForgeDirection.UP, ForgeDirection.DOWN};
    private final Minecraft mc = Minecraft.getMinecraft();
    private final KeyBinding previousLayer = new KeyBinding("terminal.key.previousLayer", Keyboard.KEY_NONE, "terminal.keys");
    private final KeyBinding nextLayer = new KeyBinding("terminal.key.nextLayer", Keyboard.KEY_NONE, "terminal.keys");
    AlignmentSession alignment;
    AlignmentSession.Reference remembered;
    private volatile ReferenceQuery.Answer response;
    private ProjectionShape shape;
    private ProjectionLayers layers;
    private boolean sampled;
    private World world;
    private ItemStack held;
    private int slot, rotation, x, y, z;
    private ChunkCoordinates[] cells;
    private byte[] occupancy;
    private int scanX, scanY, scanZ, scanTicks;
    private boolean blocked, mirror, inverted, locked;
    private int focus, reach, airDistance;
    private ChunkCoordinates anchor;
    private ProjectionSupport support;
    private String obstacle, name;
    private boolean buildAllowed;
    private int sequence, waiting, waitTicks, supportTicks, feedbackTicks;
    private volatile int receipt;
    private String feedback;
    private int startX, startY, startZ, startFocus, startRotation;
    private boolean startMirror, startInverted;
    private boolean floating, startFloating;
    private AirPlacement airCheck;
    private int horizontal, startHorizontal;
    private ProjectionScreen resumePanel;
    boolean handles = true;
    HeightPanel heightEditor;
    ItemStack terminal() { return held; }
    int clamp(int axis,int value) {
        return axis==1 ? Math.max(0,Math.min(maxY(),value)) : Math.max(-30000000,Math.min(29999999,value));
    }

    static void register() {
        ClientRegistry.registerKeyBinding(INSTANCE.previousLayer);
        ClientRegistry.registerKeyBinding(INSTANCE.nextLayer);
        MinecraftForge.EVENT_BUS.register(INSTANCE);
        FMLCommonHandler.instance().bus().register(INSTANCE);
    }

    static void receive(int request, boolean placed) {
        // Netty never touches world or screen state.
        INSTANCE.receipt = placed ? request : -request;
    }

    static boolean begin(ItemStack terminal, int distance) {
        INSTANCE.reach = distance;
        INSTANCE.airDistance = Math.min(8, distance);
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
        ObstructionOverlay.clear();
        Settings settings = new Settings(terminal);
        buildAllowed = !settings.replaceBlocks && !settings.dismantle;
        focus = 0;
        mirror = inverted = false;
        shape = next;
        layers = new ProjectionLayers();
        alignment = new AlignmentSession(this);
        world = mc.theWorld;
        held = terminal.copy();
        slot = mc.thePlayer.inventory.currentItem;
        name = model.getDisplayName();
        rotate(MathHelper.floor_double(mc.thePlayer.rotationYaw / 90.0 + .5) & 3);
        return true;
    }

    private void rotate(int index) {
        int[] deviation = locked ? alignment.deviation() : null;
        rotation = index;
        if (index < 4) horizontal = index;
        ChunkCoordinates next = shape.anchor(FACES[rotation], mirror, inverted, focus);
        if (locked) {
            x += anchor.posX - next.posX;
            y += anchor.posY - next.posY;
            z += anchor.posZ - next.posZ;
        }
        anchor = next;
        layers.orient(shape.bounds(FACES[rotation],mirror,inverted));
        refreshLayers();
        if (deviation != null) alignment.rotated(deviation);
        else changed();
    }

    final class Pose {
        final int a = x, b = y, c = z, turn = rotation, pivot = focus, lastHorizontal = horizontal;
        final boolean flipped = mirror, upsideDown = inverted, pinned = locked, air = floating;
        final ProjectionLayers slice = new ProjectionLayers(layers);
    }

    Pose snapshot() { return new Pose(); }

    void restore(Pose pose) {
        locked = false;
        layers = new ProjectionLayers(pose.slice);
        focus = pose.pivot;
        horizontal = pose.lastHorizontal;
        floating = pose.air;
        mirror = pose.flipped;
        inverted = pose.upsideDown;
        x = pose.a; y = pose.b; z = pose.c;
        rotate(pose.turn);
        locked = pose.pinned;
        changed();
    }

    int reach() { return reach; }
    ForgeDirection face() { return FACES[rotation]; }
    int nextId() {
        if (++sequence <= 0) sequence = 1;
        return sequence;
    }

    static void reference(ReferenceQuery.Answer answer) { INSTANCE.response = answer; }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void pause(GuiOpenEvent event) {
        if (event.gui instanceof GuiIngameMenu && active() && alignment.picking())
            event.gui = alignment.returnScreen();
    }

    ProjectionLayers layers() { return layers; }

    void refreshLayers() {
        ProjectionShape.Preview preview = shape.preview(FACES[rotation], mirror, inverted, layers.axis(), layers.first(), layers.last());
        cells = preview.offsets;
        sampled = preview.sampled();
        occupancy = new byte[cells.length];
        obstacle = null;
        scanTicks = 0;
    }

    boolean layerKey(int key) {
        if (key == Keyboard.KEY_NONE || pending()) return false;
        if (key == previousLayer.getKeyCode()) layers.step(-1);
        else if (key == nextLayer.getKeyCode()) layers.step(1);
        else return false;
        refreshLayers();
        return true;
    }

    private void clear() {
        shape = null;
        layers = null;
        alignment = null;
        response = null;
        cells = null;
        occupancy = null;
        world = null;
        resumePanel = null;
        heightEditor = null;
        floating = false;
        airCheck = null;
        held = null;
        support = null;
        obstacle = null;
        locked = false;
        waiting = receipt = feedbackTicks = 0;
    }

    private boolean active() {
        if (shape == null) return false;
        if (world != mc.theWorld || mc.thePlayer == null || !mc.thePlayer.isEntityAlive()) {
            clear();
            return false;
        }
        // Inventory, creative inventory and NEI own all input until the tool can be revalidated.
        if (mc.currentScreen instanceof GuiContainer) return false;
        if ((mc.currentScreen != null && !(mc.currentScreen instanceof ProjectionScreen))
            || slot != mc.thePlayer.inventory.currentItem || !ItemStack.areItemStacksEqual(held, mc.thePlayer.getHeldItem())) {
            clear();
            return false;
        }
        return true;
    }

    void inventory(ProjectionScreen panel) {
        if (pending()) return;
        resumePanel = panel;
        mc.displayGuiScreen(new GuiInventory(mc.thePlayer));
        if (mc.currentScreen == panel) resumePanel = null;
    }

    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (remembered != null && (mc.theWorld != remembered.world || mc.thePlayer == null
            || !mc.thePlayer.isEntityAlive() || mc.thePlayer.ticksExisted % 10 == 0 && !remembered.valid()))
            remembered = null;
        if (active()) {
            if (mc.currentScreen == null && resumePanel != null) {
                ProjectionScreen screen = resumePanel;
                resumePanel = null;
                mc.displayGuiScreen(screen);
            }
            ReferenceQuery.Answer result = response;
            if (result != null) response = null;
            alignment.tick(result);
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

    void notice(String key) { feedback(tr(key)); }

    void feedback(String text) {
        feedback = text;
        feedbackTicks = 70;
    }

    @SubscribeEvent public void key(InputEvent.KeyInputEvent event) {
        if (mc.currentScreen != null || !active() || !Keyboard.getEventKeyState() || Keyboard.isRepeatEvent()) return;
        int key = Keyboard.getEventKey();
        if (key == Keyboard.KEY_TAB && !pending() && !alignment.picking())
            KeyBinding.setKeyBindState(Keyboard.KEY_TAB, false);
        shortcut(key, GuiScreen.isShiftKeyDown());
    }

    void shortcut(int key, boolean reverse) {
        if (pending() || alignment.picking()) return;
        if (key == Keyboard.KEY_R) turn(reverse ? -1 : 1);
        else if (key == Keyboard.KEY_TAB) cycle(reverse ? -1 : 1);
        else layerKey(key);
    }

    void cycle(int step) {
        int index = 0;
        while (PIVOTS[index] != focus) index++;
        focus = PIVOTS[Math.floorMod(index + step, PIVOTS.length)];
        anchor = shape.anchor(FACES[rotation], mirror, inverted, focus);
        changed();
    }

    private void openPanel() {
        if (!locked) {
            aim();
            lock();
        }
        mc.displayGuiScreen(new ProjectionScreen(this));
    }

    private void lock() {
        locked = true;
        startX = x; startY = y; startZ = z;
        startRotation = rotation; startMirror = mirror; startInverted = inverted; startFocus = focus;
        startHorizontal = horizontal; startFloating = floating;
        checkSupport();
    }

    void follow() {
        alignment = new AlignmentSession(this);
        locked = false;
        floating = false;
        support = null;
        changed();
    }

    void reset() {
        alignment = new AlignmentSession(this);
        locked = false;
        x = startX; y = startY; z = startZ;
        focus = startFocus; mirror = startMirror; inverted = startInverted;
        horizontal = startHorizontal; floating = startFloating;
        rotate(startRotation);
        locked = true;
        checkSupport();
    }

    void move(ForgeDirection direction) {
        alignment.nudge(direction,GuiScreen.isShiftKeyDown());
    }

    void position(int a, int b, int c) {
        x = a; y = b; z = c;
        changed();
    }

    void turn(int step) { selectFace((horizontal + step) & 3); }
    int facingIndex() { return rotation; }
    boolean canFace(int index) { return shape.permits(FACES[index],mirror,inverted); }
    void selectFace(int index) {
        if (!canFace(index)) { notice("faceDenied"); return; }
        rotate(index);
    }
    boolean floating() { return floating; }
    void toggleFloating() {
        floating = !floating;
        changed();
    }
    int maxY() { return world.getHeight()-1; }
    void coordinate(int axis, int value) {
        position(axis == 0 ? value : x,axis == 1 ? value : y,axis == 2 ? value : z);
    }
    boolean canMirror() { return !local.gtnh.terminal.Cleanroom.matches(ControllerProfile.selected(held)); }
    void middleClick(boolean shift) {
        if (!shift) { flip(); return; }
        if (!shape.permits(face(),mirror,!inverted)) { notice("invertDenied"); return; }
        inverted = !inverted;
        rotate(rotation);
    }

    void flip() {
        if (!canMirror() || !shape.permits(face(),!mirror,inverted)) { notice("mirrorDenied"); return; }
        mirror = !mirror;
        rotate(rotation);
    }

    private void changed() {
        obstacle = null;
        scanTicks = 0;
        feedbackTicks = 0;
        if (locked) checkSupport();
    }

    private void checkSupport() {
        supportTicks = 4;
        aim();
        if (floating) {
            support = null;
            airCheck = AirPlacement.check(world,mc.thePlayer.getPosition(1),reach,x,y,z);
            return;
        }
        support = ProjectionSupport.find(world, mc.thePlayer.getPosition(1), reach, shape,
            FACES[rotation], mirror, inverted, focus, x,y,z, support);
    }

    private void aim() {
        if (!locked) {
            MovingObjectPosition hit = GuiScreen.isShiftKeyDown() ? null : mc.thePlayer.rayTrace(reach, 1.0f);
            floating = hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK;
            if (floating) {
                support = null;
                Vec3 eye = mc.thePlayer.getPosition(1);
                Vec3 look = mc.thePlayer.getLook(1);
                airTarget(eye, look, airDistance);
                // At the reach limit the block centre can round beyond the server's sphere.
                if (airDistance == reach && eye.squareDistanceTo(x+.5,y+.5,z+.5) > reach * reach)
                    airTarget(eye, look, reach - .87);
                x -= anchor.posX;
                y -= anchor.posY;
                z -= anchor.posZ;
                airCheck = AirPlacement.check(world, eye, reach, x, y, z);
            } else {
                support = new ProjectionSupport(hit, focus);
                ForgeDirection normal = ForgeDirection.getOrientation(hit.sideHit);
                x = hit.blockX + normal.offsetX - anchor.posX;
                y = hit.blockY + normal.offsetY - anchor.posY;
                z = hit.blockZ + normal.offsetZ - anchor.posZ;
            }
        }
        blocked = !world.blockExists(x,y,z) || !world.isAirBlock(x,y,z) || world.getTileEntity(x,y,z) != null
            || !world.checkNoEntityCollision(AxisAlignedBB.getBoundingBox(x,y,z,x+1,y+1,z+1));
    }

    private void airTarget(Vec3 eye, Vec3 look, double distance) {
        x = MathHelper.floor_double(eye.xCoord + distance * look.xCoord);
        y = MathHelper.clamp_int(MathHelper.floor_double(eye.yCoord + distance * look.yCoord), 0, maxY());
        z = MathHelper.floor_double(eye.zCoord + distance * look.zCoord);
    }

    boolean pending() { return waiting != 0; }
    boolean ready() {
        return !pending() && !blocked && (floating ? airCheck == AirPlacement.READY : support != null);
    }
    boolean canBuild() { return buildAllowed; }
    String title() { return name; }
    String facingLabel() { return tr("projectFace" + rotation); }
    String pivotLabel() { return tr("focus" + focus) + (inverted ? " §6" + tr("inverted") : ""); }
    boolean mirrored() { return mirror; }
    int coordinate(int axis) { return axis == 0 ? x : axis == 1 ? y : z; }

    void confirm(boolean build) {
        if (pending() || !active() || alignment.editing()) return;
        aim();
        if (build && !buildAllowed) { notice("projectMode"); return; }
        if (blocked) return;
        if (locked) checkSupport();
        else lock();
        if (!ready()) return;
        feedbackTicks = receipt = 0;
        waiting = nextId();
        waitTicks = 200;
        ProjectionPlacement.send(held, mc.thePlayer.dimension, floating ? null : support.hit, FACES[rotation], build,
            floating ? 0 : support.focus, mirror, inverted, waiting,x,y,z);
    }

    private boolean pickController() {
        if (mc.thePlayer == null || mc.theWorld == null || !mc.thePlayer.isEntityAlive()) return false;
        ItemStack terminal = mc.thePlayer.getHeldItem();
        if (terminal == null || terminal.getItem() != AdvancedTerminal.ITEM) return false;
        MovingObjectPosition hit = mc.objectMouseOver;
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
            || !mc.theWorld.blockExists(hit.blockX,hit.blockY,hit.blockZ)) return false;
        net.minecraft.tileentity.TileEntity tile = mc.theWorld.getTileEntity(hit.blockX,hit.blockY,hit.blockZ);
        if (!(tile instanceof IGregTechTileEntity) || tile.isInvalid()) return false;
        int id = ((IGregTechTileEntity)tile).getMetaTileID();
        ItemStack model = new ItemStack(GregTechAPI.sBlockMachines,1,id);
        if (!MachinePresets.choose(terminal,model)) return false;
        mc.thePlayer.addChatMessage(new ChatComponentTranslation("terminal.controllerPicked",model.getDisplayName()));
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void mouse(MouseEvent event) {
        if (mc.currentScreen != null) return;
        if (shape == null) {
            if (event.button == 2 && event.buttonstate && pickController()) event.setCanceled(true);
            return;
        }
        if (!active()) return;
        if (alignment.picking()) {
            if (event.dwheel != 0 || event.button >= 0 && event.button <= 2) {
                event.setCanceled(true);
                if (event.buttonstate) alignment.click(event.button);
            }
            return;
        }
        if (event.dwheel != 0) {
            event.setCanceled(true);
            if (pending() || locked) return;
            aim();
            if (floating) {
                int step = Integer.signum(event.dwheel) * (GuiScreen.isShiftKeyDown() ? 5 : 1);
                airDistance = MathHelper.clamp_int(airDistance + step, Math.min(2, reach), reach);
                aim();
            }
        } else if (event.buttonstate && event.button >= 0 && event.button <= 2) {
            event.setCanceled(true);
            if (pending()) return;
            if (event.button == 0) clear();
            else if (event.button == 2) middleClick(GuiScreen.isShiftKeyDown());
            else if (GuiScreen.isShiftKeyDown()) confirm(buildAllowed);
            else openPanel();
        }
    }

    String status() {
        if (pending()) return "§e" + tr("placementWaiting");
        if (feedbackTicks > 0) return "§6" + feedback;

        if (blocked) return "§c" + tr(!world.blockExists(x,y,z) ? "controllerUnloaded" : "controllerBlocked");
        if (floating) {
            if (airCheck == AirPlacement.TOO_FAR)
                return "§c" + StatCollector.translateToLocalFormatted("terminal.airTooFar",reach);
            if (airCheck == AirPlacement.OBSCURED) return "§c" + tr("airObscured");
            if (airCheck != AirPlacement.READY) return "§c" + tr("controllerUnloaded");
            if (obstacle == null) return "§a" + tr("airReady");
        } else if (support == null) return "§e" + StatCollector.translateToLocalFormatted("terminal.noSupport", reach);
        if (obstacle != null) return "§6" + obstacle;
        return "§a" + tr("controllerFree");
    }

    @SubscribeEvent public void hud(RenderGameOverlayEvent.Text event) {
        if (mc.currentScreen != null || !active()) return;
        aim();
        String at = (blocked ? "§c" : "§f") + x + "  " + y + "  " + z;
        event.left.add("§6" + name + " §f· " + facingLabel() + "  " + at);
        event.left.add((locked ? "§e" + tr(floating ? "floating" : "pinned") : "§f" + tr("tracking")) + "  §f" + pivotLabel()
            + (mirror ? "  §f" + tr("mirrored") : ""));
    }

    @SubscribeEvent public void instructions(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || mc.currentScreen != null || !active()) return;
        int right = event.resolution.getScaledWidth() - 5;
        int row = event.resolution.getScaledHeight() - 72;
        if (alignment.picking()) {
            row = message(tr("alignPickHelp"),right,row);
            row = message("§e" + alignment.pickLabel(),right,row);
            if (alignment.hint != null) message(alignment.hint,right,row);
            return;
        }
        row = message(tr(buildAllowed ? "projectHelp" : "onlyHelp"), right, row);
        row = message("§e" + tr(locked ? "fineTune" : "lockEdit") + "   §f" + tr("focusHelp"), right, row);
        if (!locked && floating)
            row = message("§e" + StatCollector.translateToLocalFormatted("terminal.skyRange", airDistance, reach),right,row);
        if (!layers.full()) row = message("§f" + layers.hud(coordinate(layers.axis())),right,row);
        if (sampled) row = message(tr("projectSample"), right, row);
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
        if (!active()) return;
        aim();
        scan();
        beginWorld(event,x,y,z);
        try {
            if (mc.currentScreen instanceof ProjectionScreen) ((ProjectionScreen)mc.currentScreen).projectHandles();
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
            ForgeDirection f = FACES[rotation];
            boolean controllerVisible = layers.first() <= 0 && layers.last() >= 0;
            if (controllerVisible) {
                mesh.setColorRGBA_I(blocked ? 0xff2737 : 0xffbd24, 150);
                box(mesh, -.012,-.012,-.012,1.012,1.012,1.012);
                mesh.setColorRGBA_I(0xffffca, 230);
                double dx = .53 * f.offsetX, dy = .53 * f.offsetY, dz = .53 * f.offsetZ;
                box(mesh,.32+dx,.32+dy,.32+dz,.68+dx,.68+dy,.68+dz);
            }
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
            if (controllerVisible) {
                mesh.setColorRGBA_I(blocked ? 0xff2737 : 0xffda47, 255);
                outline(mesh, 0, 0, 0);
                // A direction chevron remains legible from above when the front face is hidden.
                double tx = .5 + f.offsetX * 1.16, tz = .5 + f.offsetZ * 1.16;
                for (int side = -1; side <= 1; side += 2) {
                    mesh.addVertex(tx, .52+1.16*f.offsetY, tz);
                    mesh.addVertex(.5 + .68*f.offsetX + side*.31*(f.offsetZ+f.offsetY), .52+.68*f.offsetY,
                        .5 + .68*f.offsetZ + side*.31*f.offsetX);
                }
            }
            if (locked && support != null && layers.full()) {
                MovingObjectPosition h = support.hit;
                mesh.setColorRGBA_I(0xffffff, 230);
                outline(mesh,h.blockX-x,h.blockY-y,h.blockZ-z);
            }
            if (focus != 0 && layers.includes(anchor)) {
                mesh.setColorRGBA_I(0x68ff59, 255);
                outline(mesh,anchor.posX,anchor.posY,anchor.posZ);
            }
            mesh.draw();
            if (alignment.editing()) {
                GL11.glLineWidth(1f);
                mesh.startDrawing(GL11.GL_LINES);
                alignment.outline(mesh,x,y,z);
                mesh.draw();
            }
        } finally {
            endWorld();
        }
    }

    static void beginWorld(RenderWorldLastEvent event, int x, int y, int z) {
        Entity eye = Minecraft.getMinecraft().renderViewEntity;
        float t = event.partialTicks;
        GL11.glPushMatrix();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT
            | GL11.GL_CURRENT_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_LINE_BIT);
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
    }

    static void endWorld() {
        GL11.glPopAttrib();
        GL11.glPopMatrix();
    }

    static void outline(Tessellator m, double x, double y, double z) {
        for (int i = 0; i < 4; i++) {
            double a = i % 2, b = i / 2;
            m.addVertex(x,y+a,z+b); m.addVertex(x+1,y+a,z+b);
            m.addVertex(x+a,y,z+b); m.addVertex(x+a,y+1,z+b);
            m.addVertex(x+a,y+b,z); m.addVertex(x+a,y+b,z+1);
        }
    }

    static void box(Tessellator m, double x, double y, double z, double a, double b, double c) {
        for (int i = 0; i < 2; i++) {
            double u = i == 0 ? x : a, v = i == 0 ? y : b, w = i == 0 ? z : c;
            m.addVertex(u,y,z); m.addVertex(u,b,z); m.addVertex(u,b,c); m.addVertex(u,y,c);
            m.addVertex(x,v,z); m.addVertex(a,v,z); m.addVertex(a,v,c); m.addVertex(x,v,c);
            m.addVertex(x,y,w); m.addVertex(a,y,w); m.addVertex(a,b,w); m.addVertex(x,b,w);
        }
    }
}
