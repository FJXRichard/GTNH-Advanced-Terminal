package local.gtnh.terminal.qa;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.PlayerSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEFluidStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fluids.Fluid;
import com.gtnewhorizon.structurelib.ConfigurationHandler;
import com.gtnewhorizon.structurelib.StructureLibAPI;
import com.gtnewhorizon.structurelib.alignment.constructable.ConstructableUtility;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.registry.GameRegistry;
import codechicken.nei.ItemQuantityField;
import codechicken.nei.ItemPanels;
import codechicken.nei.PanelWidget;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.NEIClientUtils;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.HeatingCoilLevel;
import gregtech.api.enums.ItemList;
import gregtech.api.interfaces.IItemContainer;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.util.GlassTier;
import gregtech.common.blocks.BlockCasings5;
import gregtech.common.tileentities.machines.multi.MTEElectricBlastFurnace;
import gtPlusPlus.xmod.gregtech.common.tileentities.machines.multi.storage.MTEPowerSubStation;
import gregtech.common.tileentities.machines.multi.MTEDistillationTower;
import local.gtnh.terminal.AdvancedTerminal;
import local.gtnh.terminal.ControllerProfile;
import local.gtnh.terminal.StructureTiers;
import local.gtnh.terminal.Settings;
import local.gtnh.terminal.TerminalContainer;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.ResourcePackRepository;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.init.Blocks;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C0BPacketEntityAction;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.IIcon;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidHandler;
import net.minecraftforge.oredict.OreDictionary;

/** Optional test mod. Only runs in a marked isolated client and its own named flat world. */
@Mod(modid="terminalvalidation", name="Terminal validation", version="1", dependencies="required-after:gtnhterminal")
public class TerminalValidation {
    private static final int QA_CASING_SLOT = 10, QA_COIL_SLOT = 11;
    private static final int QA_CASINGS = 4, QA_COILS = 5;
    private final boolean inventoryOnly = Boolean.getBoolean("terminal.validation.inventoryOnly");
    private final boolean legacyGui = Boolean.getBoolean("terminal.validation.legacyGui");
    private final boolean keepTheme = Boolean.getBoolean("terminal.validation.keepTheme");
    private final boolean captureIcon = Boolean.getBoolean("terminal.validation.captureIcon");
    private int furnaceX, furnaceY, furnaceZ, inventoryTicks;
    private final String runId = UUID.randomUUID().toString();
    private Path testSave;
    private volatile int stage;
    private boolean captured;
    private volatile int editedGlass;
    private int ticks;
    private int clientTicks, towerX, towerY, towerZ;
    private int aeX;
    private TileEntity wetHatch;
    private int themeIndex;
    private int fluidThemeIndex = -1;
    private volatile boolean controllerSynced;
    private volatile boolean controllerCleared;
    private volatile boolean tierSynced, fusionTierSynced;
    private int glassBeforeTier;
    private int projectionX, projectionZ, projectionTicks;
    private volatile boolean projectionCaptured;
    private volatile boolean movedBehind, rearCaptured, returnedFromRear;
    private int rearTicks;
    private boolean panelCaptured, layerCaptured;
    private AlignmentCases alignment;
    private int placedX, placedZ;
    private boolean projectionDone;
    private CleanroomCases cleanroom;
    private AirCases air;
    private ObstructionCases obstructions;
    private final VetoController projectionVeto = new VetoController();
    private volatile boolean verifiedVeto;
    private boolean sentVeto;
    private int afterVeto;

    public static class VetoController {
        boolean fired;
        @SubscribeEvent public void veto(BlockEvent.PlaceEvent event) {
            if (event.world.getBlock(event.x,event.y,event.z) == GregTechAPI.sBlockMachines) {
                event.setCanceled(true);
                fired = true;
            }
        }
    }
    private static final String[] THEME_PACKS = {
        "", "Modernity-GTNH-UI-2.9.X-7693280.zip", "Modernity-Dark-test.zip", "Modernity-2.9.x-fa35a3d.zip"
    };
    private static final String[] THEME_NAMES = {"vanilla", "modernity", "dark", "modernity-items"};
    private File directory;
    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        directory = Minecraft.getMinecraft().mcDataDir;
        if (new File(directory,".terminal-validation").isFile()) FMLCommonHandler.instance().bus().register(this);
    }
    @SubscribeEvent
    public void client(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (stage == 62) {
            try {
                if (obstructions.client(mc)) {
                    write("PASS obstruction checks");
                    stage = 10;
                }
            } catch (Throwable failure) { stage=-1; failure.printStackTrace(); write("FAIL "+failure); }
            return;
        }
        if (stage == 61) {
            try { air.client(mc); }
            catch (Throwable failure) { stage=-1; failure.printStackTrace(); write("FAIL "+failure); }
            return;
        }
        if (stage == 60) {
            try { cleanroom.client(mc); }
            catch (Throwable failure) { stage=-1; failure.printStackTrace(); write("FAIL "+failure); }
            return;
        }
        if (stage >= 41 && stage <= 48) {
            try {
                if (++projectionTicks > 1100) throw new AssertionError("projection timeout at " + stage);
                if (stage == 41 && projectionTicks > 12 && mc.thePlayer.getHeldItem() != null) {
                    if (!alignment.pickController()) return;
                    stage = 47;
                } else if (stage == 48) {
                    log("PASS world middle pick selected the built EBF and synchronized with server");
                    mc.playerController.sendUseItem(mc.thePlayer,mc.theWorld,mc.thePlayer.getHeldItem());
                    stage = 42;
                } else if (stage == 42 && mc.currentScreen instanceof local.gtnh.terminal.client.TerminalScreen) {
                    GuiButton other = button(mc.currentScreen, 12);
                    require(dragToSlot(ItemList.Machine_Multi_BlastFurnace.get(1), slotX(other), slotY(other)) == null
                        && button(mc.currentScreen,18).enabled,"projection model accepted at " + mc.currentScreen.width
                        + "x" + mc.currentScreen.height);
                    require(button(mc.currentScreen,18) != null, "NEI drop stays on home with direct projection");
                    clickButton(mc,18);
                    require(mc.currentScreen == null, "project closes terminal");
                    projectionTicks = 0;
                    stage = 43;
                } else if (stage == 43 && projectionTicks > 85) {
                    mc.ingameGUI.getChatGUI().clearChatMessages();
                    require(Arrays.stream(mc.gameSettings.keyBindings).noneMatch(k ->
                        k.getKeyDescription().equals("terminal.key.edit")), "no dedicated projection key");
                    require(mc.thePlayer.rayTrace(32,1f) != null && mc.thePlayer.rayTrace(32,1f).blockZ == projectionZ
                        && mc.thePlayer.rayTrace(32,1f).sideHit == 1, "projection aim " + mc.thePlayer.rayTrace(32,1f));
                    Object preview = ProjectionCases.view();
                    withShift(() -> {
                        ProjectionCases.call(preview,"aim");
                        require((boolean)ProjectionCases.call(preview,"floating"),"Shift ignores visible terrain");
                        projectionMouse(2,0);
                    });
                    require((boolean)ProjectionCases.field(preview,"inverted"),"Shift-middle inverts");
                    withShift(() -> projectionMouse(2,0));
                    ProjectionCases.call(preview,"aim");
                    require(!(boolean)ProjectionCases.call(preview,"floating")
                        && !(boolean)ProjectionCases.field(preview,"inverted"),"release restores support and second toggle restores orientation");
                    log("PASS Shift forces air over terrain, release restores support, inversion toggles");
                    projectionMouse(-1,120);
                    require((int)ProjectionCases.field(ProjectionCases.view(),"rotation")==0,"wheel over terrain preserves facing");
                    ProjectionCases.press(org.lwjgl.input.Keyboard.KEY_R,'r',false);
                    projectionMouse(2,0);
                    Class<?> view = local.gtnh.terminal.client.WorldProjection.class;
                    Field instance = view.getDeclaredField("INSTANCE");
                    instance.setAccessible(true);
                    ProjectionCases.press(org.lwjgl.input.Keyboard.KEY_TAB,'\t',false);
                    require((int)ProjectionCases.field(ProjectionCases.view(),"focus")==9,"first Tab under controller");
                    ProjectionCases.press(org.lwjgl.input.Keyboard.KEY_TAB,'\t',false);
                    log("PASS R rotates in world, surface wheel neutral, Tab visits under-controller then first corner");
                    local.gtnh.terminal.ProjectionShape shape = local.gtnh.terminal.ProjectionShape.read(mc.thePlayer.getHeldItem());
                    ProjectionCases.shapes(shape);
                    java.util.Set<net.minecraft.util.ChunkCoordinates> corners = new java.util.HashSet<>();
                    for (int i=1; i<=8; i++) corners.add(shape.anchor(ForgeDirection.EAST,true,i));
                    require(corners.size()==8, "eight distinct projection anchors");
                    net.minecraft.util.ChunkCoordinates corner = shape.anchor(ForgeDirection.EAST,true,1);
                    placedX = projectionX - corner.posX;
                    placedZ = projectionZ - corner.posZ - 1;
                    projectionMouse(1,0);
                    require(mc.currentScreen != null && !mc.currentScreen.doesGuiPauseGame()
                        && mc.currentScreen.getClass().getSimpleName().equals("ProjectionScreen"), "non-pausing editor over live world");
                    GuiScreen panel = mc.currentScreen;
                    require(isSelected(button(panel,10)) && !isSelected(button(panel,13)) && !isSelected(button(panel,14)),
                        "only mirror indicates state, both placement buttons are actions");
                    int width = panel.width, height = panel.height;
                    panel.setWorldAndResolution(mc,320,240);
                    for (int i = 0; i < 19; i++) {
                        GuiButton b = button(panel,i);
                        require(b != null && b.xPosition > 160 && b.yPosition >= 0 && b.xPosition+b.width <= 320
                            && b.yPosition+b.height <= 240, "editor controls stay beside crosshair at minimum GUI size");
                    }
                    panel.setWorldAndResolution(mc,width,height);
                    clickButton(mc,12);
                    require(mc.currentScreen == null, "resume following without canceling projection");
                    projectionMouse(1,0);
                    panel = mc.currentScreen;
                    clickButton(mc,3); clickButton(mc,3); clickButton(mc,3);
                    // Three blocks up the back wall still supports a corner. Above its top there must be no support.
                    Field support = view.getDeclaredField("support");
                    support.setAccessible(true);
                    Object checked = support.get(instance.get(null));
                    require(checked != null && button(panel,14).enabled, "accept visible lateral support at wall height");
                    Field hit = checked.getClass().getDeclaredField("hit");
                    hit.setAccessible(true);
                    net.minecraft.util.MovingObjectPosition point = (net.minecraft.util.MovingObjectPosition)hit.get(checked);
                    require(point.blockY == 163 && point.blockZ == projectionZ+3 && point.sideHit == ForgeDirection.NORTH.ordinal()
                        && mc.theWorld.getBlock(point.blockX,point.blockY,point.blockZ) == GregTechAPI.sBlockCasings1,
                        "actual casing face used as support: " + point);
                    clickButton(mc,3); clickButton(mc,3);
                    require(!button(panel,13).enabled && !button(panel,14).enabled, "support mode requires a face");
                    clickButton(mc,56);
                    require(isSelected(button(panel,56)) && button(panel,13).enabled && button(panel,14).enabled,
                        "floating mode can lift controller away from support");
                    clickButton(mc,56);
                    log("PASS visible side support and explicit switch to floating above the wall");
                    clickButton(mc,11);
                    clickButton(mc,1); clickButton(mc,3); clickButton(mc,5);
                    pose(placedX+1,161,placedZ+2);
                    clickButton(mc,11);
                    pose(placedX,160,placedZ+1);
                    clickButton(mc,7);
                    pose(placedX,160,placedZ+1);
                    clickButton(mc,6);
                    clickButton(mc,9); clickButton(mc,8);
                    clickButton(mc,10); clickButton(mc,10);
                    pose(placedX,160,placedZ+1);
                    clickButton(mc,4);
                    pose(placedX,160,placedZ);
                    require(button(panel,14).enabled, "nudge re-acquires a visible support face");
                    log("12-block projected corner, controller " + placedX + ",160," + placedZ);
                    ProjectionCases.layers(mc);
                    stage = 44;
                } else if (stage == 44 && layerCaptured && !panelCaptured && button(mc.currentScreen,33) != null) {
                    clickButton(mc,33);
                    stage = 46;
                } else if (stage == 46) {
                    if (alignment.tick(placedX,placedZ)) stage = 44;
                } else if (stage == 44 && panelCaptured && !projectionCaptured && mc.currentScreen != null) {
                    clickButton(mc,15);
                    require(mc.currentScreen == null, "close editor to walk without unpinning");
                    pose(placedX,160,placedZ);
                } else if (stage == 44 && movedBehind && !rearCaptured
                    && mc.thePlayer.posX < projectionX - 8 && ++rearTicks == 10) {
                    require(mc.currentScreen == null, "movement keeps first-person world control");
                    ProjectionCases.single();
                    pose(placedX,160,placedZ);
                    projectionMouse(1,0);
                    require(mc.currentScreen != null && button(mc.currentScreen,14).enabled,
                        "reopened panel finds support from the rear");
                    pose(placedX,160,placedZ);
                } else if (stage == 44 && rearCaptured && !sentVeto && mc.currentScreen != null) {
                    clickButton(mc,15);
                } else if (stage == 44 && returnedFromRear && mc.thePlayer.posZ < projectionZ - 10 && !sentVeto) {
                    pose(placedX,160,placedZ);
                    log("PASS pinned position survives real server-side player movement behind machine and back");
                    sentVeto = true;
                    mc.thePlayer.rotationYaw += 95;
                    projectionMouse(1,0);
                    shiftRightClick();
                    require(!button(mc.currentScreen,13).enabled && !button(mc.currentScreen,14).enabled,
                        "place buttons disabled during pending request");
                    clickButton(mc,15);
                    projectionMouse(-1,120);
                    projectionMouse(1,0);
                    pose(placedX,160,placedZ);
                } else if (stage == 44 && verifiedVeto && ++afterVeto == 20) {
                    log("Retry after rollback, aimed at " + mc.thePlayer.rayTrace(32,1f) + ", client air: "
                        + mc.theWorld.isAirBlock(placedX,160,placedZ));
                    pose(placedX,160,placedZ);
                    require(mc.theWorld.isAirBlock(placedX,160,placedZ), "client resynchronized after rejected placement");
                    log("PASS pinned world panel, nudge, pivot, restore, turn away, single pending request and failed placement retry");
                    mc.thePlayer.rotationYaw -= 95;
                    ProjectionCases.single();
                    Object projection = ProjectionCases.view();
                    for (int n=0; n<10 && (int)ProjectionCases.field(projection,"focus") != 9; n++)
                        ProjectionCases.call(projection,"cycle",1);
                    withShift(() -> projectionMouse(2,0));
                    pose(placedX,163,placedZ);
                    stage = 45;
                    shiftRightClick();
                    require(mc.currentScreen == null, "Shift + right-click places without reopening controls");
                }
            } catch (Throwable failure) { stage = -1; failure.printStackTrace(); write("FAIL " + failure); }
            return;
        }
        if (stage >= 19 && stage <= 22 && ++clientTicks > 300) {
            write("FAIL dismantle confirmation timed out at stage " + stage);
            stage = -1;
        }
        if (stage == 19 && fluidDialog(mc) && (fluidThemeIndex < 0 || captured) && fluidThemeIndex < (keepTheme ? 0 : 2)) {
            fluidThemeIndex++;
            if (!keepTheme) selectTheme(mc, fluidThemeIndex);
            nextCapture(19);
        } else if (stage == 19 && captured && fluidDialog(mc)) {
            clientTicks = 0;
            stage = 20;
            clickButton(mc, 0);
        } else if (stage == 21 && fluidDialog(mc) && clientTicks > 8) {
            clientTicks = 0;
            stage = 22;
            clickButton(mc, 1);
        }
        if (stage == 3 && mc.theWorld != null) {
            stage = 4;
            mc.theWorld.sendQuittingDisconnectingPacket();
            mc.loadWorld(null);
            mc.displayGuiScreen(new GuiMainMenu());
            return;
        }
        boolean menu = mc.currentScreen instanceof GuiMainMenu || (mc.currentScreen != null
            && "lumien.custommainmenu.gui.GuiCustom".equals(mc.currentScreen.getClass().getName()));
        if ((stage == 0 || stage == 4) && menu) {
            try {
                if (stage == 0) {
                    String prefix = System.getProperty("terminal.validation.world", "Terminal-validation");
                    if (!prefix.matches("[A-Za-z0-9_-]{1,80}")) throw new IllegalArgumentException("invalid QA save prefix");
                    Path saves = Files.createDirectories(directory.toPath().resolve("saves"));
                    testSave = Files.createTempDirectory(saves, prefix + "-").toRealPath();
                    Files.write(testSave.resolve(".terminal-validation-owner"), runId.getBytes(StandardCharsets.UTF_8));
                }
                require(ownsSave(testSave), "QA save ownership");
            } catch (Exception | AssertionError problem) {
                write("FAIL cannot prepare isolated QA save: " + problem);
                stage = -1;
                return;
            }
            stage = legacyGui ? 31 : inventoryOnly ? 25 : stage == 0 ? 1 : 5;
            String world = testSave.getFileName().toString();
            mc.launchIntegratedServer(world, world, new WorldSettings(12345, WorldSettings.GameType.SURVIVAL,
                false,false,WorldType.FLAT).enableCommands());
            return;
        }
        if (stage == 32 && mc.thePlayer != null && mc.thePlayer.getHeldItem() != null
            && mc.thePlayer.getHeldItem().getItem() == AdvancedTerminal.ITEM) {
            mc.displayGuiScreen(new GuiInventory(mc.thePlayer));
            mc.displayGuiScreen(null);
            mc.playerController.sendUseItem(mc.thePlayer, mc.theWorld, mc.thePlayer.getHeldItem());
            clientTicks = 0;
            stage = 33;
            return;
        }
        if (stage == 33) {
            if (mc.currentScreen instanceof local.gtnh.terminal.client.TerminalScreen && ++clientTicks > 15) {
                clickButton(mc, 12);
                require(optionCount(mc.currentScreen) > 0, "legacy channel list is available");
                clickButton(mc, 13);
                GuiButton other = button(mc.currentScreen, 12);
                int x = slotX(other), y = slotY(other);
                ItemStack controller = ItemList.Machine_Multi_BlastFurnace.get(1);
                require(dragToSlot(controller.copy(), x, y) == null, "legacy NEI drag");
                click(mc, x, y, 1);
                require(ControllerProfile.selected(mc.thePlayer.getHeldItem()) == null, "legacy clear");
                write("PASS legacy inventory, terminal GUI, channel list, NEI drop and clear");
                stage = 10;
            }
            return;
        }
        if (stage >= 26 && stage <= 28) {
            checkConstructionInventory(mc);
            return;
        }
        if (stage == 29 && ++clientTicks > 120) {
            write("FAIL did not capture the terminal in the backpack");
            stage = -1;
            return;
        }
        if (stage >= 6 && stage <= 16 && stage != 10 && stage != 11 && ++clientTicks > 240) {
            write("FAIL client timed out at stage "+stage+" screen "+mc.currentScreen);
            stage = 10;
        }
        if (stage == 6 && mc.thePlayer != null && mc.thePlayer.getHeldItem()!=null
                && mc.theWorld.getTileEntity(towerX,towerY,towerZ) instanceof IGregTechTileEntity) {
            mc.playerController.onPlayerRightClick(mc.thePlayer,mc.theWorld,mc.thePlayer.getHeldItem(),
                towerX,towerY,towerZ,2,Vec3.createVectorHelper(towerX+.5,towerY+.5,towerZ));
            stage=7; clientTicks=0;
        } else if (stage == 7 && clientTicks > 10) {
            useNativeCopy(mc);
            stage = 12;
            clientTicks = 0;
        } else if (stage == 12 && Settings.channel(mc.thePlayer.getHeldItem(), "item_pipe") == 5
                && Settings.channel(mc.thePlayer.getHeldItem(), "pipe") == 3
                && Settings.channel(mc.thePlayer.getHeldItem(), Settings.GLASS) == 2) {
            log("PASS native NEI C copy sends and synchronizes glass, pipe, item pipe and coil channels");
            mc.ingameGUI.getChatGUI().clearChatMessages();
            mc.playerController.sendUseItem(mc.thePlayer,mc.theWorld,mc.thePlayer.getHeldItem());
            nextCapture(8);
        } else if (stage == 8 && captured && mc.thePlayer.openContainer instanceof TerminalContainer
                && mc.currentScreen instanceof local.gtnh.terminal.client.TerminalScreen) {
            require(button(mc.currentScreen, 12).width == 284, "300-pixel panel with eight-pixel margins");
            require(button(mc.currentScreen, 10) == null && button(mc.currentScreen, 11) == null
                && !button(mc.currentScreen,18).enabled, "materials are separate and empty projection is disabled");
            clickButton(mc,12);
            require(!button(mc.currentScreen,10).enabled && buttonIcon(button(mc.currentScreen,40)) != null
                && buttonIcon(button(mc.currentScreen,41)) != null, "materials show coil and glass icons without a controller");
            clickButton(mc,40);
            require(optionCount(mc.currentScreen) > 1, "open coil list");
            require(isSelected(button(mc.currentScreen,42)) && !isSelected(button(mc.currentScreen,40)),
                "highlight the copied coil instead of the default");
            clickButton(mc,13);
            require(button(mc.currentScreen,11) != null,"back from coil returns to materials");
            clickButton(mc,13);
            checkControllerSlot(mc);
            nextCapture(24);
        } else if (stage == 24 && captured && controllerSynced) {
            clickButton(mc,Settings.REPLACE);
            stage = 50;
            clientTicks = 0;
        } else if (stage >= 50 && stage <= 54) {
            if (++clientTicks > 180) { write("FAIL operation sync stage " + stage); stage = -1; return; }
            if (((TerminalContainer)mc.thePlayer.openContainer).pendingActions > 0 || clientTicks < 4) return;
            Settings state = new Settings(mc.thePlayer.getHeldItem());
            int[] actions = {Settings.REPLACE, Settings.DISMANTLE, Settings.BUILD, Settings.SPEED+1, Settings.SPEED};
            int action = actions[stage-50];
            require(action >= Settings.SPEED ? state.buildMode.ordinal()==action-Settings.SPEED : state.operation()==action,
                "explicit operation or speed acknowledged " + action);
            require(button(mc.currentScreen,Settings.SPEED).visible == (state.operation()==Settings.BUILD),
                "unrelated speed controls hidden during replacement and dismantling");
            require(button(mc.currentScreen,4).visible == (state.operation()==Settings.BUILD)
                && isSelected(button(mc.currentScreen,state.operation()))
                && button(mc.currentScreen,18).enabled && !isSelected(button(mc.currentScreen,18)),
                "active operation and relevant controls match the synchronized item");
            if (stage == 50) {
                openReplacementTier(mc);
                nextCapture(55);
                return;
            }
            if (stage < 54) {
                clickButton(mc,actions[++stage-50]);
                clientTicks = 0;
                return;
            }
            log("PASS mutually exclusive operation tabs, speed presets and server synchronization");
            selectSecondTier(mc);
            clientTicks = 0;
            stage = 34;
        } else if (stage == 55 || stage == 56) {
            if (++clientTicks > 180) { write("FAIL tier selection sync "+stage); stage=-1; return; }
            if (!captured) return;
            if (stage == 55) {
                clickButton(mc,45);
                nextCapture(56);
            } else if (fusionTierSynced) {
                checkReplacementTier(mc);
                clickButton(mc,Settings.DISMANTLE);
                stage = 51;
                clientTicks = 0;
            }
        } else if (stage == 34 && tierSynced) {
            log("PASS selected tier synchronized to server");
            ControllerCases.pickFromNei(mc,ItemList.Distillation_Tower.get(1));
            clickButton(mc,12);
            require(optionCount(mc.currentScreen)==0 && isSelected(button(mc.currentScreen,10)),
                "no adjustable parts must stay empty after switching controller");
            nextCapture(57);
        } else if (stage == 57 && captured) {
            finishControllerSlot(mc);
            clientTicks = 0;
            stage = 30;
        } else if (stage == 30 && controllerCleared) {
            clickButton(mc,12);
            clickButton(mc,41);
            nextCapture(13);
        } else if ((stage == 24 || stage == 30 || stage == 34 || stage == 57) && ++clientTicks > 240) {
            write("FAIL controller slot change did not synchronize to server");
            stage = -1;
        } else if (stage == 13 && captured) {
            clickButton(mc, 41);
            nextCapture(14);
        } else if (stage == 14 && captured) {
            require(buttonIcon(button(mc.currentScreen, 40)) != null, "glass model has an item thumbnail");
            clickButton(mc, 40);
            editedGlass = Settings.channel(mc.thePlayer.getHeldItem(), Settings.GLASS);
            require(editedGlass > 0 && editedGlass != 2, "select specific glass in the second dropdown");
            require(button(mc.currentScreen,11) != null && buttonIcon(button(mc.currentScreen,41)) != null,
                "glass selection returns to materials with current icon");
            clickButton(mc,41);
            require(isSelected(button(mc.currentScreen,41)), "show selected glass voltage");
            clickButton(mc,41);
            require(isSelected(button(mc.currentScreen,40)), "show selected glass model");
            escapeMenu(mc.currentScreen);
            require(button(mc.currentScreen,11) == null, "Esc from glass model keeps the voltage page");
            escapeMenu(mc.currentScreen);
            require(button(mc.currentScreen,11) != null, "Esc from voltage goes back to materials");
            nextCapture(15);
        } else if (stage == 15 && captured) {
            clickOtherChannel(mc, "物品管道方块");
            nextCapture(16);
        } else if (stage == 16 && captured) {
            require(button(mc.currentScreen, 42).height == 24
                && button(mc.currentScreen, 43).yPosition - button(mc.currentScreen, 42).yPosition == 25
                && button(mc.currentScreen, 48).visible && button(mc.currentScreen, 49) == null,
                "nine 24-pixel selection buttons fit above the footer");
            GuiButton lastRow = button(mc.currentScreen, 48);
            GuiButton pageDown = button(mc.currentScreen, 15);
            int panelTop = button(mc.currentScreen, 13).yPosition - 5;
            require(pageDown.yPosition - lastRow.yPosition - lastRow.height == 6
                && panelTop + 280 - pageDown.yPosition - pageDown.height == 12,
                "pagination has clearance above and below");
            require(buttonIcon(button(mc.currentScreen, 40)) == null, "machine default has no item thumbnail");
            require(buttonIcon(button(mc.currentScreen, 42)).isItemEqual(new ItemStack(GregTechAPI.sBlockCasings11, 1, 1)),
                "item pipe row resolves the actual block and metadata");
            checkCompactOptions(mc);
            clickButton(mc, 42);
            require(Settings.channel(mc.thePlayer.getHeldItem(), "item_pipe") == 2, "select a different item-pipe tier");
            checkFarmMenus(mc);
            clickButton(mc, 13);
            mc.playerController.sendEnchantPacket(mc.thePlayer.openContainer.windowId,1);
            stage=9; clientTicks=0;
        } else if (stage == 9 && mc.thePlayer.openContainer instanceof TerminalContainer
                && new Settings(mc.thePlayer.getHeldItem()).coil == 2
                && Settings.channel(mc.thePlayer.getHeldItem(), Settings.GLASS) == editedGlass
                && Settings.channel(mc.thePlayer.getHeldItem(), "item_pipe") == 2
                && Settings.channel(mc.thePlayer.getHeldItem(), "if_tier") == 2
                && Settings.channel(mc.thePlayer.getHeldItem(), "if_upgrade") == 1
                && Settings.channel(mc.thePlayer.getHeldItem(), "show_error") == 1) {
            log("PASS grouped farm tier controls and hidden copied channels survive server synchronization");
            mc.thePlayer.closeScreen();
            require(NEIClientConfig.hasSMPCounterPart(), "NEI server handshake");
            ItemStack prepared = ItemQuantityField.prepareStackWithQuantity(new ItemStack(AdvancedTerminal.ITEM), 1);
            require(prepared != null && prepared.getItem() == AdvancedTerminal.ITEM, "NEI quantity conversion");
            NEIClientUtils.giveStack(prepared, 1);
            stage = 11;
            clientTicks = 0;
        } else if (stage == 11) {
            if (++clientTicks > 160) {
                write("FAIL NEI give packet did not yield a terminal");
                stage = 10;
                return;
            }
            int terminals = 0;
            for (ItemStack stack : mc.thePlayer.inventory.mainInventory) {
                if (stack != null && stack.getItem() == AdvancedTerminal.ITEM) terminals += stack.stackSize;
            }
            if (terminals < 2) return;
            log("PASS NEI server-backed give and inventory synchronization");
            log("PASS controller projection, real client settings screen, button and server response");
            if (new File(directory, ".terminal-theme-validation").isFile()) {
                selectTheme(mc);
                mc.playerController.sendUseItem(mc.thePlayer, mc.theWorld, mc.thePlayer.getHeldItem());
                nextCapture(18);
            } else {
                write("PASS");
                stage=10;
            }
        } else if (stage == 18) {
            if (captured) {
                if (++themeIndex == THEME_PACKS.length) {
                    log("PASS terminal rendered with vanilla, Modernity UI, Dark UI and Modernity item textures");
                    write("PASS");
                    stage = 10;
                } else {
                    selectTheme(mc);
                    if (themeIndex == 2) {
                        clickButton(mc, 12);
                    } else if (themeIndex == 3) {
                        clickButton(mc, 40);
                    }
                    nextCapture(18);
                }
            } else if (++clientTicks > 240) {
                write("FAIL theme screen did not open");
                stage = 10;
            }
        } else if (stage==10 || stage==-1) {
            mc.shutdown();
        }
    }
    static void pose(int x,int y,int z) throws Exception {
        Class<?> view = local.gtnh.terminal.client.WorldProjection.class;
        Field singleton = view.getDeclaredField("INSTANCE");
        singleton.setAccessible(true);
        Object current = singleton.get(null);
        Field locked = view.getDeclaredField("locked");
        locked.setAccessible(true);
        require(locked.getBoolean(current), "projection stays pinned");
        Method coordinate = view.getDeclaredMethod("coordinate",int.class);
        coordinate.setAccessible(true);
        require((int)coordinate.invoke(current,0)==x && (int)coordinate.invoke(current,1)==y
            && (int)coordinate.invoke(current,2)==z, "pinned coordinates " + x + " " + y + " " + z);
    }

    // The isolated 2.9.3 client uses LWJGL3ify. Scope the modifier to this single Forge
    // event without editing the native SDL buffer or sending input to the user's desktop.
    interface ShiftAction { void run() throws Exception; }
    static void withShift(ShiftAction action) throws Exception {
        Field keys = Class.forName("org.lwjglx.input.Keyboard").getField("sdlKeyPressedArray");
        Object saved = keys.get(null);
        Method code = Class.forName("org.lwjglx.input.KeyCodes").getDeclaredMethod("lwjglToSdlScancode",int.class);
        code.setAccessible(true);
        int index = (int)code.invoke(null,org.lwjgl.input.Keyboard.KEY_LSHIFT);
        try {
            keys.set(null,java.nio.ByteBuffer.allocate(1024).put(index,(byte)1));
            require(GuiScreen.isShiftKeyDown(),"Shift modifier available");
            action.run();
        } finally { keys.set(null,saved); }
    }

    static void shiftRightClick() throws Exception {
        withShift(() -> {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.currentScreen == null) projectionMouse(1,0);
            else click(mc,mc.currentScreen.width/2,mc.currentScreen.height/2,1);
        });
    }

    static void projectionMouse(int button, int wheel) throws Exception {
        net.minecraftforge.client.event.MouseEvent event = new net.minecraftforge.client.event.MouseEvent();
        for (String key : new String[]{"button", "buttonstate", "dwheel"}) {
            Field f = event.getClass().getField(key);
            f.setAccessible(true);
            if (key.equals("buttonstate")) f.setBoolean(event, true);
            else f.setInt(event, key.equals("button") ? button : wheel);
        }
        require(MinecraftForge.EVENT_BUS.post(event), "projection captures input");
    }

    private void selectTheme(Minecraft mc) {
        selectTheme(mc, themeIndex);
    }

    private void selectTheme(Minecraft mc, int index) {
        ResourcePackRepository repository = mc.getResourcePackRepository();
        String name = THEME_PACKS[index];
        if (name.isEmpty()) {
            repository.func_148527_a(Collections.emptyList());
        } else {
            ResourcePackRepository.Entry selected = null;
            for (Object entry : repository.getRepositoryEntriesAll()) {
                ResourcePackRepository.Entry pack = (ResourcePackRepository.Entry) entry;
                if (name.equals(pack.getResourcePackName())) selected = pack;
            }
            require(selected != null, "loaded resource pack " + name);
            repository.func_148527_a(Collections.singletonList(selected));
        }
        mc.refreshResources();
    }
    private void nextCapture(int value) {
        captured = false;
        clientTicks = 0;
        stage = value;
    }
    private static void useNativeCopy(Minecraft mc) {
        ItemStack profile = mc.thePlayer.getHeldItem().copy();
        Settings.setChannel(profile, Settings.GLASS, 2);
        Settings.setChannel(profile, Settings.COIL, 2);
        Settings.setChannel(profile, "item_pipe", 5);
        Settings.setChannel(profile, "pipe", 3);
        Settings.setChannel(profile, "if_tier", 4);
        Settings.setChannel(profile, "if_upgrade", 1);
        Settings.setChannel(profile, "show_error", 1);
        try {
            Class.forName("blockrenderer6343.client.utils.BRUtil").getMethod("copyToHologram", ItemStack.class)
                .invoke(null, profile);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("NEI C handler", e);
        }
    }
    private static void click(Minecraft mc, int x, int y) {
        click(mc, x, y, 0);
    }

    static void click(Minecraft mc, int x, int y, int button) {
        GuiScreen screen = mc.currentScreen;
        for (Method method : screen.getClass().getDeclaredMethods()) {
            if (method.getReturnType() != void.class
                || !Arrays.equals(method.getParameterTypes(), new Class<?>[]{int.class, int.class, int.class})) continue;
            try {
                method.setAccessible(true);
                method.invoke(screen, x, y, button);
                return;
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("terminal GUI click", e);
            }
        }
        throw new AssertionError("terminal GUI click method");
    }

    static void clickButton(Minecraft mc, int id) {
        GuiButton button = button(mc.currentScreen, id);
        require(button != null && button.visible, "visible terminal button " + id);
        if (fluidDialog(mc)) {
            for (Method method : mc.currentScreen.getClass().getDeclaredMethods()) {
                if (!Arrays.equals(method.getParameterTypes(), new Class<?>[]{GuiButton.class})) continue;
                try {
                    method.setAccessible(true);
                    method.invoke(mc.currentScreen, button);
                    return;
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError("dismantle dialog button", e);
                }
            }
            throw new AssertionError("dismantle dialog action method");
        }
        click(mc, button.xPosition + button.width / 2, button.yPosition + button.height / 2);
    }

    static void escapeMenu(GuiScreen screen) {
        for (Method method : screen.getClass().getDeclaredMethods()) {
            if (!Arrays.equals(method.getParameterTypes(), new Class<?>[]{char.class, int.class})) continue;
            try {
                method.setAccessible(true);
                method.invoke(screen, (char)0, org.lwjgl.input.Keyboard.KEY_ESCAPE);
                return;
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("dispatch escape to terminal", e);
            }
        }
        throw new AssertionError("terminal keyboard handler");
    }

    static boolean isSelected(GuiButton button) {
        try {
            Field selected = button.getClass().getDeclaredField("selected");
            selected.setAccessible(true);
            return selected.getBoolean(button);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("read active option", e);
        }
    }

    private static void checkCompactOptions(Minecraft mc) {
        GuiScreen screen = mc.currentScreen;
        int width = screen.width;
        int height = screen.height;
        screen.setWorldAndResolution(mc, 320, 240);
        try {
            GuiButton first = button(screen, 40);
            GuiButton ninth = button(screen, 48);
            require(first.width == 199 && first.height == 17 && ninth.visible
                && button(screen, 15).yPosition + button(screen, 15).height <= 218,
                "nine rows and their controls fit in the scaled 210 by 196 panel above NEI");
            clickButton(mc, 15);
            require(buttonIcon(button(screen, 40)) != null, "compact page-down click reaches the next page");
            clickButton(mc, 14);
            require(buttonIcon(button(screen, 40)) == null, "compact page-up click returns to machine default");
        } finally {
            screen.setWorldAndResolution(mc, width, height);
        }
    }

    private void checkControllerSlot(Minecraft mc) {
        ControllerCases.missingDefinition();
        GuiButton other = button(mc.currentScreen, 12);
        int x = slotX(other), y = slotY(other);
        ItemStack held = mc.thePlayer.getHeldItem();
        int originalGlass = Settings.channel(held, Settings.GLASS);
        ItemStack furnace = ItemList.Machine_Multi_BlastFurnace.get(1);
        click(mc, x, y);
        require(button(mc.currentScreen, 12) != null, "empty controller slot stays on the main page");
        require(dragToSlot(furnace.copy(), x, y) == null, "NEI finishes its virtual drag");
        require(ControllerProfile.selected(held).isItemEqual(furnace)
            && ControllerProfile.channels(furnace).contains(Settings.COIL)
            && !ControllerProfile.channels(furnace).contains(Settings.HEIGHT)
            && button(mc.currentScreen,18) != null, "furnace stays on home screen");
        require(mc.thePlayer.inventory.getItemStack() == null
            && Settings.channel(held, Settings.GLASS) == originalGlass, "virtual drag preserves cursor and channel settings");
        try {
            click(mc,x,y,2);
            require(ItemPanels.itemPanel.draggedStack != null && ItemPanels.itemPanel.draggedStack.isItemEqual(furnace)
                && mc.thePlayer.inventory.getItemStack() == null && ControllerProfile.selected(held).isItemEqual(furnace),
                "middle pick on selected icon only creates an NEI preview");
            log("PASS middle click on controller slot preserves selection and inventory");
        } finally {
            ItemPanels.itemPanel.draggedStack = null;
        }
    }

    private void openReplacementTier(Minecraft mc) {
        GuiButton other = button(mc.currentScreen,12);
        int x=slotX(other), y = slotY(other);
        ItemStack held = mc.thePlayer.getHeldItem();
        glassBeforeTier = Settings.channel(held,Settings.GLASS);
        require(dragToSlot(controllerNamed("MTEDEFusionCrafter"),x,y)==null,"drag fusion crafter");
        clickButton(mc,25);
        require(optionCount(mc.currentScreen)==6 && isSelected(button(mc.currentScreen,40)),
            "preserve tier by default plus five native tiers");
    }

    private void checkReplacementTier(Minecraft mc) {
        GuiButton other = button(mc.currentScreen,12);
        int x=slotX(other), y = slotY(other);
        ItemStack held = mc.thePlayer.getHeldItem();
        require(Settings.channel(held,ControllerProfile.TIER)==5,"fusion T5 on client and server");
        clickButton(mc,25);
        require(isSelected(button(mc.currentScreen,45)), "T5 checkmark");
        for (int tier : new int[]{1,0}) {
            clickButton(mc,40+tier);
            require(Settings.channel(held,ControllerProfile.TIER)==tier && button(mc.currentScreen,18)!=null,
                "explicit tier selection returns home "+tier);
            clickButton(mc,25);
            require(isSelected(button(mc.currentScreen,40+tier)), "tier checkmark "+tier);
        }
        clickButton(mc,13);
        require(dragToSlot(ItemList.Machine_Multi_BlastFurnace.get(1),x,y)==null
            && Settings.channel(held,Settings.GLASS)==glassBeforeTier,"restore EBF, keep independent glass");
        log("PASS replacement selector: keep, T5 and explicit T1; component channels preserved");
    }

    private void selectSecondTier(Minecraft mc) {
        GuiButton other = button(mc.currentScreen, 12);
        int x = slotX(other), y = slotY(other);
        click(mc, x, y);
        require(optionCount(mc.currentScreen) == 1, "left-click on the home slot opens the selected machine");
        clickButton(mc, 13);
        clickButton(mc, 12);
        require(optionCount(mc.currentScreen)==1 && buttonIcon(button(mc.currentScreen,40))!=null, "machine-specific material");
        clickButton(mc,11);
        require(optionCount(mc.currentScreen) > 9, "other structures still opens the general list with a selected machine");
        clickButton(mc,10);
        require(optionCount(mc.currentScreen)==1,"machine tab returns to only applicable materials");
        clickButton(mc, 13);
        ItemStack macerator = controllerNamed("MTEIndustrialMacerator");
        require(dragToSlot(macerator.copy(), x, y) == null, "drop tiered controller");
        clickButton(mc,25);
        require(optionCount(mc.currentScreen) == 2, "two structural choices");
        require(isSelected(button(mc.currentScreen,40)) && !isSelected(button(mc.currentScreen,41)),
            "default structural tier is selected");
        clickButton(mc, 41);
        require(Settings.channel(mc.thePlayer.getHeldItem(), ControllerProfile.TIER) == 2, "choose T2");
        require(button(mc.currentScreen,18) != null, "tier goes back to projection homepage");
    }

    private void finishControllerSlot(Minecraft mc) {
        clickButton(mc,11);
        require(optionCount(mc.currentScreen)>9,"all materials only on request");
        clickButton(mc,10);
        require(optionCount(mc.currentScreen)==0,"switch back to no adjustable parts");
        clickButton(mc,13);
        GuiButton other = button(mc.currentScreen, 12);
        int x = slotX(other), y = slotY(other);
        click(mc,x,y);
        require(optionCount(mc.currentScreen)==0,"controller icon also opens filtered materials");
        clickButton(mc,13);
        log("PASS tower has no adjustable parts, All is opt-in for selected machines");
        ItemStack tower = ItemList.MegaDistillationTower.get(1);
        ItemStack held = mc.thePlayer.getHeldItem();
        require(dragToSlot(tower.copy(), x, y) == null
            && Settings.channel(held, ControllerProfile.TIER) == 0
            && ControllerProfile.selected(held).isItemEqual(tower)
            && ControllerProfile.channels(tower).contains(Settings.HEIGHT)
            && !ControllerProfile.channels(tower).contains(Settings.COIL)
            && button(mc.currentScreen,26).visible, "switching controller refreshes dimension settings");
        clickButton(mc,26);
        require(optionCount(mc.currentScreen)==1,"tower lists only height, not coil in dimensions");
        clickButton(mc,40);
        while (button(mc.currentScreen,15).enabled) clickButton(mc,15);
        clickOtherChannel(mc, "输入频道值");
        require(button(mc.currentScreen,16) != null, "manual dimension editor");
        try {
            Field field = mc.currentScreen.getClass().getDeclaredField("number");
            field.setAccessible(true);
            ((net.minecraft.client.gui.GuiTextField)field.get(mc.currentScreen)).setText("3a");
            clickButton(mc,16);
            require(button(mc.currentScreen,16) != null && Settings.channel(held, Settings.HEIGHT) == 0,
                "invalid height has no effect");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("enter dimension", e);
        }
        escapeMenu(mc.currentScreen);
        require(!button(mc.currentScreen,15).enabled, "Esc restores last page of height options");
        escapeMenu(mc.currentScreen);
        clickButton(mc, 13);
        click(mc, x, y, 1);
        require(ControllerProfile.selected(held) == null && button(mc.currentScreen, 12) != null,
            "right-click clears the home slot and stays on the main page");
        clickButton(mc, 12);
        clickButton(mc, 15);
        try {
            Field offset = mc.currentScreen.getClass().getDeclaredField("offset");
            offset.setAccessible(true);
            require(offset.getInt(mc.currentScreen) == 9, "machine channel pages advance by nine");
            clickButton(mc,40);
            escapeMenu(mc.currentScreen);
            require(offset.getInt(mc.currentScreen) == 9, "return from a material restores the exact page");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("read controller page", e);
        }
        clickButton(mc, 13);
        log("PASS home controller slot accepts NEI drags, left-click opens, right-click clears, and other channels page independently");
    }

    // The 284-pixel materials row scales with the terminal. Target the actual center of the icon.
    static int slotX(GuiButton row) { return row.xPosition + Math.round(12f*row.width/284); }
    static int slotY(GuiButton row) { return row.yPosition - Math.round(52f*row.width/284); }

    static ItemStack dragToSlot(ItemStack drag, int x, int y) {
        try {
            Method click = PanelWidget.class.getDeclaredMethod("handleDraggedClick", int.class, int.class, int.class);
            click.setAccessible(true);
            ItemPanels.itemPanel.draggedStack = drag;
            require((Boolean) click.invoke(ItemPanels.itemPanel, x, y, 0), "NEI handles controller dropped in slot");
            return ItemPanels.itemPanel.draggedStack;
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("dispatch NEI drag to terminal", e);
        } finally {
            ItemPanels.itemPanel.draggedStack = null;
        }
    }

    static GuiButton button(GuiScreen screen, int id) {
        for (Object entry : screenButtons(screen)) {
            if (entry instanceof GuiButton && ((GuiButton) entry).id == id) return (GuiButton) entry;
        }
        return null;
    }

    private static ItemStack buttonIcon(GuiButton button) {
        try {
            Field icon = button.getClass().getDeclaredField("icon");
            icon.setAccessible(true);
            return (ItemStack) icon.get(button);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("read button item thumbnail", e);
        }
    }

    static List<?> screenButtons(GuiScreen screen) {
        for (Field field : GuiScreen.class.getDeclaredFields()) {
            if (!List.class.isAssignableFrom(field.getType())) continue;
            try {
                field.setAccessible(true);
                List<?> entries = (List<?>) field.get(screen);
                if (entries != null && !entries.isEmpty() && entries.get(0) instanceof GuiButton) return entries;
            } catch (IllegalAccessException e) {
                throw new AssertionError("read terminal buttons", e);
            }
        }
        throw new AssertionError("find terminal buttons");
    }

    private static void clickOtherChannel(Minecraft mc, String label) {
        GuiScreen screen = mc.currentScreen;
        while (true) {
            for (Object entry : screenButtons(screen)) {
                GuiButton row = (GuiButton) entry;
                if (row.visible && row.displayString.startsWith(label)) {
                    clickButton(mc, row.id);
                    return;
                }
            }
            GuiButton next = button(screen, 15);
            if (next == null || !next.enabled) break;
            clickButton(mc, next.id);
        }
        throw new AssertionError("missing channel dropdown option " + label);
    }

    private static void checkFarmMenus(Minecraft mc) {
        ItemStack held = mc.thePlayer.getHeldItem();
        require(Settings.channel(held, "if_tier") == 4, "read the farm tier copied from NEI");
        checkFarmOptions(mc.currentScreen, "工业农场 · 生长加速  ·  IV", "工业农场 · 种植床  ·  IV",
            "工业农场 · 辅助升级  ·  IV");
        clickOtherChannel(mc, "工业农场 · 种植床");
        require(optionCount(mc.currentScreen) == 13, "12 native seed bed tiers and a reset option");
        clickButton(mc, 41);
        require(Settings.channel(held, "if_tier") == 1, "MV seed bed writes the shared farm tier");
        clickOtherChannel(mc, "工业农场 · 生长加速");
        require(optionCount(mc.currentScreen) == 20, "12 growth tiers and seven overclocked tiers");
        clickButton(mc, 42);
        require(Settings.channel(held, "if_tier") == 2, "HV growth unit writes the shared farm tier");
        clickOtherChannel(mc, "工业农场 · 辅助升级");
        require(optionCount(mc.currentScreen) == 37, "12 tiers for each of the three support units");
        clickButton(mc, 40);
        require(Settings.channel(held, "if_tier") == 0, "reset clears the shared farm tier");
        clickOtherChannel(mc, "工业农场 · 辅助升级");
        clickButton(mc, 44);
        require(Settings.channel(held, "if_tier") == 2, "HV support unit writes the shared farm tier");
    }

    private static void checkFarmOptions(GuiScreen screen, String... expected) {
        List<?> options = screenOptions(screen);
        int found = 0;
        try {
            for (Object option : options) {
                Field field = option.getClass().getDeclaredField("label");
                field.setAccessible(true);
                String label = (String) field.get(option);
                require(!label.matches("(?i)^(if tier|if upgrade|show error)(  ·  .*|)$"), "hidden raw channel " + label);
                if (Arrays.asList(expected).contains(label)) found++;
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("read menu option labels", e);
        }
        require(found == expected.length, "three farm menu entries show the same copied tier");
    }

    private static int optionCount(GuiScreen screen) {
        return screenOptions(screen).size();
    }

    private static List<?> screenOptions(GuiScreen screen) {
        try {
            Field field = screen.getClass().getDeclaredField("options");
            field.setAccessible(true);
            return (List<?>) field.get(screen);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("read menu options", e);
        }
    }
    @SubscribeEvent
    public void render(TickEvent.RenderTickEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (stage == 62 && event.phase == TickEvent.Phase.END) obstructions.capture(mc,directory);
        if (stage == 46 && event.phase == TickEvent.Phase.END) alignment.capture();
        if (stage == 60 && event.phase == TickEvent.Phase.END) cleanroom.capture(mc,directory);
        if (stage == 61 && event.phase == TickEvent.Phase.END) air.capture(mc,directory);
        if (stage == 57 && !captured && event.phase == TickEvent.Phase.END) {
            ScreenShotHelper.saveScreenshot(directory, "terminal-2.1-empty-materials.png",
                mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            captured = true;
        }
        if (stage == 44 && !layerCaptured && event.phase == TickEvent.Phase.END) {
            ScreenShotHelper.saveScreenshot(directory, "terminal-2.1-layers.png",
                mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            layerCaptured = true;
        } else if (stage == 44 && !panelCaptured && mc.currentScreen != null && button(mc.currentScreen,17) != null
                && event.phase == TickEvent.Phase.END) {
            ScreenShotHelper.saveScreenshot(directory, "terminal-2.1-panel.png",
                mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            panelCaptured = true;
        } else if (stage == 44 && mc.currentScreen == null && !projectionCaptured && event.phase == TickEvent.Phase.END) {
            ScreenShotHelper.saveScreenshot(directory, "terminal-2.1-hud.png",
                mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            projectionCaptured = true;
        } else if (stage == 44 && rearTicks >= 10 && mc.currentScreen != null && !rearCaptured
                && event.phase == TickEvent.Phase.END) {
            ScreenShotHelper.saveScreenshot(directory, "terminal-2.1-rear.png",
                mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            rearCaptured = true;
        }
        if (stage == 29 && clientTicks >= 20 && event.phase == TickEvent.Phase.END
            && mc.currentScreen instanceof GuiInventory) {
            ScreenShotHelper.saveScreenshot(directory, "terminal-item-inventory.png",
                mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            stage = 10;
        }
        if ((stage == 55 || stage == 56) && clientTicks > 3 && !captured && event.phase == TickEvent.Phase.END) {
            ScreenShotHelper.saveScreenshot(directory, stage == 55 ? "terminal-2.0-tiers.png" : "terminal-2.0-replace.png",
                mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            captured = true;
        }
        if (stage == 24 && !captured && event.phase == TickEvent.Phase.END) {
            ScreenShotHelper.saveScreenshot(directory, "terminal-2.0-home.png",
                mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            captured = true;
        }
        if (stage == 19 && fluidThemeIndex >= 0 && clientTicks > 8 && !captured
            && event.phase == TickEvent.Phase.END && fluidDialog(mc)) {
            ScreenShotHelper.saveScreenshot(directory, "terminal-1.5.2-fluid-" + (keepTheme ? "current" : THEME_NAMES[fluidThemeIndex]) + ".png",
                mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            captured = true;
        }
        if ((stage == 8 || stage == 13 || stage == 14 || stage == 15 || stage == 16 || stage == 18)
            && clientTicks > 8 && !captured && event.phase == TickEvent.Phase.END
            && mc.currentScreen instanceof local.gtnh.terminal.client.TerminalScreen) {
            String screen = stage == 8 ? "main" : stage == 13 ? "glass-voltage" : stage == 14 ? "glass-model"
                : stage == 15 ? "other" : "item-pipe";
            String file = stage == 18 ? "terminal-2.0-theme-" + THEME_NAMES[themeIndex] : "terminal-2.0-" + screen;
            ScreenShotHelper.saveScreenshot(directory, file + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            captured = true;
        }
    }
    @SubscribeEvent
    public void player(TickEvent.PlayerTickEvent e) {
        if (stage==61 && e.phase==TickEvent.Phase.START && e.player==Minecraft.getMinecraft().thePlayer) {
            try { air.walk(Minecraft.getMinecraft()); }
            catch (Throwable failure) { stage=-1; failure.printStackTrace(); write("FAIL "+failure); }
        }
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof EntityPlayerMP)) return;
        if (stage == 62) {
            try { obstructions.server((EntityPlayerMP)e.player); }
            catch (Throwable failure) { stage=-1; failure.printStackTrace(); write("FAIL "+failure); }
            return;
        }
        if (legacyGui) {
            if (stage == 31 && testSave != null
                && testSave.getFileName().toString().equals(e.player.worldObj.getWorldInfo().getWorldName())) {
                e.player.inventory.currentItem = 0;
                e.player.inventory.setInventorySlotContents(0, new ItemStack(AdvancedTerminal.ITEM));
                ((EntityPlayerMP) e.player).sendContainerToPlayer(e.player.inventoryContainer);
                stage = 32;
            }
            return;
        }
        if (inventoryOnly) {
            constructionInventoryServer((EntityPlayerMP) e.player);
            return;
        }
        if (stage == 56) {
            ItemStack held = e.player.getHeldItem();
            ItemStack selected = ControllerProfile.selected(held);
            fusionTierSynced = selected != null && selected.isItemEqual(controllerNamed("MTEDEFusionCrafter"))
                && new Settings(held).replaceBlocks && Settings.channel(held,ControllerProfile.TIER)==5;
            return;
        }
        if (stage == 34) {
            ItemStack held = e.player.getHeldItem();
            ItemStack selected = ControllerProfile.selected(held);
            tierSynced = selected != null && selected.isItemEqual(controllerNamed("MTEIndustrialMacerator"))
                && Settings.channel(held, ControllerProfile.TIER) == 2;
            return;
        }
        if (stage == 24 || stage == 30) {
            ItemStack controller = ControllerProfile.selected(e.player.getHeldItem());
            if (stage == 24) controllerSynced = controller != null && controller.isItemEqual(ItemList.Machine_Multi_BlastFurnace.get(1));
            else if (controller == null) controllerCleared = true;
            return;
        }
        if (stage == 60) {
            try {
                if (cleanroom.server((EntityPlayerMP)e.player)) {
                    air = new AirCases((EntityPlayerMP)e.player,projectionX,projectionZ);
                    stage = 61;
                }
            } catch (Throwable failure) { stage=-1; failure.printStackTrace(); write("FAIL "+failure); }
            return;
        }
        if (stage == 61) {
            try {
                if (air.server((EntityPlayerMP)e.player)) {
                    if (Boolean.getBoolean("terminal.validation.projectionOnly")) {
                        write("PASS world projection");
                        stage = 10;
                    } else stage = 1;
                }
            } catch (Throwable failure) { stage=-1; failure.printStackTrace(); write("FAIL "+failure); }
            return;
        }
        if (stage == 47) {
            ItemStack picked = ControllerProfile.selected(e.player.getHeldItem());
            if (picked != null && picked.isItemEqual(ItemList.Machine_Multi_BlastFurnace.get(1))) stage = 48;
            return;
        }
        if (stage == 46) { alignment.server(e.player.worldObj); return; }
        if (stage == 44 && projectionCaptured && !movedBehind) {
            // Move the actual server player to the opposite side. The camera always belongs to the player.
            ((EntityPlayerMP)e.player).playerNetServerHandler.setPlayerLocation(
                projectionX-8.5,161,projectionZ+.5,-90,6);
            movedBehind = true;
            return;
        }
        if (stage == 44 && rearCaptured && !returnedFromRear) {
            ((EntityPlayerMP)e.player).playerNetServerHandler.setPlayerLocation(
                projectionX+.5,161,projectionZ-11.5,0,12.32f);
            e.player.worldObj.setBlockToAir(projectionX-2,161,projectionZ+1);
            returnedFromRear = true;
            return;
        }
        if (stage == 44 && projectionVeto.fired && !verifiedVeto) {
            MinecraftForge.EVENT_BUS.unregister(projectionVeto);
            if (!e.player.worldObj.isAirBlock(placedX,160,placedZ)
                || e.player.inventory.mainInventory[9] == null || e.player.inventory.mainInventory[9].stackSize != 1
                || e.player.inventory.mainInventory[10].stackSize != 16 || e.player.inventory.mainInventory[11].stackSize != 16) {
                stage = -1;
                write("FAIL controller rollback");
                return;
            }
            log("PASS canceled Forge placement restores air and keeps controller and casings");
            verifiedVeto = true;
            return;
        }
        if (stage == 45 && e.player.worldObj.getTileEntity(placedX,163,placedZ) != null) {
            try {
                World world = e.player.worldObj;
                IGregTechTileEntity gt = (IGregTechTileEntity)world.getTileEntity(placedX,163,placedZ);
                require(gt.getFrontFacing() == ForgeDirection.EAST && gt.getMetaTileEntity() instanceof MTEElectricBlastFurnace
                    && ((MTEElectricBlastFurnace)gt.getMetaTileEntity()).getRotation()
                        == com.gtnewhorizon.structurelib.alignment.enumerable.Rotation.UPSIDE_DOWN
                    && !((MTEElectricBlastFurnace)gt.getMetaTileEntity()).getFlip().isHorizontallyFlipped(),
                    "projected controller orientation");
                int meta = BlockCasings5.getMetaFromCoilHeat(new Settings(e.player.getHeldItem()).material());
                int casings = count(world,placedX,160,placedZ,GregTechAPI.sBlockCasings1,11);
                int coils = count(world,placedX,160,placedZ,GregTechAPI.sBlockCasings5,meta);
                require(e.player.inventory.mainInventory[9] == null && e.player.inventory.mainInventory[10] == null
                    && e.player.inventory.mainInventory[11] == null && casings == 16 && coils == 16,
                    "all layers and survival debit, casings=" + casings + ", coils=" + coils);
                log("PASS inverted EBF controller at Y=163, single layer visible, full controller + 16 casings + 16 coils built and debited");
                log("PASS world projection, right-click adjustment, Shift + right-click placement and survival shell");
                projectionDone = true;
                cleanroom = new CleanroomCases((EntityPlayerMP)e.player,projectionX,projectionZ);
                stage = 60;
            } catch (Throwable failure) { stage = -1; failure.printStackTrace(); write("FAIL " + failure); }
            return;
        }
        if (stage == 40) {
            try { checkSmartForge((EntityPlayerMP)e.player); }
            catch (Throwable failure) { stage = -1; failure.printStackTrace(); write("FAIL " + failure); }
            return;
        }
        if (stage != 1 && stage != 5 && stage != 17 && stage != 20 && stage != 22) return;
        EntityPlayerMP p = (EntityPlayerMP)e.player;
        if (testSave == null || !testSave.getFileName().toString().equals(p.worldObj.getWorldInfo().getWorldName())
            || ++ticks < 80) return;
        ticks = 0;
        try {
            require(ownsSave(p.worldObj.getSaveHandler().getWorldDirectory().toPath()), "active QA save ownership");
            if (stage == 1 && Boolean.getBoolean("terminal.validation.recipeOnly")) {
                checkRecipe(p);
                write("PASS terminal recipe");
                stage = 10;
                return;
            }
            if (stage == 1 && Boolean.getBoolean("terminal.validation.obstructions")) {
                obstructions = new ObstructionCases(p);
                stage = 62;
                return;
            }
            if (stage == 1 && !projectionDone) {
                p.worldObj.setWorldTime(6000);
                projectionX = (int)Math.floor(p.posX);
                projectionZ = (int)Math.floor(p.posZ)+12;
                // A real machine bay, with obstructions beside the projected footprint.
                for (int dx = -9; dx <= 4; dx++) for (int dz = -12; dz <= 4; dz++) {
                    p.worldObj.setBlock(projectionX+dx,159,projectionZ+dz,Blocks.stonebrick);
                    if ((dz == 3 && dx >= -4 && dx <= 2) || (dx == 3 && dz >= -5 && dz <= 2)) {
                        for (int dy = 0; dy < 4; dy++) p.worldObj.setBlock(projectionX+dx,160+dy,projectionZ+dz,
                            GregTechAPI.sBlockCasings1, 1, 3);
                    }
                }
                p.worldObj.setBlock(projectionX-2,161,projectionZ+1,Blocks.stone);
                p.worldObj.setBlock(projectionX,160,projectionZ-12,Blocks.stone);
                p.worldObj.setBlock(projectionX-9,160,projectionZ-1,Blocks.stone);
                p.playerNetServerHandler.setPlayerLocation(projectionX+.5,161,projectionZ-11.5,0,12.32f);
                alignment = new AlignmentCases();
                alignment.setup(p,projectionX,projectionZ);
                MinecraftForge.EVENT_BUS.register(projectionVeto);
                Arrays.fill(p.inventory.mainInventory,null);
                p.inventory.currentItem = 0;
                p.inventory.mainInventory[0] = new ItemStack(AdvancedTerminal.ITEM);
                p.inventory.mainInventory[9] = ItemList.Machine_Multi_BlastFurnace.get(1);
                p.inventory.mainInventory[10] = new ItemStack(GregTechAPI.sBlockCasings1,16,11);
                p.inventory.mainInventory[11] = new ItemStack(GregTechAPI.sBlockCasings5,16,
                    BlockCasings5.getMetaFromCoilHeat(new Settings(p.getHeldItem()).material()));
                p.sendContainerToPlayer(p.inventoryContainer);
                stage = 41;
                return;
            }
            if (stage == 1) {
                stage = 2;
                exercise(p);
                log("PASS builds, recipe, inventory and controller validation");
                beginSmartForge(p);
                stage = 40;
            } else if (stage == 17) {
                stage = 2;
                exerciseME(p);
                prepareFluidDismantle(p);
            } else if (stage == 20) {
                require(p.openContainer == p.inventoryContainer && !wetHatch.isInvalid()
                    && p.worldObj.getBlock(towerX, towerY + 5, towerZ + 1) == GregTechAPI.sBlockCasings4,
                    "canceling the real fluid dialog leaves the whole tower in place");
                clientTicks = 0;
                stage = 21;
                use(p, towerX, towerY, towerZ, true);
            } else if (stage == 22) {
                finishFluidDismantle(p);
                stage = 3;
            } else {
                stage = 6;
                ItemStack restored = p.getHeldItem();
                require(restored != null && restored.getItem() == AdvancedTerminal.ITEM, "restored terminal");
                Settings s = new Settings(restored);
                require(s.coil == 1 && s.repeat == 4 && s.shellOnly, "settings on world reload");
                require(s.hasMELink && !s.useAE, "saved ME link and mode after world reload");
                log("PASS world reload: Kanthal, 6 layers, skip hatches");
                p.setPositionAndUpdate(towerX+0.5,towerY+1,towerZ-2);
            }
        } catch (Throwable problem) {
            stage = -1;
            problem.printStackTrace();
            write("FAIL " + problem);
        }
    }

    private void constructionInventoryServer(EntityPlayerMP player) {
        if (stage != 25 && stage != 27) return;
        World world = player.worldObj;
        if (testSave == null || !testSave.getFileName().toString().equals(world.getWorldInfo().getWorldName())) return;
        try {
            if (stage == 25) {
                if (++ticks < 80) return;
                require(ownsSave(world.getSaveHandler().getWorldDirectory().toPath()), "active QA save ownership");
                furnaceX = (int) Math.floor(player.posX);
                furnaceY = 140;
                furnaceZ = (int) Math.floor(player.posZ);
                clear(world, furnaceX, furnaceY, furnaceZ);
                machine(player, furnaceX, furnaceY, furnaceZ, ItemList.Machine_Multi_BlastFurnace,
                    ForgeDirection.NORTH);
                world.setBlock(furnaceX, furnaceY - 1, furnaceZ - 2, Blocks.stone);
                player.setPositionAndUpdate(furnaceX + 0.5, furnaceY, furnaceZ - 1.5);
                Arrays.fill(player.inventory.mainInventory, null);
                player.inventory.currentItem = 0;
                ItemStack terminal = new ItemStack(AdvancedTerminal.ITEM);
                Settings.setChannel(terminal, Settings.COIL, HeatingCoilLevel.MV.getTier() + 1);
                player.inventory.mainInventory[0] = terminal;
                player.inventory.mainInventory[QA_CASING_SLOT] = new ItemStack(GregTechAPI.sBlockCasings1, QA_CASINGS, 11);
                player.inventory.mainInventory[QA_COIL_SLOT] = new ItemStack(GregTechAPI.sBlockCasings5, QA_COILS,
                    BlockCasings5.getMetaFromCoilHeat(HeatingCoilLevel.MV));
                player.inventory.markDirty();
                player.sendContainerToPlayer(player.inventoryContainer);
                stage = 26;
            } else if (inventoryCount(player.inventory.mainInventory, QA_COIL_SLOT) == 0
                && inventoryCount(player.inventory.mainInventory, QA_CASING_SLOT) == 0) {
                int coils = count(world, furnaceX, furnaceY, furnaceZ, GregTechAPI.sBlockCasings5,
                    BlockCasings5.getMetaFromCoilHeat(HeatingCoilLevel.MV));
                int casings = count(world, furnaceX, furnaceY, furnaceZ, GregTechAPI.sBlockCasings1, 11);
                require(coils == QA_COILS && casings == QA_CASINGS, "expected partial survival construction");
                log("Server placed " + casings + " casings and " + coils + " of 16 coils; both backpack slots empty");
                stage = 28;
            }
        } catch (Exception | AssertionError failure) {
            write("FAIL construction inventory: " + failure);
            stage = -1;
        }
    }

    private void checkConstructionInventory(Minecraft mc) {
        int currentStage = stage;
        if (++inventoryTicks > 160) {
            write("FAIL construction inventory timed out at stage " + currentStage);
            stage = -1;
        }
        if (stage == -1 || mc.thePlayer == null || mc.theWorld == null) return;
        ItemStack[] inventory = mc.thePlayer.inventory.mainInventory;
        int casings = inventoryCount(inventory, QA_CASING_SLOT);
        int coils = inventoryCount(inventory, QA_COIL_SLOT);
        if (currentStage == 26 && mc.currentScreen == null && !mc.thePlayer.capabilities.isCreativeMode
            && mc.thePlayer.getHeldItem() != null && mc.thePlayer.getHeldItem().getItem() == AdvancedTerminal.ITEM
            && casings == QA_CASINGS && coils == QA_COILS
            && mc.thePlayer.getDistanceSq(furnaceX + 0.5, furnaceY + 0.5, furnaceZ + 0.5) < 16
            && mc.theWorld.getTileEntity(furnaceX, furnaceY, furnaceZ) instanceof IGregTechTileEntity) {
            inventoryTicks = 0;
            stage = 27;
            mc.thePlayer.sendQueue.addToSendQueue(new C0BPacketEntityAction(mc.thePlayer, 1));
            mc.thePlayer.sendQueue.addToSendQueue(new C08PacketPlayerBlockPlacement(furnaceX, furnaceY, furnaceZ,
                ForgeDirection.NORTH.ordinal(), mc.thePlayer.getHeldItem(), 0.5f, 0.5f, 0));
            mc.thePlayer.sendQueue.addToSendQueue(new C0BPacketEntityAction(mc.thePlayer, 2));
            log("Sent survival sneak/use packets with " + casings + " casings and " + coils + " coils in backpack");
        } else if (currentStage == 28 && (casings == 0 && coils == 0 || inventoryTicks >= 60)) {
            boolean synced = casings == 0 && coils == 0;
            write((synced ? "PASS" : "FAIL")
                + " partial survival construction, client backpack before clicking: " + casings + " casings, "
                + coils + " coils (server: 0 casings, 0 coils)");
            stage = 10;
            if (synced && captureIcon) {
                ITextureObject atlas = mc.getTextureManager().getTexture(TextureMap.locationItemsTexture);
                IIcon icon = atlas instanceof TextureMap
                    ? ((TextureMap) atlas).getAtlasSprite("gtnhterminal:advanced_terminal") : null;
                if (icon == null || !"gtnhterminal:advanced_terminal".equals(icon.getIconName())
                    || icon.getIconWidth() != 32 || icon.getIconHeight() != 32) {
                    write("FAIL terminal icon was not loaded as a 32x32 item sprite: " + icon);
                    return;
                }
                log("PASS loaded 32x32 terminal icon in item atlas");
                mc.displayGuiScreen(new GuiInventory(mc.thePlayer));
                clientTicks = 0;
                stage = 29;
            }
        }
    }

    private static int inventoryCount(ItemStack[] inventory, int slot) {
        return inventory[slot] == null ? 0 : inventory[slot].stackSize;
    }

    private boolean ownsSave(Path path) throws java.io.IOException {
        return Files.isSameFile(path, testSave) && runId.equals(
            new String(Files.readAllBytes(path.resolve(".terminal-validation-owner")), StandardCharsets.UTF_8));
    }

    private static boolean fluidDialog(Minecraft mc) {
        return mc.currentScreen != null && "DismantleConfirmScreen".equals(mc.currentScreen.getClass().getSimpleName());
    }
    private ItemStack[] savedInventory;
    private int forgeTicks, canceledLeft;
    private boolean testingFast, forgeSettled;
    private long forgeStart;
    private void beginSmartForge(EntityPlayerMP player) {
        int x = towerX + 12, y = towerY + 65, z = towerZ;
        World world = player.worldObj;
        int meta = BlockCasings5.getMetaFromCoilHeat(HeatingCoilLevel.MV);
        if (savedInventory == null) savedInventory = player.inventory.mainInventory.clone();
        Arrays.fill(player.inventory.mainInventory, null);
        ItemStack terminal = new ItemStack(AdvancedTerminal.ITEM);
        Settings.setChannel(terminal, Settings.COIL, 2);
        player.inventory.mainInventory[0] = terminal;
        for (int i = 1; i <= 33; i++) player.inventory.mainInventory[i] = new ItemStack(GregTechAPI.sBlockCasings5,64,meta);
        for (int a = x-35; a <= x+35; a++) for (int b = y-3; b <= y+49; b++) for (int c = z-35; c <= z+35; c++) {
            if (world.getBlock(a,b,c) == GregTechAPI.sBlockCasings5 && world.getBlockMetadata(a,b,c) == meta)
                world.setBlockToAir(a,b,c);
        }
        world.setBlock(x,y-1,z-2,Blocks.stone);
        player.setPositionAndUpdate(x+.5,y,z-1.5);
        if (testingFast) {
            Container menu = new TerminalContainer(player);
            require(menu.enchantItem(player, 17)
                && new Settings(terminal).buildMode == Settings.BuildMode.FAST, "fast mode selected");
        }
        forgeStart = System.nanoTime();
        forgeTicks = 0;
        use(player,x,y,z,true);
        log((testingFast ? "Fast" : "Smart") + " forge first round remaining "
            + backpackCount(player,new ItemStack(GregTechAPI.sBlockCasings5,1,meta)));
    }

    private void checkSmartForge(EntityPlayerMP player) {
        int meta = BlockCasings5.getMetaFromCoilHeat(HeatingCoilLevel.MV);
        int left = backpackCount(player, new ItemStack(GregTechAPI.sBlockCasings5,1,meta));
        if (forgeTicks < 0) {
            require(left == canceledLeft, "canceled job cannot take more coils");
            if (++forgeTicks == 0) {
                log("PASS canceled construction stayed stopped for five ticks");
                testingFast = true;
                beginSmartForge(player);
            }
            return;
        }
        require(++forgeTicks < 400, "forge stalled, remaining " + left);
        if (left != 0) return;
        if (!testingFast && forgeSettled) {
            if (constructionPending()) return;
            beginSmartForge(player);
            canceledLeft = backpackCount(player, new ItemStack(GregTechAPI.sBlockCasings5,1,meta));
            require(canceledLeft > 0 && canceledLeft < 2112, "cancel fixture must have work in progress");
            useImmediately(player,towerX+12,towerY+65,towerZ,true);
            require(canceledLeft == backpackCount(player,new ItemStack(GregTechAPI.sBlockCasings5,1,meta)),
                "second click cancels before taking another batch");
            forgeTicks = -5;
            return;
        }
        if (testingFast && constructionPending()) return;
        long elapsed = (System.nanoTime() - forgeStart) / 1000000;
        require(countVolume(player.worldObj, towerX+12, towerY+65, towerZ, 35, GregTechAPI.sBlockCasings5,meta) == 2112,
            "smart forge places all 2112 coils");
        log("PASS single " + (testingFast ? "fast" : "smart") + " use restored 2112 plasma forge coils in "
            + forgeTicks + " ticks / " + elapsed + " ms");
        if (!testingFast) {
            // Let the last positive return finish before starting the cancellation test.
            forgeSettled = true;
            return;
        }
        System.arraycopy(savedInventory,0,player.inventory.mainInventory,0,savedInventory.length);
        player.setPositionAndUpdate(towerX+.5,towerY+1,towerZ-1.5);
        setupME(player);
        stage = 17;
    }

    private static boolean constructionPending() {
        try {
            Field field = local.gtnh.terminal.ConstructionJobs.class.getDeclaredField("queue");
            field.setAccessible(true);
            return !((java.util.Deque<?>)field.get(null)).isEmpty();
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private void setupME(EntityPlayerMP player) {
        aeX = towerX + 10;
        World world = player.worldObj;
        clear(world, aeX, towerY, towerZ);
        machine(player, aeX, towerY, towerZ, ItemList.Machine_Multi_BlastFurnace, ForgeDirection.NORTH);
        Block drive = AEApi.instance().definitions().blocks().drive().maybeBlock().get();
        Block power = AEApi.instance().definitions().blocks().energyCellCreative().maybeBlock().get();
        world.setBlock(aeX + 2, towerY, towerZ, drive, 0, 3);
        world.setBlock(aeX + 3, towerY, towerZ, power, 0, 3);
        IInventory cells = (IInventory) world.getTileEntity(aeX + 2, towerY, towerZ);
        cells.setInventorySlotContents(0, AEApi.instance().definitions().items().cell1k().maybeStack(1).get());
        try {
            net.minecraft.item.Item cell = (net.minecraft.item.Item) Class.forName("com.glodblock.github.loader.ItemAndBlockHolder")
                .getField("CELL64K").get(null);
            int slot = 1;
            for (IAEFluidStack sample : new IAEFluidStack[]{liquid(FluidRegistry.WATER,3500),liquid(FluidRegistry.LAVA,3700)}) {
                ItemStack stack = new ItemStack(cell);
                appeng.api.storage.IMEInventoryHandler<IAEFluidStack> handler =
                    AEApi.instance().registries().cell().getCellInventory(stack,null,sample.getStackType());
                IAEFluidStack rest = handler.injectItems(sample,Actionable.MODULATE,new PlayerSource(player,null));
                require(rest == null || rest.getStackSize() == 0, "fill offline cell " + sample + " remainder=" + rest);
                cells.setInventorySlotContents(slot++,stack);
            }
        } catch (ReflectiveOperationException e) { throw new AssertionError("AE2FC storage cell", e); }
    }

    public static final class VetoFluid {
        boolean fired;
        @SubscribeEvent
        public void veto(BlockEvent.PlaceEvent event) {
            if (event.world.getBlock(event.x,event.y,event.z) == Blocks.water
                    || event.world.getBlock(event.x,event.y,event.z) == Blocks.lava) {
                fired = true;
                event.setCanceled(true);
            }
        }
    }

    private static IAEFluidStack liquid(Fluid fluid,int amount) {
        return AEApi.instance().storage().createFluidStack(new FluidStack(fluid,amount));
    }

    private static long liquidLeft(IMEMonitor<IAEFluidStack> tank,PlayerSource source,Fluid fluid) {
        IAEFluidStack remaining = tank.extractItems(liquid(fluid,100000),Actionable.SIMULATE,source);
        return remaining == null ? 0 : remaining.getStackSize();
    }

    private void checkFluidBuild(EntityPlayerMP p, IMEMonitor<IAEFluidStack> tank, PlayerSource source) {
        int x = aeX, y = towerY - 32, z = towerZ;
        World w = p.worldObj;
        ItemStack[] inventory = p.inventory.mainInventory;
        ItemStack[] saved = inventory.clone();
        Arrays.fill(inventory,null);
        inventory[0] = saved[0].copy();
        Container menu = new TerminalContainer(p);
        require(menu.enchantItem(p,17) && menu.enchantItem(p,17), "precise fluid test");
        ItemStack plate = Arrays.stream(GregTechAPI.METATILEENTITIES)
            .filter(m -> m != null && m.getClass().getSimpleName().equals("MTEIndustrialRockBreaker"))
            .findFirst().get().getStackForm(1);
        require(((ItemBlock)plate.getItem()).placeBlockAt(plate,p,w,x,y,z,1,.5f,.5f,.5f,plate.getItemDamage()),
            "rock breaker controller");
        IGregTechTileEntity controller = (IGregTechTileEntity)w.getTileEntity(x,y,z);
        controller.setFrontFacing(ForgeDirection.NORTH);
        IConstructable machine = (IConstructable)controller.getMetaTileEntity();
        machine.construct(new ItemStack(AdvancedTerminal.ITEM),false);
        clearPools(w,x,y,z);
        log("ME before fluid test: water=" + liquidLeft(tank,source,FluidRegistry.WATER) + " lava="
            + liquidLeft(tank,source,FluidRegistry.LAVA));
        require(liquidLeft(tank,source,FluidRegistry.WATER)==3500 && liquidLeft(tank,source,FluidRegistry.LAVA)==3700,
            "read water and lava from prefilled ME cells");
        inventory[1] = new ItemStack(Items.water_bucket);
        VetoFluid veto = new VetoFluid();
        MinecraftForge.EVENT_BUS.register(veto);
        try { use(p,x,y,z,true); } finally { MinecraftForge.EVENT_BUS.unregister(veto); }
        require(veto.fired && countNear(w,x,y,z,Blocks.water,0) + countNear(w,x,y,z,Blocks.lava,0) == 0
            && liquidLeft(tank,source,FluidRegistry.WATER)==3500 && liquidLeft(tank,source,FluidRegistry.LAVA)==3700,
            "veto must roll back source and leave ME untouched, fired=" + veto.fired);
        use(p,x,y,z,true);
        use(p,x,y,z,true);
        require(countNear(w,x,y,z,Blocks.water,0)==3 && countNear(w,x,y,z,Blocks.lava,0)==3
            && liquidLeft(tank,source,FluidRegistry.WATER)==500 && liquidLeft(tank,source,FluidRegistry.LAVA)==700,
            "ME 3 water + 3 lava sources and idempotence");
        clearPools(w,x,y,z);
        use(p,x,y,z,true);
        require(liquidLeft(tank,source,FluidRegistry.WATER)==500 && liquidLeft(tank,source,FluidRegistry.LAVA)==700
            && inventory[1].getItem()==Items.water_bucket && countNear(w,x,y,z,Blocks.water,0)==0,
            "partial ME bucket never drains or uses backpack");
        require(menu.enchantItem(p,8) && menu.enchantItem(p,17) && menu.enchantItem(p,17), "fast backpack mode");
        inventory[2] = ItemList.Cell_Water.get(2);
        inventory[3] = new ItemStack(Items.lava_bucket);
        inventory[4] = ItemList.Cell_Lava.get(2);
        use(p,x,y,z,true);
        log("backpack water=" + countNear(w,x,y,z,Blocks.water,0) + " lava=" + countNear(w,x,y,z,Blocks.lava,0)
            + " buckets=" + backpackCount(p,new ItemStack(Items.bucket)) + " cells=" + backpackCount(p,ItemList.Cell_Empty.get(1)));
        require(countNear(w,x,y,z,Blocks.water,0)==3 && countNear(w,x,y,z,Blocks.lava,0)==3
            && backpackCount(p,new ItemStack(Items.bucket))==2 && backpackCount(p,ItemList.Cell_Empty.get(1))==4,
            "backpack buckets and stacked cells return 2 buckets, 4 cells");
        System.arraycopy(saved,0,inventory,0,saved.length);
        log("PASS industrial rock breaker: ME water/lava, Forge veto, idempotence, shortage, buckets and stacked GT cells");
    }

    private static void clearPools(World w,int x,int y,int z) {
        for (int i=-4;i<=4;i++) for (int j=-3;j<=3;j++) for (int k=-4;k<=4;k++) {
            Block b = w.getBlock(x+i,y+j,z+k);
            if (b == Blocks.water || b == Blocks.lava || b == Blocks.flowing_water || b == Blocks.flowing_lava)
                w.setBlock(x+i,y+j,z+k,Blocks.air,0,2);
        }
    }

    private void exerciseME(EntityPlayerMP player) {
        World world = player.worldObj;
        int y = towerY, z = towerZ;
        TileEntity drive = world.getTileEntity(aeX + 2, y, z);
        IGridNode node = ((IGridHost) drive).getGridNode(ForgeDirection.NORTH);
        require(node != null && node.isActive(), "ME Drive running with a powered storage cell");
        IStorageGrid storage = node.getGrid().getCache(IStorageGrid.class);
        IMEMonitor<IAEItemStack> items = storage.getItemInventory();
        PlayerSource actor = new PlayerSource(player, null);
        Container container = new TerminalContainer(player);
        int old = BlockCasings5.getMetaFromCoilHeat(HeatingCoilLevel.MV);
        int next = BlockCasings5.getMetaFromCoilHeat(HeatingCoilLevel.HV);
        ItemStack oldCoil = new ItemStack(GregTechAPI.sBlockCasings5, 1, old);
        ItemStack newCoil = new ItemStack(GregTechAPI.sBlockCasings5, 1, next);
        player.inventory.mainInventory[2] = new ItemStack(GregTechAPI.sBlockCasings5, 4, old);
        require(container.enchantItem(player, 8), "toggle AE mode on");
        use(player, aeX, y, z, true);
        require(count(world, aeX, y, z, GregTechAPI.sBlockCasings5, old) == 0, "unbound mode does not consume backpack");
        use(player, aeX + 2, y, z, true);
        require(new Settings(player.getHeldItem()).hasMELink, "sneak-use binds the drive");

        checkFluidBuild(player,storage.getFluidInventory(),actor);
        ItemStack casings = new ItemStack(GregTechAPI.sBlockCasings1, 16, 11);
        player.inventory.mainInventory[3] = casings.copy();
        fillME(items, actor, oldCoil, 14);
        try {
            World other = net.minecraftforge.common.DimensionManager.getWorld(-1);
            require(other != null && other != world, "second dimension for link test");
            Class<?> access = Class.forName("local.gtnh.terminal.MeMaterials$Access");
            Method resolve = Class.forName("local.gtnh.terminal.MeMaterials").getDeclaredMethod("resolve",
                ItemStack.class, World.class, EntityPlayerMP.class, access);
            resolve.setAccessible(true);
            Object take = Arrays.stream(access.getEnumConstants()).filter(a -> a.toString().equals("TAKE")).findFirst().get();
            com.gtnewhorizon.structurelib.structure.IItemSource remote =
                (com.gtnewhorizon.structurelib.structure.IItemSource)resolve.invoke(null,player.getHeldItem(),other,player,take);
            require(remote != null && remote.takeOne(oldCoil,true), "resolve overworld ME drive from Nether world");
            ItemStack invalid = player.getHeldItem().copy();
            invalid.getTagCompound().getCompoundTag("MENetwork").setInteger("Dimension",999999);
            require(resolve.invoke(null,invalid,world,player,take) == null, "missing dimension cannot alias local drive");
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        fillME(items, actor, newCoil, 15);
        use(player, aeX, y, z, true);
        require(count(world, aeX, y, z, GregTechAPI.sBlockCasings5, old) == 16
            && stored(items, actor, oldCoil) == 0 && stored(items, actor, casings) == 0
            && player.inventory.mainInventory[3] == null && player.inventory.mainInventory[2].stackSize == 2
            && count(world,aeX,y,z,GregTechAPI.sBlockCasings1,11)==16, "mixed material accounting");
        log("PASS cross-dimension ME lookup, unloaded dimension rejection, 16 backpack casings, 14 ME + 2 backpack coils");
        player.inventory.mainInventory[2].stackSize = 4;

        require(container.enchantItem(player, 1) && container.enchantItem(player, 5), "select nichrome replacement");
        use(player, aeX, y, z, true);
        require(count(world, aeX, y, z, GregTechAPI.sBlockCasings5, next) == 15
            && stored(items, actor, oldCoil) == 15 && stored(items, actor, newCoil) == 0, "partial ME swap conserves materials");
        fillME(items, actor, newCoil, 1);
        use(player, aeX, y, z, true);
        use(player, aeX, y, z, true);
        require(count(world, aeX, y, z, GregTechAPI.sBlockCasings5, next) == 16
            && stored(items, actor, oldCoil) == 16 && stored(items, actor, newCoil) == 0, "ME swap resumes and returns old coils");
        require(player.inventory.mainInventory[2].stackSize == 4, "backpack stack intact after ME swap");
        checkFusionTierME(player,items,actor,aeX,192,z);
        require(container.enchantItem(player, 0) && container.enchantItem(player, 5)
            && container.enchantItem(player, 8), "restore default modes, keep ME link");
        exerciseDismantle(player, container, drive, items, actor, oldCoil, newCoil);
        player.setSneaking(false);
        log("PASS powered ME drive bind, unbound no-fallback, ME build, partial swap and refund");
    }

    private void exerciseDismantle(EntityPlayerMP player, Container container, TileEntity drive,
        IMEMonitor<IAEItemStack> items, PlayerSource actor, ItemStack oldCoil, ItemStack newCoil) {
        World world = player.worldObj;
        int y = towerY, z = towerZ;
        TileEntity furnace = world.getTileEntity(aeX, y, z);
        machine(player, aeX, y, z + 1, ItemList.Hatch_Input_Bus_LV, ForgeDirection.NORTH);
        IInventory bus = (IInventory) world.getTileEntity(aeX, y, z + 1);
        ItemStack contents = new ItemStack(Items.stick, 3);
        bus.setInventorySlotContents(0, contents.copy());
        ItemStack busItem = ItemList.Hatch_Input_Bus_LV.get(1);
        world.setBlock(aeX, y + 1, z + 1, Blocks.diamond_block);
        require(container.enchantItem(player, 5) && container.enchantItem(player, 9), "select dismantle");
        Settings dismantle = new Settings(player.getHeldItem());
        require(dismantle.dismantle && !dismantle.replaceBlocks && !dismantle.useAE,
            "dismantle and replacement are exclusive and can use the saved link");
        IInventory driveInventory = (IInventory) drive;
        ItemStack cell = driveInventory.getStackInSlot(0);
        driveInventory.setInventorySlotContents(0, null);
        ItemStack[] backpack = player.inventory.mainInventory.clone();
        Arrays.fill(player.inventory.mainInventory, 1, backpack.length, new ItemStack(Items.stick, 64));
        use(player, aeX, y, z, true);
        require(count(world, aeX, y, z, GregTechAPI.sBlockCasings5, newCoil.getItemDamage()) == 16
            && ItemStack.areItemStacksEqual(((IInventory) world.getTileEntity(aeX, y, z + 1)).getStackInSlot(0), contents),
            "full backpack and ME without an accepting cell leave blocks and bus contents in place");
        System.arraycopy(backpack, 0, player.inventory.mainInventory, 0, backpack.length);
        driveInventory.setInventorySlotContents(0, cell);
        use(player, aeX, y, z, true);
        require(world.getTileEntity(aeX, y, z) == furnace && world.isAirBlock(aeX, y, z + 1)
            && world.getBlock(aeX, y + 1, z + 1) == Blocks.diamond_block
            && count(world, aeX, y, z, GregTechAPI.sBlockCasings5, newCoil.getItemDamage()) == 0,
            "dismantle keeps controller and obstruction while removing coils and hatch");
        require(stored(items, actor, newCoil) == 16 && stored(items, actor, oldCoil) == 16
            && stored(items, actor, busItem) == 1 && stored(items, actor, contents) == 3,
            "ME received every dismantled coil and the populated bus with its contents");
        use(player, aeX, y, z, true);
        require(stored(items, actor, newCoil) == 16 && stored(items, actor, contents) == 3
            && player.inventory.mainInventory[2].stackSize == 4, "second dismantle cannot duplicate drops");

        int fixtureZ = z - 12;
        machine(player, aeX, y, fixtureZ, ItemList.Machine_Multi_BlastFurnace, ForgeDirection.NORTH);
        TileEntity fixture = world.getTileEntity(aeX, y, fixtureZ);
        driveInventory.setInventorySlotContents(0, null);
        world.setBlock(aeX - 1, y + 1, fixtureZ + 1, GregTechAPI.sBlockCasings5, newCoil.getItemDamage(), 3);
        use(player, aeX, y, fixtureZ, true);
        require(world.isAirBlock(aeX - 1, y + 1, fixtureZ + 1)
            && backpackCount(player, newCoil) == 1, "empty ME drive falls back to backpack");
        System.arraycopy(backpack, 0, player.inventory.mainInventory, 0, backpack.length);
        driveInventory.setInventorySlotContents(0, cell);

        ItemStack unbound = new ItemStack(AdvancedTerminal.ITEM);
        player.inventory.mainInventory[0] = unbound;
        require(container.enchantItem(player, 9) && !new Settings(unbound).hasMELink, "new unbound terminal");
        world.setBlock(aeX - 1, y + 1, fixtureZ + 1, GregTechAPI.sBlockCasings5, newCoil.getItemDamage(), 3);
        use(player, aeX, y, fixtureZ, true);
        require(world.getTileEntity(aeX, y, fixtureZ) == fixture && world.isAirBlock(aeX - 1, y + 1, fixtureZ + 1)
            && backpackCount(player, newCoil) == 1 && stored(items, actor, newCoil) == 16,
            "unbound dismantle returns blocks straight to backpack even near a working ME drive");
        System.arraycopy(backpack, 0, player.inventory.mainInventory, 0, backpack.length);
        log("PASS dismantle uses ME first, falls back to backpack, works unbound, and preserves blocks when both destinations are unavailable");

        int megaY = y - 60;
        machine(player, aeX, megaY, z, ItemList.MegaDistillationTower, ForgeDirection.NORTH);
        TileEntity mega = world.getTileEntity(aeX, megaY, z);
        IConstructable tower = (IConstructable) ((IGregTechTileEntity) mega).getMetaTileEntity();
        tower.construct(new ItemStack(AdvancedTerminal.ITEM), false);
        ItemStack frame = gregtech.api.util.GTOreDictUnificator.get(gregtech.api.enums.OrePrefixes.frameGt,
            gregtech.api.enums.Materials.StainlessSteel, 1);
        Block frameBlock = Block.getBlockFromItem(frame.getItem());
        int frames = countVolume(world, aeX, megaY, z, 17, frameBlock, frame.getItemDamage());
        require(frames > 0, "mega tower fixture includes real stainless steel frames");
        checkCoveredFrameRollback(player, driveInventory, aeX, megaY, z, frameBlock);
        long before = stored(items, actor, frame);
        use(player, aeX, megaY, z, true);
        require(world.getTileEntity(aeX, megaY, z) == mega
            && countVolume(world, aeX, megaY, z, 17, frameBlock, frame.getItemDamage()) == 0
            && stored(items, actor, frame) == before + frames, "mega tower removes and recovers its frame blocks");
        log("PASS mega distillation tower recovers " + frames + " stainless steel frames");
    }

    private static void checkCoveredFrameRollback(EntityPlayerMP player, IInventory drive, int x, int y, int z,
        Block block) {
        World world = player.worldObj;
        for (int fx = x - 12; fx <= x + 12; fx++) {
            for (int fy = y; fy <= y + 35; fy++) {
                for (int fz = z - 12; fz <= z + 12; fz++) {
                    if (world.getBlock(fx, fy, fz) != block) continue;
                    ForgeDirection side = ForgeDirection.UP;
                    ItemStack cover = ItemList.Plank_Oak.get(1);
                    TileEntity covered = ((gregtech.common.blocks.BlockFrameBox) block)
                        .spawnFrameEntity(world, player, fx, fy, fz);
                    gregtech.api.interfaces.tileentity.ICoverable coverable =
                        (gregtech.api.interfaces.tileentity.ICoverable) covered;
                    coverable.attachCover(gregtech.api.covers.CoverRegistry.buildCover(cover, side, coverable));
                    require(coverable.hasCoverAtSide(side), "covered frame fixture");
                    net.minecraft.util.AxisAlignedBB nearby = net.minecraft.util.AxisAlignedBB.getBoundingBox(
                        fx - 1, fy - 1, fz - 1, fx + 2, fy + 3, fz + 2);
                    int before = world.getEntitiesWithinAABB(net.minecraft.entity.item.EntityItem.class, nearby).size();
                    ItemStack storageCell = drive.getStackInSlot(0);
                    ItemStack[] backpack = player.inventory.mainInventory.clone();
                    try {
                        drive.setInventorySlotContents(0, null);
                        Arrays.fill(player.inventory.mainInventory, 1, backpack.length, new ItemStack(Items.stick, 64));
                        use(player, x, y, z, true);
                        TileEntity restored = world.getTileEntity(fx, fy, fz);
                        require(world.getBlock(fx, fy, fz) == block
                            && restored instanceof gregtech.api.interfaces.tileentity.ICoverable
                            && ((gregtech.api.interfaces.tileentity.ICoverable) restored).hasCoverAtSide(side)
                            && world.getEntitiesWithinAABB(net.minecraft.entity.item.EntityItem.class, nearby).size() == before,
                            "failed frame recovery restores the cover and captures adjacent drop");
                    } finally {
                        drive.setInventorySlotContents(0, storageCell);
                        System.arraycopy(backpack, 0, player.inventory.mainInventory, 0, backpack.length);
                    }
                    log("PASS covered frame rollback leaves no adjacent drops");
                    return;
                }
            }
        }
        throw new AssertionError("missing frame position in mega tower fixture");
    }

    private void prepareFluidDismantle(EntityPlayerMP player) {
        World world = player.worldObj;
        wetHatch = world.getTileEntity(towerX + 1, towerY, towerZ + 1);
        require(((IFluidHandler) wetHatch).fill(ForgeDirection.EAST, new FluidStack(FluidRegistry.WATER, 1000), true)
            == 1000, "fill the tower input hatch");
        Container container = new TerminalContainer(player);
        for (int i = 0; i < 3; i++) require(container.enchantItem(player, 2), "select shorter repeat");
        player.setPositionAndUpdate(towerX + 0.5, towerY + 1, towerZ - 2);
        captured = false;
        clientTicks = 0;
        stage = 19;
        use(player, towerX, towerY, towerZ, true);
        require(player.openContainer != player.inventoryContainer
            && world.getTileEntity(towerX + 1, towerY, towerZ + 1) == wetHatch, "defer dismantle until confirmation");
    }

    private void finishFluidDismantle(EntityPlayerMP player) {
        World world = player.worldObj;
        TileEntity drive = world.getTileEntity(aeX + 2, towerY, towerZ);
        IGridNode node = ((IGridHost) drive).getGridNode(ForgeDirection.NORTH);
        IStorageGrid storage = node.getGrid().getCache(IStorageGrid.class);
        IMEMonitor<IAEItemStack> items = storage.getItemInventory();
        require(player.openContainer == player.inventoryContainer && wetHatch.isInvalid()
            && world.getTileEntity(towerX, towerY, towerZ) instanceof IGregTechTileEntity
            && world.isAirBlock(towerX, towerY + 5, towerZ + 1)
            && stored(items, new PlayerSource(player, null), ItemList.Hatch_Output_LV.get(1)) == 5,
            "confirming removes the fluid hatch and all real tower layers but leaves the controller");
        Container container = new TerminalContainer(player);
        for (int i = 0; i < 3; i++) require(container.enchantItem(player, 3), "restore repeat");
        require(container.enchantItem(player, 9), "disable dismantle");
        player.setSneaking(false);
        log("PASS fluid confirmation dialog opened in the client, cancel preserved the tower, confirm dismantled its actual layers");
    }

    private static void checkFusionTierME(EntityPlayerMP player, IMEMonitor<IAEItemStack> items,
        PlayerSource actor, int x, int y, int z) {
        World world=player.worldObj;
        ItemStack[] inventory=player.inventory.mainInventory;
        ItemStack[] saved=inventory.clone();
        ItemStack terminal=player.getHeldItem().copy();
        Arrays.fill(inventory,null);
        inventory[0]=terminal;
        ItemStack model=controllerNamed("MTEDEFusionCrafter");
        require(ControllerProfile.select(terminal,model) && new Settings(terminal).replaceBlocks,"ME tier profile");
        require(((ItemBlock)model.getItem()).placeBlockAt(model,player,world,x,y,z,1,.5f,.5f,.5f,model.getItemDamage()),
            "place fusion crafter");
        IGregTechTileEntity gt=(IGregTechTileEntity)world.getTileEntity(x,y,z);
        gt.setFrontFacing(ForgeDirection.NORTH);
        gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase<?> target =
            (gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase<?>)gt.getMetaTileEntity();
        target.construct(new Settings(terminal).trigger(terminal,target),false);
        Block casing=world.getBlock(x-2,y,z);
        require(casing!=Blocks.air && world.getBlockMetadata(x-2,y,z)==7,"fusion base");
        int[] offsets={-2,-1,1,2};
        ItemList[] hatches={ItemList.Hatch_Energy_MV,ItemList.Hatch_Maintenance,
            ItemList.Hatch_Input_Bus_LV,ItemList.Hatch_Output_Bus_LV};
        TileEntity[] placed=new TileEntity[4];
        for (int i=0;i<4;i++) {
            machine(player,x+offsets[i],y,z,hatches[i],ForgeDirection.NORTH);
            placed[i]=world.getTileEntity(x+offsets[i],y,z);
        }
        require(target.checkStructure(true,gt),"formed T1 fusion crafter");
        ItemStack low=new ItemStack(GregTechAPI.sBlockCasings4,1,6);
        ItemStack high=new ItemStack(GregTechAPI.sBlockCasings4,1,8);
        ItemStack lowCore=new ItemStack(casing,1,8);
        ItemStack highCore=new ItemStack(casing,1,12);
        fillME(items,actor,high,16);
        fillME(items,actor,highCore,32);
        inventory[1]=high.copy();
        inventory[1].stackSize=16;
        Settings.setChannel(terminal,ControllerProfile.TIER,5);
        use(player,x,y,z,true);
        use(player,x,y,z,true);
        require(target.checkStructure(true,gt) && world.getTileEntity(x,y,z)==gt,"formed T5 fusion crafter");
        for (int i=0;i<4;i++) require(world.getTileEntity(x+offsets[i],y,z)==placed[i],"original fusion hatch "+i);
        require(stored(items,actor,high)==0 && stored(items,actor,highCore)==0
            && stored(items,actor,low)==16 && backpackCount(player,low)==16 && stored(items,actor,lowCore)==32,
            "T5 upgrade billed and refunded once to ME and backpack");
        for (ItemStack refund : new ItemStack[]{low,lowCore}) {
            IAEItemStack request=AEApi.instance().storage().createItemStack(refund).setStackSize(32);
            items.extractItems(request,Actionable.MODULATE,actor);
        }
        for (int i=x-2;i<=x+2;i++) for(int j=y;j<y+10;j++) for(int k=z;k<z+5;k++) world.setBlockToAir(i,j,k);
        System.arraycopy(saved,0,inventory,0,saved.length);
        log("PASS formed fusion crafter T1 -> T5 with 4 original hatches, 48 ME + 16 backpack parts");
    }

    private static void fillME(IMEMonitor<IAEItemStack> items, PlayerSource actor, ItemStack stack, int amount) {
        IAEItemStack input = AEApi.instance().storage().createItemStack(stack).setStackSize(amount);
        require(items.injectItems(input, Actionable.MODULATE, actor) == null, "seed ME fixture");
    }

    private static long stored(IMEMonitor<IAEItemStack> items, PlayerSource actor, ItemStack stack) {
        IAEItemStack request = AEApi.instance().storage().createItemStack(stack).setStackSize(1024);
        IAEItemStack result = items.extractItems(request, Actionable.SIMULATE, actor);
        return result == null ? 0 : result.getStackSize();
    }
    static ItemStack controllerNamed(String name) {
        for (int i = 0; i < GregTechAPI.METATILEENTITIES.length; i++) {
            Object machine = GregTechAPI.METATILEENTITIES[i];
            if (machine != null && machine.getClass().getSimpleName().equals(name))
                return new ItemStack(GregTechAPI.sBlockMachines, 1, i);
        }
        throw new AssertionError(name);
    }

    private static void verifyTiers(EntityPlayerMP p, ItemStack terminal, int x, int y, int z) {
        boolean valid = true;
        for (String name : new String[]{"MTEIndustrialMacerator", "MTESteamMacerator", "MTESteamAlloySmelter",
            "MTESteamCentrifuge", "MTESteamCompressor", "MTESteamForgeHammer", "MTESteamFurnaceMulti",
            "MTESteamMixer", "MTESteamWasher", "MTESteamWaterPump"}) {
            List<Integer> tiers = StructureTiers.choices(controllerNamed(name));
            log(name + " inputs " + tiers);
            valid &= tiers.equals(Arrays.asList(1, 2));
        }
        for (String name : new String[]{"MTEEndothermicFridge", "MTEBeamMirror", "MTEPCBCoolingTower",
            "MTEPCBFactory", "MTESolarFactory", "MTENanoForge", "MTESpinmatron"}) {
            List<Integer> tiers = StructureTiers.choices(controllerNamed(name));
            log(name + " inputs " + tiers);
            int max = name.equals("MTENanoForge") || name.equals("MTESpinmatron") ? 4
                : name.equals("MTEPCBFactory") || name.equals("MTESolarFactory") ? 3 : 2;
            valid &= tiers.equals(Arrays.asList(1, 2, 3, 4).subList(0, max));
        }
        require(valid, "projector tiers");
        require(StructureTiers.choices(ItemList.Machine_Multi_BlastFurnace.get(1)).isEmpty()
            && StructureTiers.choices(ItemList.Distillation_Tower.get(1)).isEmpty(), "coil and height separate");
        ItemStack machine = controllerNamed("MTEIndustrialMacerator");
        World world = p.worldObj;
        clear(world, x, y, z + 1);
        require(((ItemBlock)machine.getItem()).placeBlockAt(machine,p,world,x,y,z,1,.5f,.5f,.5f,machine.getItemDamage()),
            "tiered controller placement");
        IGregTechTileEntity tile = (IGregTechTileEntity) world.getTileEntity(x,y,z);
        tile.setFrontFacing(ForgeDirection.NORTH);
        IConstructable target = (IConstructable) tile.getMetaTileEntity();
        ControllerProfile.select(terminal, machine);
        Settings.setChannel(terminal, ControllerProfile.TIER, 2);
        ItemStack projected = new Settings(terminal).trigger(terminal, target);
        require(projected.stackSize == 2 && Settings.channel(projected, Settings.GLASS) == 1
            && Settings.channel(projected, ControllerProfile.TIER) == 0, "master tier independent of glass");
        p.capabilities.isCreativeMode = true;
        use(p,x,y,z,true);
        p.capabilities.isCreativeMode = false;
        require(world.getBlock(x+2,y+1,z) == GregTechAPI.sBlockFrames, "T2 outer frame built");
        Settings.setChannel(terminal, Settings.GLASS, 5);
        projected = new Settings(terminal).trigger(terminal, target);
        require(projected.stackSize == 2 && Settings.channel(projected, Settings.GLASS) == 5, "glass override");
        Settings.setChannel(terminal, Settings.GLASS, 0);
        ControllerProfile.select(terminal, controllerNamed("MTESteamMixer"));
        Settings.setChannel(terminal, ControllerProfile.TIER, 2);
        require(new Settings(terminal).trigger(terminal, target).stackSize == 1, "wrong controller ignored");
        ControllerProfile.clear(terminal);
        clear(world,x,y,z+1);
        machine = controllerNamed("MTESteamMacerator");
        require(((ItemBlock)machine.getItem()).placeBlockAt(machine,p,world,x,y,z,1,.5f,.5f,.5f,machine.getItemDamage()),
            "steam controller placement");
        tile = (IGregTechTileEntity) world.getTileEntity(x,y,z);
        tile.setFrontFacing(ForgeDirection.NORTH);
        ControllerProfile.select(terminal, machine);
        Settings.setChannel(terminal, ControllerProfile.TIER, 2);
        p.capabilities.isCreativeMode = true;
        use(p,x,y,z,true);
        p.capabilities.isCreativeMode = false;
        require(world.getBlock(x+1,y,z) == GregTechAPI.sBlockFrames
            && world.getBlockMetadata(x+1,y,z) == gregtech.api.enums.Materials.Steel.mMetaItemSubID
            && world.getBlock(x,y+2,z+1) == GregTechAPI.sBlockCasings2 && world.getBlockMetadata(x,y+2,z+1) == 3,
            "high-pressure frame and gearbox");
        world.setBlockToAir(x,y+2,z+1);
        p.inventory.mainInventory[1] = new ItemStack(GregTechAPI.sBlockCasings2, 1, 3);
        Container modes = new TerminalContainer(p);
        modes.enchantItem(p,17);
        modes.enchantItem(p,17);
        use(p,x,y,z,true);
        require(world.getBlock(x,y+2,z+1) == GregTechAPI.sBlockCasings2 && world.getBlockMetadata(x,y+2,z+1) == 3
            && p.inventory.mainInventory[1] == null, "survival restores high-pressure gearbox from bag");
        modes.enchantItem(p,17);
        ControllerProfile.clear(terminal);
        clear(world,x,y-1,z+1);
        log("PASS tier discovery, independent channels, controller scope and T2 construction");
    }

    private static void storageDismantle(EntityPlayerMP p, int x, int y, int z) {
        World w = p.worldObj;
        for (String name : new String[]{"MTELapotronicSuperCapacitor","MTEPowerSubStation","MTETankTFFT"}) {
            boolean lsc = name.startsWith("MTELap"), tank = name.equals("MTETankTFFT");
            Arrays.fill(p.inventory.mainInventory,null);
            p.inventory.mainInventory[0] = new ItemStack(AdvancedTerminal.ITEM);
            Container menu = new TerminalContainer(p);
            require(menu.enchantItem(p,9), "enable storage teardown");
            ItemStack machine = controllerNamed(name);
            require(((ItemBlock)machine.getItem()).placeBlockAt(machine,p,w,x,y,z,1,.5f,.5f,.5f,machine.getItemDamage()),
                "storage controller " + name);
            IGregTechTileEntity gt = (IGregTechTileEntity)w.getTileEntity(x,y,z);
            gt.setFrontFacing(tank ? ForgeDirection.EAST : ForgeDirection.NORTH);
            com.gtnewhorizon.structurelib.alignment.IAlignment alignment =
                (com.gtnewhorizon.structurelib.alignment.IAlignment)gt.getMetaTileEntity();
            int n = lsc ? 10 : tank ? kekztech.common.tileentities.MTETankTFFT.Field.values().length : 6;
            int[] offset = new int[3];
            for (int i = 0; i <= n; i++) {
                int index = i == n ? 0 : i;
                Block block = lsc ? kekztech.common.Blocks.lscLapotronicEnergyUnit
                    : tank ? kekztech.common.Blocks.tfftStorageField : MTEPowerSubStation.getBlockFromTier(index+4);
                int meta = lsc || tank ? index+1 : MTEPowerSubStation.getMetaFromTier(index+4);
                int layer = i == n ? n+2 : i+1;
                alignment.getExtendedFacing().getWorldOffset(tank ? new int[]{0,0,layer}
                    : new int[]{0,-layer-(lsc ? 1 : 0),2},offset);
                w.setBlock(x+offset[0],y+offset[1],z+offset[2],block,meta,3);
            }
            w.setBlock(x+1,y+2,z+1,Blocks.stone);
            use(p,x,y,z,true);
            use(p,x,y,z,true);
            require(w.getTileEntity(x,y,z) == gt && w.getBlock(x+1,y+2,z+1)==Blocks.stone
                && !w.isAirBlock(x+offset[0],y+offset[1],z+offset[2]), "protect gap, foreign block and controller "+name);
            for (int i=0;i<n;i++) {
                Block block = lsc ? kekztech.common.Blocks.lscLapotronicEnergyUnit
                    : tank ? kekztech.common.Blocks.tfftStorageField : MTEPowerSubStation.getBlockFromTier(i+4);
                int meta = lsc || tank ? i+1 : MTEPowerSubStation.getMetaFromTier(i+4);
                ItemStack expected = new ItemStack(block,1,meta);
                int amount = 0;
                for (ItemStack s : p.inventory.mainInventory) if (s != null && expected.isItemEqual(s)) amount += s.stackSize;
                require(amount == 1, name+" recovered meta "+meta+" count "+amount);
            }
            w.setBlockToAir(x+offset[0],y+offset[1],z+offset[2]);
            w.setBlockToAir(x+1,y+2,z+1);
            w.setBlockToAir(x,y,z);
            log("PASS storage teardown " + name + " variants=" + n);
        }
        Arrays.fill(p.inventory.mainInventory,null);
    }

    private static void dismantleSpecialParts(EntityPlayerMP p, int x, int y, int z) {
        World w = p.worldObj;
        for (String name : new String[]{"MTELapotronicSuperCapacitor","TileEntitySpaceElevator"}) {
            Arrays.fill(p.inventory.mainInventory,null);
            p.inventory.mainInventory[0] = new ItemStack(AdvancedTerminal.ITEM);
            Container menu = new TerminalContainer(p);
            require(menu.enchantItem(p,9), "enable dismantling");
            ItemStack model = controllerNamed(name);
            require(((ItemBlock)model.getItem()).placeBlockAt(model,p,w,x,y,z,1,.5f,.5f,.5f,model.getItemDamage()),name);
            IGregTechTileEntity gt = (IGregTechTileEntity)w.getTileEntity(x,y,z);
            gt.setFrontFacing(ForgeDirection.NORTH);
            if (name.equals("TileEntitySpaceElevator")) {
                Block cable = GregTechAPI.sSpaceElevatorCable;
                w.setBlock(x,y+22,z+3,cable,0,3);
                w.setBlock(x+1,y+22,z+3,cable,0,3);
                use(p,x,y,z,true);
                require(w.isAirBlock(x,y+22,z+3) && w.getBlock(x+1,y+22,z+3)==cable, "only designated elevator cable");
                w.setBlockToAir(x+1,y+22,z+3);
                log("PASS space elevator cable, adjacent cable preserved");
            } else {
                kekztech.common.tileentities.MTELapotronicSuperCapacitor bank =
                    (kekztech.common.tileentities.MTELapotronicSuperCapacitor)gt.getMetaTileEntity();
                ItemStack trigger = new ItemStack(AdvancedTerminal.ITEM);
                Settings.setChannel(trigger, Settings.HEIGHT, 6);
                Settings.setChannel(trigger, Settings.GLASS, 5);
                ((IConstructable)bank).construct(trigger,false);
                Block cell = kekztech.common.Blocks.lscLapotronicEnergyUnit;
                for (int row=2;row<=4;row++) for(int a=-1;a<=1;a++) for(int b=1;b<=3;b++)
                    w.setBlock(x+a,y+row,z+b,cell,row==3?7:1,3);
                machine(p,x-1,y,z,ItemList.Hatch_Energy_MV,ForgeDirection.NORTH);
                machine(p,x+1,y,z,ItemList.Hatch_Dynamo_MV,ForgeDirection.NORTH);
                machine(p,x+2,y,z,ItemList.Hatch_Maintenance,ForgeDirection.NORTH);
                require(bank.checkStructure(true,gt),"formed mixed LSC");
                use(p,x,y,z,true);
                int iv=0,ev=0;
                for(ItemStack item : p.inventory.mainInventory) if(item!=null) {
                    if(item.isItemEqual(new ItemStack(cell,1,1))) iv+=item.stackSize;
                    if(item.isItemEqual(new ItemStack(cell,1,7))) ev+=item.stackSize;
                }
                require(iv==18 && ev==9 && w.getTileEntity(x,y,z)==gt, "formed mixed LSC refund "+iv+"/"+ev);
                log("PASS formed six-layer LSC, recovered 18 IV + 9 EV");
            }
            w.setBlockToAir(x,y,z);
        }
        Arrays.fill(p.inventory.mainInventory,null);
    }

    private void exercise(EntityPlayerMP p) {
        World w = p.worldObj;
        ItemStack terminal = new ItemStack(AdvancedTerminal.ITEM);
        require(GameRegistry.findItem("gtnhterminal","advanced_terminal") == terminal.getItem(), "item registry");
        checkRecipe(p);
        Arrays.fill(p.inventory.mainInventory,null);
        p.inventory.currentItem = 0;
        p.inventory.mainInventory[0] = terminal;
        p.capabilities.isCreativeMode = false;
        TierCases.run(p, (int)Math.floor(p.posX), 192, (int)Math.floor(p.posZ));
        storageDismantle(p,(int)Math.floor(p.posX),185,(int)Math.floor(p.posZ));
        dismantleSpecialParts(p,(int)Math.floor(p.posX),185,(int)Math.floor(p.posZ));
        p.inventory.mainInventory[0] = terminal;
        Container container = new TerminalContainer(p);
        for (int action : new int[]{1,3,3,3,4,4,5,5}) require(container.enchantItem(p,action),"settings action "+action);
        Settings settings = new Settings(terminal);
        require(settings.material()==HeatingCoilLevel.MV && settings.repeat==4 && settings.shellOnly,"settings saved");
        checkAssemblyLength(terminal);
        verifyTiers(p, terminal, (int)Math.floor(p.posX), 150, (int)Math.floor(p.posZ));
        int x = (int)Math.floor(p.posX), z = (int)Math.floor(p.posZ), y = 140;
        w.setBlock(x,y,z,Blocks.stone);
        p.setPositionAndUpdate(x+0.5,y+1,z+0.5);
        for (ForgeDirection facing : new ForgeDirection[]{ForgeDirection.NORTH,ForgeDirection.EAST}) {
            x += 8;
            // Repeatable inside this disposable world, including a rerun after a failed assertion.
            clear(w,x,y,z);
            machine(p,x,y,z,ItemList.Machine_Multi_BlastFurnace,facing);
            IGregTechTileEntity gt = (IGregTechTileEntity)w.getTileEntity(x,y,z);
            MTEElectricBlastFurnace furnace = (MTEElectricBlastFurnace)gt.getMetaTileEntity();
            int cx=x-facing.offsetX, cz=z-facing.offsetZ;
            machine(p,cx,y,cz,ItemList.Hatch_Energy_MV,ForgeDirection.DOWN);
            TileEntity original = w.getTileEntity(cx,y,cz);
            p.inventory.mainInventory[1]=new ItemStack(GregTechAPI.sBlockCasings1,32,11);
            int meta=BlockCasings5.getMetaFromCoilHeat(HeatingCoilLevel.MV);
            p.inventory.mainInventory[2]=new ItemStack(GregTechAPI.sBlockCasings5,12,meta);
            p.inventory.mainInventory[3]=ItemList.Hatch_Maintenance.get(1);
            use(p,x,y,z,false);
            use(p,x,y,z,true);
            use(p,x,y,z,true);
            require(count(w,x,y,z,GregTechAPI.sBlockCasings5,meta)==12 && p.inventory.mainInventory[2]==null,"12 coils");
            require(p.inventory.mainInventory[3]!=null && w.getTileEntity(cx,y,cz)==original,"hatch preservation");
            p.inventory.mainInventory[2]=new ItemStack(GregTechAPI.sBlockCasings5,7,meta);
            use(p,x,y,z,true);
            use(p,x,y,z,true);
            require(count(w,x,y,z,GregTechAPI.sBlockCasings5,meta)==16 && p.inventory.mainInventory[2].stackSize==3,"resume/idempotence");
            machine(p,cx,y+3,cz,ItemList.Hatch_Muffler_LV,ForgeDirection.UP);
            machine(p,cx+facing.offsetZ,y,cz-facing.offsetX,ItemList.Hatch_Input_Bus_LV,ForgeDirection.DOWN);
            machine(p,cx-facing.offsetZ,y,cz+facing.offsetX,ItemList.Hatch_Output_Bus_LV,ForgeDirection.DOWN);
            int mx=cx-facing.offsetX, mz=cz-facing.offsetZ;
            machine(p,mx,y,mz,ItemList.Hatch_Maintenance,ForgeDirection.DOWN);
            require(furnace.checkStructure(true,gt) && furnace.getCoilLevel()==HeatingCoilLevel.MV,"EBF formed "+facing);
            log("PASS EBF "+facing+" forms, 12+4 coils, preinstalled hatch preserved");
            int next = BlockCasings5.getMetaFromCoilHeat(HeatingCoilLevel.HV);
            p.inventory.mainInventory[2] = new ItemStack(GregTechAPI.sBlockCasings5,7,next);
            require(container.enchantItem(p,1) && container.enchantItem(p,5),"enable replacement");
            use(p,x,y,z,true);
            require(count(w,x,y,z,GregTechAPI.sBlockCasings5,next)==7,"partial replacement");
            p.inventory.mainInventory[2] = new ItemStack(GregTechAPI.sBlockCasings5,10,next);
            use(p,x,y,z,true);
            use(p,x,y,z,true);
            require(count(w,x,y,z,GregTechAPI.sBlockCasings5,next)==16
                && p.inventory.mainInventory[2].stackSize==1,"replacement resumes without extra consumption");
            int recovered = 0;
            ItemStack oldCoil = new ItemStack(GregTechAPI.sBlockCasings5,1,meta);
            for (int slot = 0; slot < p.inventory.mainInventory.length; slot++) {
                ItemStack item = p.inventory.mainInventory[slot];
                if (item != null && item.isItemEqual(oldCoil)) {
                    recovered += item.stackSize;
                    p.inventory.mainInventory[slot] = null;
                }
            }
            require(recovered==16 && w.getTileEntity(cx,y,cz)==original && furnace.mMachine
                && furnace.getCoilLevel()==HeatingCoilLevel.HV,"old coils refunded, hatch preserved, new coil tier active");
            require(container.enchantItem(p,0) && container.enchantItem(p,5),"restore settings");
            log("PASS EBF "+facing+" replaces 7+9 coils, returns all 16 and revalidates");
        }
        x += 9;
        towerX=x; towerY=y; towerZ=z;
        clear(w,x,y,z);
        w.setBlock(x,y,z-2,Blocks.stone);
        machine(p,x,y,z,ItemList.Distillation_Tower,ForgeDirection.NORTH);
        machine(p,x,y,z+1,ItemList.Hatch_Energy_MV,ForgeDirection.DOWN);
        machine(p,x-1,y,z+1,ItemList.Hatch_Maintenance,ForgeDirection.WEST);
        machine(p,x+1,y,z+1,ItemList.Hatch_Input_LV,ForgeDirection.EAST);
        for (int layer=1;layer<6;layer++) machine(p,x+1,y+layer,z+1,ItemList.Hatch_Output_LV,ForgeDirection.EAST);
        p.inventory.mainInventory[1]=new ItemStack(GregTechAPI.sBlockCasings4,64,1);
        require(new Settings(terminal).buildMode == Settings.BuildMode.SMART, "default smart mode");
        require(container.enchantItem(p,17) && new Settings(terminal).buildMode == Settings.BuildMode.FAST,
            "fast mode");
        require(container.enchantItem(p,17) && new Settings(terminal).buildMode == Settings.BuildMode.PRECISE,
            "precise mode");
        use(p,x,y,z,false);
        use(p,x,y,z,true);
        int budget = ConfigurationHandler.INSTANCE.getAutoPlaceBudget();
        int first = 64 - p.inventory.mainInventory[1].stackSize;
        require(first == Math.min(41, budget), "tower follows configured placement budget");
        if (ConfigurationHandler.INSTANCE.getAutoPlaceInterval() > 0 && first < 41) {
            recordLastUse(p, System.currentTimeMillis());
            useImmediately(p, x, y, z, true);
            require(64 - p.inventory.mainInventory[1].stackSize == first, "tower respects native StructureLib cooldown");
        }
        for (int remaining = 41 - first; remaining > 0; remaining -= budget) use(p, x, y, z, true);
        require(container.enchantItem(p,17) && new Settings(terminal).buildMode == Settings.BuildMode.SMART,
            "return to smart mode");
        log("PASS tower honors native StructureLib budget and cooldown");
        IGregTechTileEntity gt=(IGregTechTileEntity)w.getTileEntity(x,y,z);
        require(((MTEDistillationTower)gt.getMetaTileEntity()).checkStructure(true,gt),"6-storey distillation tower formed");
        require(w.isAirBlock(x,y+6,z+1) && w.getBlock(x,y+5,z+1)==GregTechAPI.sBlockCasings4,"tower roof");
        local.gtnh.terminal.MeasuredStructure measured = ((local.gtnh.terminal.MeasuredStructure.Source)
            gt.getMetaTileEntity()).terminalMeasurement();
        require(measured != null && measured.bounds.size(1)==6 && measured.bounds.min(1)==y,
            "observed tower height from the GT check, independent of projector defaults");
        log("PASS six-layer tower forms with preinstalled per-layer output hatches and measured height 6");
        checkChannelReplacement(p, x + 16, y, z);
        checkPipeReplacement(p, x + 35, y, z);
        checkPlasmaForgeReplacement(p, x + 12, y + 65, z);
        checkUnloadedTraversal(p, y);
        p.setSneaking(false);
    }

    private static void checkUnloadedTraversal(EntityPlayerMP player, int y) {
        World world = player.worldObj;
        int x = 40014, z = 40014;
        ((net.minecraft.world.WorldServer) world).theChunkProviderServer.loadChunk(x >> 4, z >> 4);
        machine(player, x, y, z, ItemList.MegaDistillationTower, ForgeDirection.NORTH);
        require(!world.blockExists(x + 3, y, z), "unloaded neighbor chunk fixture");
        player.capabilities.isCreativeMode = true;
        use(player, x, y, z, true);
        player.capabilities.isCreativeMode = false;
        require(world.isAirBlock(x - 1, y, z) && !world.blockExists(x + 3, y, z),
            "creative construction rejects the entire partial scan without loading the neighbor");
        log("PASS partial structure scan rejects construction across an unloaded chunk");
    }

    private static void checkChannelReplacement(EntityPlayerMP player, int x, int y, int z) {
        World world = player.worldObj;
        machine(player, x, y, z, ItemList.LargeThermalRefinery, ForgeDirection.NORTH);
        ItemStack setup = new ItemStack(AdvancedTerminal.ITEM);
        Settings.setChannel(setup, Settings.COIL, 1);
        Settings.setChannel(setup, "solenoid", 4);
        Settings.setChannel(setup, Settings.GLASS, 2);
        ItemStack[] inventory = player.inventory.mainInventory.clone();
        Arrays.fill(player.inventory.mainInventory, null);
        player.inventory.mainInventory[player.inventory.currentItem] = setup;
        player.capabilities.isCreativeMode = true;
        Container container = new TerminalContainer(player);
        require(container.enchantItem(player, 8), "enable AE without a binding");
        use(player, x, y, z, true);
        require(container.enchantItem(player, 8), "use backpack for replacement");
        Block coils = GregTechAPI.sBlockCasings5;
        Block solenoids = GregTechAPI.sSolenoidCoilCasings;
        int oldCoil = BlockCasings5.getMetaFromCoilHeat(HeatingCoilLevel.LV);
        int newCoil = BlockCasings5.getMetaFromCoilHeat(HeatingCoilLevel.HV);
        ItemStack glass = new ItemStack(GlassTier.getGlassList().get(1).getLeft(), 1, GlassTier.getGlassList().get(1).getRight());
        require(countNear(world, x, y, z, coils, oldCoil) == 16
            && countNear(world, x, y, z, solenoids, 3) == 6, "centrifuge old channel tiers");

        require(Arrays.stream(player.inventory.mainInventory).filter(stack -> stack != null).count() == 1,
            "creative generic build uses no backpack or ME supplies");
        Settings.setChannel(setup, Settings.COIL, 3);
        Settings.setChannel(setup, "solenoid", 5);
        player.inventory.mainInventory[5] = new ItemStack(coils, 15, newCoil);
        player.inventory.mainInventory[6] = new ItemStack(solenoids, 6, 4);
        player.inventory.mainInventory[7] = glass.copy();
        require(container.enchantItem(player, 5), "enable structure replacement");
        use(player, x, y, z, true);
        require(countNear(world, x, y, z, coils, newCoil) == 15 && player.inventory.mainInventory[5] == null,
            "creative replacement observes backpack shortage and consumes real supplies");
        player.inventory.mainInventory[5] = new ItemStack(coils, 1, newCoil);
        use(player, x, y, z, true);
        require(countNear(world, x, y, z, coils, newCoil) == 16
            && countNear(world, x, y, z, solenoids, 4) == 6, "one use swaps heating coils and solenoids");
        require(countNear(world, x, y, z, Block.getBlockFromItem(glass.getItem()), glass.getItemDamage()) == 6
            && player.inventory.mainInventory[7].isItemEqual(glass)
            && player.inventory.mainInventory[7].stackSize == 1, "unchanged glass and glass inventory");
        require(backpackCount(player, new ItemStack(coils, 1, oldCoil)) == 16
            && backpackCount(player, new ItemStack(solenoids, 1, 3)) == 6
            && player.inventory.mainInventory[5] == null && player.inventory.mainInventory[6] == null,
            "creative replacement still consumes exact upgrades and refunds old materials to the backpack");
        player.capabilities.isCreativeMode = false;
        System.arraycopy(inventory, 0, player.inventory.mainInventory, 0, inventory.length);
        log("PASS empty-inventory creative centrifuge build, partial backpack replacement and full refunds");
    }

    private static int backpackCount(EntityPlayerMP player, ItemStack item) {
        return Arrays.stream(player.inventory.mainInventory).filter(stack -> stack != null && stack.isItemEqual(item))
            .mapToInt(stack -> stack.stackSize).sum();
    }

    private static void checkPlasmaForgeReplacement(EntityPlayerMP player, int x, int y, int z) {
        World world = player.worldObj;
        machine(player, x, y, z, ItemList.Machine_Multi_PlasmaForge, ForgeDirection.NORTH);
        IConstructable forge = (IConstructable) ((IGregTechTileEntity) world.getTileEntity(x, y, z)).getMetaTileEntity();
        ItemStack terminal = new ItemStack(AdvancedTerminal.ITEM);
        Settings.setChannel(terminal, Settings.COIL, 1);
        forge.construct(terminal, false);
        Block coils = GregTechAPI.sBlockCasings5;
        int old = BlockCasings5.getMetaFromCoilHeat(HeatingCoilLevel.LV);
        int next = BlockCasings5.getMetaFromCoilHeat(HeatingCoilLevel.MV);
        require(countVolume(world, x, y, z, 35, coils, old) == 2112, "plasma forge has all 2112 original coils");
        ItemStack[] backpack = player.inventory.mainInventory.clone();
        Arrays.fill(player.inventory.mainInventory, null);
        player.inventory.mainInventory[0] = terminal;
        for (int i = 1; i <= 33; i++) {
            ItemStack coil = new ItemStack(coils, 64, next);
            if (i == 1) coil.setStackDisplayName("QA coil");
            player.inventory.mainInventory[i] = coil;
        }
        Settings.setChannel(terminal, Settings.COIL, 2);
        Container container = new TerminalContainer(player);
        require(container.enchantItem(player, 5), "enable plasma forge replacement");
        use(player, x, y, z, true);
        require(countVolume(world, x, y, z, 35, coils, next) == 2112
            && backpackCount(player, new ItemStack(coils, 1, old)) == 2112, "plasma forge swaps and refunds all 2112 coils");
        System.arraycopy(backpack, 0, player.inventory.mainInventory, 0, backpack.length);
        log("PASS plasma forge swaps and refunds all 2112 heating coils");
    }

    private static int countVolume(World world, int x, int y, int z, int radius, Block block, int meta) {
        int count = 0;
        for (int a = x - radius; a <= x + radius; a++) {
            for (int b = y - 3; b <= Math.min(255, y + radius + 14); b++) {
                for (int c = z - radius; c <= z + radius; c++) {
                    if (world.blockExists(a, b, c) && world.getBlock(a, b, c) == block
                        && world.getBlockMetadata(a, b, c) == meta) count++;
                }
            }
        }
        return count;
    }

    private static int countNear(World world, int x, int y, int z, Block block, int meta) {
        int count = 0;
        for (int a = x - 8; a <= x + 8; a++) {
            for (int b = y - 8; b <= y + 8; b++) {
                for (int c = z - 8; c <= z + 8; c++) {
                    if (world.getBlock(a, b, c) == block && world.getBlockMetadata(a, b, c) == meta) count++;
                }
            }
        }
        return count;
    }

    private static void checkPipeReplacement(EntityPlayerMP player, int x, int y, int z) {
        World world = player.worldObj;
        machine(player, x, y, z, ItemList.Machine_Multi_Autoclave, ForgeDirection.NORTH);
        IGregTechTileEntity tile = (IGregTechTileEntity) world.getTileEntity(x, y, z);
        IConstructable autoclave = (IConstructable) tile.getMetaTileEntity();
        ItemStack setup = new ItemStack(AdvancedTerminal.ITEM);
        Settings.setChannel(setup, "item_pipe", 7);
        Settings.setChannel(setup, "pipe", 1);
        Settings.setChannel(setup, Settings.GLASS, 2);
        autoclave.construct(setup, false);
        Block itemPipe = GregTechAPI.sBlockCasings11;
        Block fluidPipe = GregTechAPI.sBlockCasings2;
        require(countNear(world, x, y, z, itemPipe, 6) == 7, "autoclave item pipes at tier seven");

        ItemStack saved = player.getHeldItem();
        player.inventory.mainInventory[player.inventory.currentItem] = setup;
        player.inventory.mainInventory[10] = new ItemStack(fluidPipe, 14, 13);
        player.inventory.mainInventory[11] = new ItemStack(itemPipe, 7, 7);
        Settings.setChannel(setup, "pipe", 2);
        Container container = new TerminalContainer(player);
        require(container.enchantItem(player, 5), "enable autoclave structure replacement");
        use(player, x, y, z, true);
        require(countNear(world, x, y, z, fluidPipe, 13) == 14 && countNear(world, x, y, z, itemPipe, 6) == 7
            && player.inventory.mainInventory[11].stackSize == 7, "fluid pipe changes without touching set tier seven item pipes");

        Block oldGlass = GlassTier.getGlassList().get(1).getLeft();
        int glassIndex = 0;
        while (GlassTier.getGlassList().get(glassIndex).getLeft() == oldGlass) glassIndex++;
        Block newGlass = GlassTier.getGlassList().get(glassIndex).getLeft();
        int glassMeta = GlassTier.getGlassList().get(glassIndex).getRight();
        Settings.setChannel(setup, "item_pipe", 8);
        Settings.setChannel(setup, Settings.GLASS, glassIndex + 1);
        player.inventory.mainInventory[12] = new ItemStack(newGlass, 42, glassMeta);
        use(player, x, y, z, true);
        require(countNear(world, x, y, z, itemPipe, 7) == 7 && countNear(world, x, y, z, fluidPipe, 13) == 14,
            "autoclave item pipes upgrade to tier eight while fluid pipes stay the same");
        require(countNear(world, x, y, z, newGlass, glassMeta) == 42, "autoclave glass swaps to a different block");
        player.inventory.mainInventory[player.inventory.currentItem] = saved;
        log("PASS autoclave replaces pipe channels independently and swaps between glass block types");
    }
    private static void checkAssemblyLength(ItemStack held) {
        try {
            int id = ItemList.Machine_Multi_Assemblyline.get(1).getItemDamage();
            IConstructable assemblyLine = (IConstructable) GregTechAPI.METATILEENTITIES[id];
            Method trigger = Settings.class.getDeclaredMethod("trigger", ItemStack.class, IConstructable.class);
            trigger.setAccessible(true);
            ItemStack generated = (ItemStack) trigger.invoke(new Settings(held), held, assemblyLine);
            require(Settings.channel(generated, Settings.LENGTH) == 8, "four repeat pieces set assembly line length");
            ItemStack copied = held.copy();
            Settings.setChannel(copied, Settings.LENGTH, 13);
            generated = (ItemStack) trigger.invoke(new Settings(copied), copied, assemblyLine);
            require(Settings.channel(generated, Settings.LENGTH) == 13, "copied assembly line length overrides repeats");
            log("PASS assembly line length uses repeat pieces and retains explicit copied value");
            IConstructable tank = (IConstructable) Arrays.stream(GregTechAPI.METATILEENTITIES)
                .filter(machine -> machine != null && machine.getClass().getSimpleName().equals("MTEYottaFluidTank"))
                .findFirst().orElseThrow(() -> new AssertionError("Yotta tank registry"));
            generated = (ItemStack) trigger.invoke(new Settings(held), held, tank);
            require(generated.stackSize == 4 && Settings.channel(generated, Settings.GLASS) == 1,
                "Yotta tank consumes repeat pieces on the master channel without changing default glass");
            log("PASS Yotta tank repeat count uses native master channel");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("check assembly line channel", e);
        }
    }
    private void checkRecipe(EntityPlayerMP p) {
        Container empty = new Container(){public boolean canInteractWith(net.minecraft.entity.player.EntityPlayer player){return true;}};
        InventoryCrafting grid=new InventoryCrafting(empty,3,3);
        CraftingManager recipes = CraftingManager.getInstance();
        ItemStack screw = OreDictionary.getOres("screwStainlessSteel").get(0);
        ItemStack plate = OreDictionary.getOres("plateStainlessSteel").get(0);
        ItemStack projector = new ItemStack(StructureLibAPI.getDefaultHologramItem());
        for (int i = 0; i < 9; i++) {
            grid.setInventorySlotContents(i, i == 4 ? projector : (i % 2 == 0 ? screw : plate).copy());
        }
        ItemStack output = recipes.findMatchingRecipe(grid,p.worldObj);
        require(output != null && output.getItem() == AdvancedTerminal.ITEM && output.stackSize == 1,
            "one terminal from the StructureLib projector and stainless parts");
        log("PASS 4 x " + screw.getDisplayName() + ", 4 x " + plate.getDisplayName() + ", 1 x "
            + projector.getDisplayName() + " -> 1 x " + output.getDisplayName());
        ItemStack steelScrew = OreDictionary.getOres("screwSteel").get(0);
        ItemStack steelPlate = OreDictionary.getOres("plateSteel").get(0);
        for (int slot : new int[]{0,1,4}) {
            ItemStack original = grid.getStackInSlot(slot);
            grid.setInventorySlotContents(slot, slot == 4 ? new ItemStack(Items.book)
                : (slot == 0 ? steelScrew : steelPlate).copy());
            output = recipes.findMatchingRecipe(grid,p.worldObj);
            require(output == null || output.getItem() != AdvancedTerminal.ITEM, "wrong ingredient at " + slot);
            grid.setInventorySlotContents(slot,original);
        }
        log("PASS rejects ordinary steel screw, ordinary steel plate and book substitutions");
        for (int i : new int[]{0,2,6,8}) grid.setInventorySlotContents(i,steelScrew.copy());
        for (int i : new int[]{3,5}) grid.setInventorySlotContents(i,steelPlate.copy());
        grid.setInventorySlotContents(1,OreDictionary.getOres("paneGlass").get(0).copy());
        grid.setInventorySlotContents(4,new ItemStack(Items.book));
        grid.setInventorySlotContents(7,new ItemStack(Items.redstone));
        output = recipes.findMatchingRecipe(grid,p.worldObj);
        require(output == null || output.getItem() != AdvancedTerminal.ITEM, "old terminal recipe removed");
        log("PASS old steel, glass, book and redstone recipe removed");
    }
    private static void clear(World world,int x,int y,int z){
        for(int i=-3;i<=3;i++)for(int j=0;j<8;j++)for(int k=-3;k<=3;k++)world.setBlockToAir(x+i,y+j,z+k);
    }
    static void machine(EntityPlayerMP p,int x,int y,int z,IItemContainer item,ForgeDirection face) {
        ItemStack stack=item.get(1);
        p.worldObj.setBlockToAir(x,y,z);
        require(((ItemBlock)stack.getItem()).placeBlockAt(stack,p,p.worldObj,x,y,z,1,.5f,.5f,.5f,stack.getItemDamage()),"place "+item);
        ((IGregTechTileEntity)p.worldObj.getTileEntity(x,y,z)).setFrontFacing(face);
    }
    private static int count(World w,int x,int y,int z,Block block,int meta){
        int n=0;
        for(int i=-3;i<=3;i++)for(int j=0;j<4;j++)for(int k=-3;k<=3;k++)
            if(w.getBlock(x+i,y+j,z+k)==block && w.getBlockMetadata(x+i,y+j,z+k)==meta)n++;
        return n;
    }
    static void use(EntityPlayerMP p,int x,int y,int z,boolean sneak){
        recordLastUse(p, 0);
        useImmediately(p, x, y, z, sneak);
    }
    @SuppressWarnings("unchecked")
    private static void recordLastUse(EntityPlayerMP player, long value) {
        try {
            Field field = ConstructableUtility.class.getDeclaredField("lastUse");
            field.setAccessible(true);
            ((Map<EntityPlayerMP, Long>) field.get(null)).put(player, value);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("StructureLib cooldown fixture", exception);
        }
    }
    private static void useImmediately(EntityPlayerMP p,int x,int y,int z,boolean sneak){
        p.setSneaking(sneak);
        require(AdvancedTerminal.ITEM.onItemUseFirst(p.getHeldItem(),p,p.worldObj,x,y,z,2,.5f,.5f,.5f),"controller interaction");
    }
    static void require(boolean ok,String what){if(!ok) throw new AssertionError(what);}
    static void log(String what){System.out.println("[TerminalValidation] "+what);}
    private void write(String result){
        log(result);
        try {Files.write(new File(directory,"terminal-validation-result.txt").toPath(),Arrays.asList(result),StandardCharsets.UTF_8);}
        catch(Exception e){throw new RuntimeException(e);}
    }
}
