package local.gtnh.terminal.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import com.gtnewhorizon.structurelib.StructureLib;
import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import cpw.mods.fml.common.Loader;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.HeatingCoilLevel;
import gregtech.common.blocks.BlockCasings5;
import local.gtnh.terminal.AdvancedTerminal;
import local.gtnh.terminal.ControllerProfile;
import local.gtnh.terminal.Cleanroom;
import local.gtnh.terminal.Cleanroom.Axis;
import local.gtnh.terminal.Settings;
import local.gtnh.terminal.ProjectionShape;
import local.gtnh.terminal.StructureTiers;
import local.gtnh.terminal.TerminalContainer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.StatCollector;

public final class TerminalScreen extends TerminalPanelScreen {
    private static final int WIDTH = PANEL_WIDTH, HEIGHT = 280;
    private static final int PRIMARY_X = 82;
    private static final int CHOICE_HEIGHT = 24;
    private static final int FIRST_ROW_Y = 24;
    private static final int CONTROLLER_SIZE = 24, CONTROLLER_Y = 7;
    private static final int CONTROLLER_X = PADDING;
    private static final int CHANNEL_ROW_Y = 31, CHANNEL_ROW_HEIGHT = 23;
    private static final int FOOTER_HEIGHT = 14, FOOTER_BOTTOM = 12;
    private static final int FOOTER_Y = HEIGHT - FOOTER_BOTTOM - FOOTER_HEIGHT;
    private static final int RESULT_ROWS = 9;
    private static final int OP_Y = 42, MATERIAL_Y = 68, REPEAT_Y = 94;
    private static final int MODE_Y = 120, SHELL_Y = 146, AE_Y = 172, PROJECT_Y = 246;
    private static final int PRESETS=28, BILL=29, SCOPE=30;
    private PresetPanel presets;
    private static final int BAG = 27, HOTBAR_Y = 200, SLOT_SIZE = 22;
    private boolean backpack;
    private static final int TOGGLE_HEIGHT = 22;
    private static final int FIRST_RESULT = 40;
    private static final int OTHER = 12, BACK = 13, UP = 14, DOWN = 15, APPLY = 16;
    private static final int MACHINE = 10, ALL = 11, TIER = 25, DIMENSIONS = 26, PROJECT = 18;
    private boolean hasController, hasTiers, hasDimensions, projectable, validNumber = true;
    private Set<String> machineKeys = java.util.Collections.emptySet();
    private String geometry = "";
    private ItemStack lastProfile;
    private Map<String, Integer> profileChannels;
    private int profileRepeat;
    private int numberPage, glassPage;

    private enum Menu { MAIN, PRESETS, OTHER, MACHINE, DIMENSIONS, ROOM, TIERS, GLASS_TIER, VALUES, NUMBER }
    private static final int ROOM_FIRST = 60, ROOM_RESET = 69;
    private Cleanroom room;
    private Axis editingAxis;
    private Menu menu = Menu.MAIN;
    private Menu channelMenu = Menu.MAIN;
    private String channel;
    private Integer glassTier;
    private int offset;
    private int displayedGlass = -1;
    private ItemStack glassIcon;
    private HeatingCoilLevel displayedCoil;
    private ItemStack coilIcon;
    private GuiTextField number;
    private final List<Option> options = new ArrayList<>();
    private final List<TerminalButton> rows = new ArrayList<>();
    private GuiButton up, down;
    private GuiButton clicked;
    private int channelPage;

    public TerminalScreen(TerminalContainer container) {
        super(container, HEIGHT);
    }

    @Override
    public void initGui() {
        super.initGui();
        rebuild();
    }

    private ItemStack held() {
        return mc.thePlayer == null ? null : mc.thePlayer.getHeldItem();
    }

    void home() { open(Menu.MAIN); }

    void rebuild() {
        if (number != null) {
            number.setFocused(false);
            number = null;
        }
        buttonList.clear();
        rows.clear();
        int right = WIDTH - PADDING;
        int contentWidth = right - PADDING;
        if (menu == Menu.MAIN) {
            profile();
            for (int i = 0; i < 3; i++) {
                button(Settings.BUILD + i, PRIMARY_X + i*71, OP_Y, 68, TOGGLE_HEIGHT, tr("action" + i));
                if (!backpack) button(Settings.SPEED + i, PRIMARY_X + i*71, MODE_Y, 68, TOGGLE_HEIGHT,
                    tr("mode" + Settings.BuildMode.values()[i]));
            }
            button(OTHER, PADDING, MATERIAL_Y, contentWidth, TOGGLE_HEIGHT, tr("materials"));
            button(TIER, right - 100, 8, 100, TOGGLE_HEIGHT, "").visible = hasTiers;
            if (room == null) {
                button(2, PRIMARY_X, REPEAT_Y, 25, TOGGLE_HEIGHT, "-");
                button(3, right - 25, REPEAT_Y, 25, TOGGLE_HEIGHT, "+");
                button(DIMENSIONS, PRIMARY_X + 29, REPEAT_Y, right - PRIMARY_X - 58, TOGGLE_HEIGHT, "").visible = hasDimensions;
            } else button(DIMENSIONS,PRIMARY_X,REPEAT_Y,right-PRIMARY_X,TOGGLE_HEIGHT,tr("roomEdit"));
            if (!backpack) {
                button(4, PRIMARY_X, SHELL_Y, right - PRIMARY_X, TOGGLE_HEIGHT, "");
                button(8, PRIMARY_X, AE_Y, right - PRIMARY_X, TOGGLE_HEIGHT, "");
            }
            button(BAG,PADDING,HOTBAR_Y,68,TOGGLE_HEIGHT,tr(backpack ? "bagClose" : "bagOpen"));
            button(PRESETS,PADDING,PROJECT_Y,74,25,tr("presets"));
            button(BILL,86,PROJECT_Y,78,25,tr("billTitle"));
            button(PROJECT,168,PROJECT_Y,124,25,tr("project"));
            return;
        }
        button(BACK, PADDING, 5, 23, 18, "<");
        if (menu==Menu.PRESETS) { presets.build(); return; }
        if (menu == Menu.ROOM) {
            for (Axis axis : Axis.values()) {
                int y = 48 + axis.ordinal()*32, id = ROOM_FIRST + 3*axis.ordinal();
                int n = room.get(axis);
                button(id,122,y,30,24,"-").enabled = n > axis.min;
                button(id+1,156,y,96,24,Integer.toString(n));
                button(id+2,256,y,30,24,"+").enabled = n < 15;
            }
            button(ROOM_RESET,14,243,129,24,tr("roomReset"));
            button(ROOM_RESET+1,157,243,129,24,tr("roomDoneButton"));
            return;
        }
        if (menu == Menu.MACHINE || menu == Menu.OTHER) {
            TerminalButton machine = button(MACHINE, 156, 5, 66, 18, tr("thisMachine"));
            machine.selected = menu == Menu.MACHINE;
            machine.enabled = hasController;
            button(ALL, 226, 5, 66, 18, tr("allMaterials")).selected = menu == Menu.OTHER;
        }

        if (menu == Menu.NUMBER) {
            validNumber = true;
            number = new NumericField(fontRendererObj, 18, 67, WIDTH - 36, 14,false);
            number.setEnableBackgroundDrawing(false);
            number.setMaxStringLength(8);
            int current = editingAxis == null ? Settings.channel(held(), channel) : room.get(editingAxis);
            if (current > 0) number.setText(Integer.toString(current));
            number.setFocused(true);
            if (editingAxis != null) number.setSelectionPos(0);
            button(APPLY, 14, 90, WIDTH - 28, 20, tr("apply"));
            return;
        }
        boolean channelList = isChannelList(menu);
        int first = channelList ? CHANNEL_ROW_Y : FIRST_ROW_Y;
        int rowHeight = channelList ? CHANNEL_ROW_HEIGHT : CHOICE_HEIGHT;
        for (int i = 0; i < RESULT_ROWS; i++) {
            rows.add(button(FIRST_RESULT + i, PADDING, first + (rowHeight + 1) * i, contentWidth, rowHeight, ""));
        }
        up = button(UP, PADDING, FOOTER_Y, 23, FOOTER_HEIGHT, "^");
        down = button(DOWN, right - 23, FOOTER_Y, 23, FOOTER_HEIGHT, "v");
        refreshRows();
    }

    @SuppressWarnings("unchecked")
    TerminalButton button(int id, int x, int y, int width, int height, String text) {
        TerminalButton button = new TerminalButton(id, guiLeft + Math.round(x * panelScale),
            guiTop + Math.round(y * panelScale), width, height, text, id == DIMENSIONS || id == OTHER || id == TIER, panelScale);
        buttonList.add(button);
        return button;
    }

    private void profile() {
        ItemStack stack = held();
        if (stack == null || ItemStack.areItemStacksEqual(stack, lastProfile)) return;
        lastProfile = stack.copy();
        // Speed, operation and ME toggles must not reconstruct a large machine on the render thread.
        int repeat = new Settings(stack).repeat;
        Map<String, Integer> channels = new HashMap<>();
        ChannelDataAccessor.iterateChannelData(stack).forEach(entry -> channels.put(entry.getKey(), entry.getValue()));
        if (repeat == profileRepeat && channels.equals(profileChannels)) return;
        profileChannels = channels;
        profileRepeat = repeat;
        ItemStack controller = ControllerProfile.selected(stack);
        hasController = controller != null;
        room = Cleanroom.matches(controller) ? Cleanroom.read(stack) : null;
        machineKeys = ControllerProfile.channels(controller);
        hasTiers = controller != null && !StructureTiers.choices(controller).isEmpty();
        geometry = "";
        projectable = false;
        if (controller != null) {
            ProjectionShape shape = ProjectionShape.read(stack,machineKeys);
            projectable = shape != null;
            geometry = shape == null ? tr("nativeOnly") : StatCollector.translateToLocalFormatted(
                "terminal.geometry",shape.width(),shape.height(),shape.depth());
        }
        hasDimensions = room != null || !dimensions().isEmpty();
        if (room != null) geometry = roomSize();
    }

    private String roomSize() {
        return StatCollector.translateToLocalFormatted("terminal.roomSize",room.length,room.width,room.height);
    }

    private void saveRoom(Axis axis, int value) {
        ItemStack stack = held();
        if (!Cleanroom.matches(ControllerProfile.selected(stack))) { open(Menu.MAIN); return; }
        if (axis == null) Cleanroom.reset(stack);
        else Cleanroom.read(stack).set(stack,axis,value);
        StructureLib.instance().proxy().uploadChannels(stack);
        open(Menu.ROOM);
    }

    private List<String> dimensions() {
        List<String> result = new ArrayList<>();
        for (String key : new String[] {Settings.HEIGHT, Settings.LENGTH}) {
            if (machineKeys.contains(key) || copiedDimension(key) > 0) result.add(key);
        }
        return result;
    }

    private int copiedDimension(String key) {
        return hasController && !machineKeys.contains(key) ? 0 : Settings.channel(held(),key);
    }

    private void openMaterials() {
        profile();
        // A selected controller with zero adjustable parts is still a selected controller.
        open(hasController ? Menu.MACHINE : Menu.OTHER);
    }

    private void open(Menu view) {
        if (menu==Menu.PRESETS) presets.stop();
        if (view==Menu.PRESETS) presets=new PresetPanel(this);
        backpack = false;
        if (view != Menu.NUMBER) editingAxis = null;
        if (view == Menu.ROOM) {
            profile();
            if (room == null) { open(Menu.MAIN); return; }
        }
        menu = view;
        offset = 0;
        options.clear();
        if (isChannelList(view)) {
            Iterable<String> keys = view == Menu.DIMENSIONS ? dimensions()
                : ChannelCatalog.materials(held(),machineKeys,view == Menu.MACHINE);
            for (String key : keys) {
                int selected = Settings.channel(held(), ChannelCatalog.nativeChannel(key));
                String label = labelFor(key);
                ItemStack icon = null;
                if (Settings.COIL.equals(key)) {
                    HeatingCoilLevel coil = new Settings(held()).material();
                    icon = coilItem(coil);
                    label += "  ·  " + coilLabel(coil);
                } else if (Settings.GLASS.equals(key)) {
                    label += "  ·  " + glassLabel();
                    icon = glassIcon;
                } else if (selected > 0) label += "  ·  " + ChannelCatalog.valueLabel(key, selected);
                else if (view == Menu.DIMENSIONS) label += "  ·  " + tr("useRepeat");
                options.add(new Option(label, icon, () -> {
                    channelPage = offset;
                    channelMenu = view;
                    if (Settings.GLASS.equals(key)) open(Menu.GLASS_TIER);
                    else openChannel(key, null);
                }));
            }
        } else if (view == Menu.TIERS) {
            ItemStack controller = ControllerProfile.selected(held());
            boolean replacing = new Settings(held()).replaceBlocks;
            int selected = Settings.channel(held(), ControllerProfile.TIER);
            int currentTier = replacing ? selected : Math.max(1, selected);
            if (replacing) options.add(new Option(tr("keepTier"), null, currentTier == 0, () -> selectTier(controller, 0)));
            for (int value : StructureTiers.choices(controller)) {
                options.add(new Option(tierLabel(controller, value), null, value == currentTier,
                    () -> selectTier(controller, value)));
            }
        } else if (view == Menu.GLASS_TIER) {
            int current = Settings.channel(held(), Settings.GLASS);
            Integer voltage = ChannelCatalog.glassTier(current);
            options.add(new Option(tr("auto"), null, current == 0, () -> select(Settings.GLASS, 0)));
            for (Integer tier : ChannelCatalog.glassTiers()) {
                options.add(new Option(ChannelCatalog.voltage(tier), null, tier.equals(voltage), () -> {
                    glassPage = offset;
                    openChannel(Settings.GLASS, tier);
                }));
            }
        } else if (view == Menu.VALUES) {
            boolean farmGroup = ChannelCatalog.isFarmGroup(channel);
            int current = Settings.channel(held(), ChannelCatalog.nativeChannel(channel));
            if (!Settings.GLASS.equals(channel)) {
                options.add(new Option(tr(farmGroup ? "farmDefault" : "auto"), null, current == 0, () -> select(channel, 0)));
            }
            for (ChannelCatalog.Choice choice : ChannelCatalog.choices(channel, glassTier)) {
                String label = farmGroup ? choice.name : choice.value + "  " + choice.name;
                options.add(new Option(label, choice.item, current == choice.value, () -> select(channel, choice.value)));
            }
            if (!Settings.GLASS.equals(channel) && !farmGroup) options.add(new Option(tr("manual"), () -> { numberPage = offset; open(Menu.NUMBER); }));
        }
        rebuild();
    }

    private void selectTier(ItemStack controller, int value) {
        if (!ItemStack.areItemStacksEqual(controller, ControllerProfile.selected(held()))) {
            open(Menu.MAIN);
            return;
        }
        channelMenu = Menu.MAIN;
        channelPage = 0;
        select(ControllerProfile.TIER, value);
    }

    private static String tierLabel(ItemStack controller, int value) {
        String name = "T" + value;
        if (ControllerProfile.steam(controller) && value <= 2) name += "  " + tr(value == 1 ? "lowPressure" : "highPressure");
        return name;
    }

    private void openChannel(String name, Integer tier) {
        channel = name;
        glassTier = tier;
        open(Menu.VALUES);
    }

    private void back() {
        if (menu==Menu.PRESETS && presets.back()) return;
        switch (menu) {
            case TIERS: open(Menu.MAIN); break;
            case NUMBER:
                if (editingAxis != null) open(Menu.ROOM);
                else { open(Menu.VALUES); scroll(numberPage); }
                break;
            case VALUES:
                if (Settings.GLASS.equals(channel)) { open(Menu.GLASS_TIER); scroll(glassPage); }
                else returnToChannelMenu();
                break;
            case GLASS_TIER:
                returnToChannelMenu();
                break;
            default: open(Menu.MAIN); break;
        }
    }

    private void select(String name, int value) {
        ItemStack stack = held();
        if (stack == null || stack.getItem() != AdvancedTerminal.ITEM) return;
        Settings.setChannel(stack, ChannelCatalog.nativeChannel(name), value);
        StructureLib.instance().proxy().uploadChannels(stack);
        returnToChannelMenu();
    }

    private void returnToChannelMenu() {
        open(channelMenu);
        if (isChannelList(channelMenu)) scroll(channelPage);
    }

    private static boolean isChannelList(Menu view) {
        return view == Menu.OTHER || view == Menu.MACHINE || view == Menu.DIMENSIONS;
    }

    boolean dropController(ItemStack item, int mouseX, int mouseY) {
        if (menu != Menu.MAIN || held() == null || !overHeader(mouseX, mouseY)) return false;
        if (!chooseController(item)) {
            mc.thePlayer.addChatMessage(new ChatComponentTranslation("terminal.controllerUnsupported"));
            return true;
        }
        item.stackSize = 0; // NEI passes a drag preview (or a copy of the cursor stack).
        return true;
    }

    boolean chooseController(ItemStack item) {
        ItemStack terminal = held();
        if (menu != Menu.MAIN || !MachinePresets.choose(terminal,item)) return false;
        open(Menu.MAIN);
        return true;
    }

    // Read-only views into the player's inventory. These are not container slots and
    // must never participate in vanilla cursor transfers or NEI's virtual-stack drag.
    private static int inventoryX(int index) {
        return PRIMARY_X + Math.round((index%9) * (WIDTH-PADDING-PRIMARY_X-SLOT_SIZE) / 8f);
    }

    private static int inventoryY(int index) {
        return index < 9 ? HOTBAR_Y : HOTBAR_Y-76 + (index/9-1)*24;
    }

    private int inventoryAt(int x, int y) {
        if (menu != Menu.MAIN || x < PRIMARY_X || y < inventoryY(backpack ? 9 : 0) || y >= HOTBAR_Y+SLOT_SIZE)
            return -1;
        for (int i=0; i<(backpack ? 36 : 9); i++) {
            int dx=x-inventoryX(i), dy=y-inventoryY(i);
            if (dx>=0 && dx<SLOT_SIZE && dy>=0 && dy<SLOT_SIZE) return i;
        }
        return -1;
    }

    private void toggleBackpack() {
        backpack = !backpack;
        rebuild();
    }

    private boolean overHeader(int mouseX, int mouseY) {
        int x = panelCoordinate(mouseX,guiLeft), y = panelCoordinate(mouseY,guiTop);
        return x >= PADDING && x < WIDTH-PADDING && y >= 4 && y < 35;
    }

    private boolean overController(int mouseX, int mouseY) {
        int x = panelCoordinate(mouseX, guiLeft);
        int y = panelCoordinate(mouseY, guiTop);
        return x >= CONTROLLER_X && x < CONTROLLER_X + CONTROLLER_SIZE
            && y >= CONTROLLER_Y && y < CONTROLLER_Y + CONTROLLER_SIZE;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        clicked = button;
    }

    private void activate(GuiButton button) {
        if (menu==Menu.PRESETS && button.id!=BACK) { presets.press(button.id); return; }
        if (menu == Menu.ROOM && button.id >= ROOM_FIRST) {
            if (button.id == ROOM_RESET) saveRoom(null,0);
            else if (button.id == ROOM_RESET+1) open(Menu.MAIN);
            else {
                int index = button.id-ROOM_FIRST;
                Axis axis = Axis.values()[index/3];
                int delta = (index%3-1)*(isShiftKeyDown()?5:1);
                if (delta == 0) { editingAxis=axis; open(Menu.NUMBER); }
                else saveRoom(axis,Math.max(axis.min,Math.min(15,room.get(axis)+delta)));
            }
            return;
        }
        switch (button.id) {
            case PRESETS: open(Menu.PRESETS); break;
            case BILL: openBill(); break;
            case BAG: toggleBackpack(); break;
            case OTHER: openMaterials(); break;
            case MACHINE: if (menu != Menu.MACHINE) open(Menu.MACHINE); break;
            case ALL: if (menu != Menu.OTHER) open(Menu.OTHER); break;
            case TIER: open(Menu.TIERS); break;
            case DIMENSIONS: open(room != null ? Menu.ROOM : Menu.DIMENSIONS); break;
            case PROJECT:
                if (((TerminalContainer)inventorySlots).pendingActions == 0 && projectable
                    && WorldProjection.begin(held(), ((TerminalContainer)inventorySlots).projectionReach)) mc.thePlayer.closeScreen();
                break;
            case BACK: back(); break;
            case UP: scroll(-RESULT_ROWS); break;
            case DOWN: scroll(RESULT_ROWS); break;
            case APPLY: applyNumber(); break;
            default:
                if (button.id >= FIRST_RESULT) options.get(offset + button.id - FIRST_RESULT).action.run();
                else {
                    int action = button.id;
                    if (isShiftKeyDown() && (action == 2 || action == 3)) action += 4;
                    Settings settings = new Settings(held());
                    if (action == settings.operation() || action == Settings.SPEED + settings.buildMode.ordinal()) return;
                    ((TerminalContainer)inventorySlots).pendingActions++;
                    mc.playerController.sendEnchantPacket(inventorySlots.windowId, action);
                }
        }
    }

    private void openBill() { /* BILL_HOME */ }

    @Override public void onGuiClosed() {
        if (presets!=null) presets.stop();
        if (mc.thePlayer!=null) MachinePresets.remember(held());
        super.onGuiClosed();
    }

    private void applyNumber() {
        validNumber = number.getText().matches("[0-9]{1,8}");
        if (editingAxis != null) {
            validNumber = validNumber && editingAxis.valid(Integer.parseInt(number.getText()));
            if (validNumber) saveRoom(editingAxis,Integer.parseInt(number.getText()));
            return;
        }
        if (validNumber) select(channel, Integer.parseInt(number.getText()));
    }

    private void scroll(int amount) {
        int end = isChannelList(menu) ? Math.max(0, options.size() - 1) / RESULT_ROWS * RESULT_ROWS
            : options.size() - RESULT_ROWS;
        offset = Math.max(0, Math.min(offset + amount, end));
        refreshRows();
    }

    private void refreshRows() {
        for (int i = 0; i < rows.size(); i++) {
            TerminalButton row = rows.get(i);
            row.visible = offset + i < options.size();
            if (row.visible) {
                Option option = options.get(offset + i);
                row.icon = option.icon;
                row.selected = option.selected;
                row.displayString = trim(option.label, row.labelWidth() - PADDING);
            } else row.icon = null;
        }
        up.enabled = offset > 0;
        down.enabled = offset + RESULT_ROWS < options.size();
    }

    @Override
    public void handleMouseInput() {
        int wheel = Mouse.getEventDWheel();
        if (wheel!=0 && menu==Menu.PRESETS) presets.scroll(wheel>0?-1:1);
        if (wheel != 0 && !rows.isEmpty()) {
            int x = Mouse.getEventX() * width / mc.displayWidth;
            int y = height - Mouse.getEventY() * height / mc.displayHeight - 1;
            if (x >= guiLeft && x < guiLeft + xSize && y >= guiTop && y < guiTop + ySize) {
                int step = isChannelList(menu) ? RESULT_ROWS : 1;
                scroll(wheel > 0 ? -step : step);
            }
        }
        super.handleMouseInput();
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        int index = inventoryAt(panelCoordinate(x,guiLeft),panelCoordinate(y,guiTop));
        if (index >= 0) {
            if ((button == 0 || button == 2) && mc.thePlayer.inventory.getItemStack() == null) {
                ItemStack item = mc.thePlayer.inventory.mainInventory[index];
                if (ControllerProfile.supported(item)) chooseController(item);
            }
            return;
        }
        if (button == 2 && menu == Menu.MAIN && mc.thePlayer.inventory.getItemStack() == null
            && Loader.isModLoaded("NotEnoughItems")
            && TerminalNei.middleClick(this,x,y,overController(x,y),ControllerProfile.selected(held()))) return;
        if (menu == Menu.MAIN && button == 1 && overController(x, y)) {
            ItemStack terminal = held();
            if (ControllerProfile.selected(terminal) != null) {
                MachinePresets.remember(terminal);
                ControllerProfile.clear(terminal);
                StructureLib.instance().proxy().uploadChannels(terminal);
                open(Menu.MAIN);
            }
            return;
        }
        if (menu==Menu.PRESETS) presets.click(panelCoordinate(x,guiLeft),panelCoordinate(y,guiTop),button);
        if (menu == Menu.NUMBER) number.mouseClicked(panelCoordinate(x, guiLeft), panelCoordinate(y, guiTop), button);
        clicked = null;
        super.mouseClicked(x, y, button);
        if (clicked != null) activate(clicked);
        else if (menu == Menu.MAIN && button == 0 && overController(x, y)
            && ControllerProfile.selected(held()) != null) openMaterials();
    }

    private int panelCoordinate(int screenPosition, int origin) {
        return (int) Math.floor((screenPosition - origin) / panelScale);
    }

    @Override
    protected void keyTyped(char character, int key) {
        if (menu==Menu.PRESETS && presets.key(character,key)) return;
        if (backpack && key == Keyboard.KEY_ESCAPE) { toggleBackpack(); return; }
        if (menu != Menu.MAIN && key == Keyboard.KEY_ESCAPE) {
            back();
            return;
        }
        if (menu == Menu.NUMBER) {
            if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) applyNumber();
            else { number.textboxKeyTyped(character, key); validNumber = true; }
            return;
        }
        if (!rows.isEmpty() && (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN)) {
            scroll(key == Keyboard.KEY_UP ? -1 : 1);
            return;
        }
        super.keyTyped(character, key);
    }

    private void hint(int mx, int my, String... lines) {
        int room = Math.min(230, Math.max(40, Math.max(mx, width - mx) - 24));
        List<String> wrapped = new ArrayList<>();
        for (String line : lines) {
            for (Object part : fontRendererObj.listFormattedStringToWidth(line, room)) wrapped.add((String) part);
        }
        drawHoveringText(wrapped, mx, my, fontRendererObj);
    }

    @Override
    public void drawScreen(int mx, int my, float partialTicks) {
        boolean fog = GL11.glIsEnabled(GL11.GL_FOG);
        if (fog) GL11.glDisable(GL11.GL_FOG);
        try {
            super.drawScreen(mx, my, partialTicks);
            for (GuiButton row : rows) {
                if (row.visible && mx >= row.xPosition && mx < row.xPosition + row.width
                    && my >= row.yPosition && my < row.yPosition + row.height) {
                    String label = options.get(offset + row.id - FIRST_RESULT).label;
                    if (!label.equals(row.displayString)) hint(mx, my, label);
                    break;
                }
            }
            int x = panelCoordinate(mx, guiLeft);
            int y = panelCoordinate(my, guiTop);
            int index = inventoryAt(x,y);
            if (index >= 0) {
                ItemStack stack = mc.thePlayer.inventory.mainInventory[index];
                if (stack != null) hint(mx,my,stack.getDisplayName(),
                    tr(ControllerProfile.supported(stack) ? "bagSelect" : "bagUnsupported"));
                return;
            }
            if (menu == Menu.MAIN && overController(mx, my)) {
                ItemStack controller = ControllerProfile.selected(held());
                if (controller == null) hint(mx, my, tr("controllerDrop"), tr("controllerPick"));
                else hint(mx, my, controller.getDisplayName(), tr("controllerOpen"), tr("controllerTake"),
                    tr("controllerClear"), tr("controllerPick"));
            }
            if (menu == Menu.MAIN && x >= PADDING && x < WIDTH - PADDING) {
                Settings state = new Settings(held());
                if (y >= REPEAT_Y && y < REPEAT_Y + TOGGLE_HEIGHT) {
                    if (room != null) hint(mx,my,tr("roomHint"),tr("roomRoof"));
                    else if (hasDimensions) hint(mx, my, tr("dimensionsHint"), tr("repeatHint"));
                    else hint(mx, my, tr("repeatScope"), tr("repeatHint"));
                } else if (backpack && y >= MODE_Y && y < HOTBAR_Y) {
                    return;
                } else if (x<PRIMARY_X && y>=HOTBAR_Y && y<HOTBAR_Y+TOGGLE_HEIGHT) {
                    hint(mx,my,tr("bagTip"));
                } else if (x >= PRIMARY_X && y >= MODE_Y && y < MODE_Y + TOGGLE_HEIGHT && state.operation() == Settings.BUILD) {
                    int i = (x - PRIMARY_X) / 71;
                    hint(mx, my, tr("modeHelp" + Settings.BuildMode.values()[i]), tr("stopHelp"));
                } else if (y >= AE_Y && y < AE_Y + TOGGLE_HEIGHT) {
                    hint(mx, my, tr("aeHelp"));
                } else if (y >= MATERIAL_Y && y < MATERIAL_Y + TOGGLE_HEIGHT) {
                    hint(mx, my, tr("materialHelp"));
                } else if (y >= OP_Y && y < OP_Y + TOGGLE_HEIGHT && x >= PRIMARY_X + 142) {
                    hint(mx, my, tr("dismantleHelp"));
                } else if (y >= PROJECT_Y && y < PROJECT_Y + 25 && x<83) {
                    hint(mx,my,tr("presetTip"));
                } else if (y >= PROJECT_Y && y < PROJECT_Y + 25 && x<166) {
                    hint(mx,my,tr("billHomeTip"));
                } else if (y >= PROJECT_Y && y < PROJECT_Y + 25 && !projectable) {
                    String reason = ControllerProfile.selected(held()) == null ? "controllerDrop" : "nativeOnly";
                    hint(mx, my, tr(reason));
                }
            }
            if (menu == Menu.VALUES && ChannelCatalog.isFarmGroup(channel)
                && x >= 34 && x < WIDTH - PADDING && y >= 7 && y < 23) {
                hint(mx, my, tr("farmTierHint"));
            }
        } finally {
            if (fog) GL11.glEnable(GL11.GL_FOG);
        }
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        boolean nei = Loader.isModLoaded("NotEnoughItems");
        if (menu == Menu.MAIN) {
            ItemStack controller = ControllerProfile.selected(held());
            if (controller != null) drawIcon(controller, Math.round((CONTROLLER_X + 4) * panelScale),
                Math.round((CONTROLLER_Y + 4) * panelScale), nei);
            for (int i=0; i<(backpack ? 36 : 9); i++) {
                ItemStack stack = mc.thePlayer.inventory.mainInventory[i];
                if (stack != null) drawIcon(stack,Math.round((inventoryX(i)+3)*panelScale),
                    Math.round((inventoryY(i)+3)*panelScale),nei);
            }
        }
        for (Object entry : buttonList) {
            if (!(entry instanceof TerminalButton)) continue;
            TerminalButton button = (TerminalButton) entry;
            ItemStack icon = button.icon;
            if (!button.visible || icon == null || icon.getItem() == null) continue;
            int x = button.iconX() - guiLeft;
            int y = button.iconY() - guiTop;
            drawIcon(icon, x, y, nei);
        }
    }

    private void drawIcon(ItemStack icon, int x, int y, boolean nei) {
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 0);
        GL11.glScalef(panelScale, panelScale, 1);
        try {
            if (nei) TerminalNei.drawIcon(icon, 0, 0);
            else drawVanillaIcon(icon, 0, 0);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private void drawVanillaIcon(ItemStack stack, int x, int y) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LIGHTING_BIT | GL11.GL_COLOR_BUFFER_BIT);
        try {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL12.GL_RESCALE_NORMAL);
            RenderHelper.enableGUIStandardItemLighting();
            itemRender.renderItemAndEffectIntoGUI(fontRendererObj, mc.getTextureManager(), stack, x, y);
        } finally {
            GL11.glPopAttrib();
        }
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float tick, int mx, int my) {
        GL11.glPushMatrix();
        GL11.glTranslatef(guiLeft, guiTop, 0);
        GL11.glScalef(panelScale, panelScale, 1);
        try {
            drawPanel(inventoryAt(panelCoordinate(mx,guiLeft),panelCoordinate(my,guiTop)));
        } finally {
            GL11.glPopMatrix();
        }
    }

    private void drawPanel(int hovered) {
        TerminalTheme theme = TerminalTheme.current();
        theme.panel.draw(mc, 0, 0, WIDTH, HEIGHT);
        if (held() == null) return;
        if (menu==Menu.PRESETS) { presets.draw(theme); return; }
        if (menu == Menu.MAIN) {
            drawHome(theme,hovered);
        } else {
            String heading;
            if (menu == Menu.MACHINE || menu == Menu.OTHER) heading = tr("materials");
            else if (menu == Menu.ROOM) heading = tr("roomEdit");
            else if (editingAxis != null) heading = tr(editingAxis.label);
            else if (menu == Menu.DIMENSIONS) heading = tr("dimensions");
            else heading = menu == Menu.GLASS_TIER ? tr("voltage") : channelLabel();
            if (glassTier != null && menu == Menu.VALUES) heading += " · " + ChannelCatalog.voltage(glassTier);
            line(trim(heading,menu == Menu.MACHINE || menu == Menu.OTHER ? 116 : WIDTH-44),37,10);
            if (menu == Menu.ROOM) {
                centered(roomSize(),WIDTH/2,30);
                for (Axis axis : Axis.values()) {
                    int y = 56 + axis.ordinal()*32;
                    line(tr(axis.label),14,y);
                    line(axis.min+"–15",83,y);
                }
                centered(tr("roomHint"),WIDTH/2,148);
                drawRect(14,166,WIDTH-14,167,theme.divider);
                centered(StatCollector.translateToLocalFormatted("terminal.roomParts",room.casings(),room.filters()),WIDTH/2,179);
                centered(tr("roomRoof"),WIDTH/2,201);
                centered(tr("roomHatches"),WIDTH/2,218);
            } else if (menu == Menu.NUMBER) {
                line(editingAxis == null ? tr(validNumber ? "manualHint" : "invalidNumber")
                    : StatCollector.translateToLocalFormatted(validNumber ? "terminal.roomRange" : "terminal.roomInvalid",editingAxis.min),14,46);
                theme.field.drawFramed(mc, 14, 61, WIDTH - 28, 20);
                number.setTextColor(theme.field.text);
                number.drawTextBox();
            } else if (menu == Menu.MACHINE && options.isEmpty()) {
                ItemStack model = ControllerProfile.selected(held());
                if (model != null) centered(trim(model.getDisplayName(),WIDTH-30),WIDTH/2,97);
                centered(tr("noMachineParts"),WIDTH/2,120);
                centered(tr("manualMaterials"),WIDTH/2,137);
            } else if (!options.isEmpty()) {
                centered((offset + 1) + "–" + Math.min(offset + RESULT_ROWS, options.size()) + " / " + options.size(),
                    WIDTH / 2, FOOTER_Y + (FOOTER_HEIGHT - 8) / 2);
            }
        }
    }

    private void drawHome(TerminalTheme theme, int hovered) {
        profile();
        Settings state = new Settings(held());
        ItemStack controller = ControllerProfile.selected(held());
        boolean build = state.operation() == Settings.BUILD;
        boolean sync = ((TerminalContainer)inventorySlots).pendingActions > 0;
        int textX = CONTROLLER_X + CONTROLLER_SIZE + 7;
        int headerWidth = WIDTH - PADDING - textX - (hasTiers ? 105 : 0);
        theme.field.drawFramed(mc, CONTROLLER_X, CONTROLLER_Y, CONTROLLER_SIZE, CONTROLLER_SIZE);
        line(trim(controller == null ? tr("title") : controller.getDisplayName(), headerWidth), textX, 8);
        line(trim(controller == null ? tr("controllerDrop") : geometry, headerWidth), textX, 21);
        drawRect(PADDING,36,WIDTH-PADDING,37,theme.divider);
        line(tr("operation"),PADDING,OP_Y+7);
        line(tr(room == null ? "repeat" : "dimensions"),PADDING,REPEAT_Y+7);
        int height = copiedDimension(Settings.HEIGHT);
        int length = copiedDimension(Settings.LENGTH);
        boolean copied = height > 0 || length > 0;
        String count = copied ? StatCollector.translateToLocalFormatted("terminal.copied",height>0 ? height : length)
            : Integer.toString(state.repeat);
        if (!hasDimensions) centered(count, (PRIMARY_X + WIDTH - PADDING) / 2, REPEAT_Y + 7);
        if (backpack) {
            line(tr("bagTitle"),PADDING,131);
            drawRect(PRIMARY_X,196,WIDTH-PADDING,197,theme.divider);
        } else if (build) {
            line(tr("speed"), PADDING, MODE_Y+7);
            line(tr("shell"), PADDING, SHELL_Y+7);
        } else {
            line(tr(state.dismantle ? "keepController" : hasTiers ? "tierSwapTarget" : "swapTarget"), PADDING, MODE_Y+7);
            line(tr(state.dismantle ? "fluidCaution" : hasTiers && Settings.channel(held(), ControllerProfile.TIER) > 0
                ? "tierSwapHint" : "swapHint"), PADDING, SHELL_Y+7);
        }
        if (!backpack) line(tr(state.dismantle ? "recoverTo" : "supply"),PADDING,AE_Y+7);
        for (int i=0; i<(backpack ? 36 : 9); i++) {
            int x=inventoryX(i), y=inventoryY(i);
            ItemStack stack = mc.thePlayer.inventory.mainInventory[i];
            theme.field.drawFramed(mc,x,y,SLOT_SIZE,SLOT_SIZE);
            if (i==hovered) drawRect(x+2,y+2,x+SLOT_SIZE-2,y+SLOT_SIZE-2,0x66ffffff);
            if (stack != null && controller != null && controller.isItemEqual(stack))
                drawRect(x+2,y+SLOT_SIZE-2,x+SLOT_SIZE-2,y+SLOT_SIZE,0xff000000 | theme.panel.text);
        }
        drawRect(PADDING,226,WIDTH-PADDING,227,theme.divider);
        String tip = sync ? tr("syncing") : backpack ? tr("bagSelect") : !build ? tr(state.dismantle ? "howDismantle" : "howReplace")
            : !projectable ? tr("controls") : tr("projectTip");
        centered(trim(tip,WIDTH-2*PADDING), WIDTH/2,232);
        for (Object entry : buttonList) {
            if (!(entry instanceof TerminalButton)) continue;
            TerminalButton button = (TerminalButton)entry;
            if (button.id >= Settings.BUILD && button.id <= Settings.DISMANTLE) {
                button.selected = button.id == state.operation();
                button.enabled = !sync;
            } else if (button.id >= Settings.SPEED && button.id < Settings.SPEED + 3) {
                button.visible = build;
                button.enabled = !sync;
                button.selected = button.id == Settings.SPEED + state.buildMode.ordinal();
            } else switch (button.id) {
                case TIER:
                    button.visible = hasTiers;
                    if (hasTiers) {
                        int tier = Settings.channel(held(), ControllerProfile.TIER);
                        String label = state.replaceBlocks && tier == 0 ? tr("keepTier")
                            : tr("structureTier") + " " + tierLabel(controller, Math.max(1, tier));
                        button.displayString = trim(label, button.labelWidth()-2);
                    }
                    break;
                case DIMENSIONS:
                    button.visible = hasDimensions;
                    button.displayString = trim(room != null ? tr("roomEdit") : count + "  ·  " + tr("dimensions"),button.labelWidth()-3);
                    break;
                case 2: button.enabled = copied || state.repeat > 1; break;
                case 3: button.enabled = copied || state.repeat < Settings.MAX_REPEAT; break;
                case 4:
                    button.visible = build;
                    button.enabled = room == null && !sync;
                    button.displayString = tr(room != null ? "roomShell" : state.shellOnly ? "shellKeep" : "shellNative");
                    break;
                case 8:
                    button.displayString = tr(!state.useAE ? "inventoryOnly" : !state.hasMELink ? "aeNoLink"
                        : state.dismantle ? "meReturn" : "meFirst");
                    break;
                case PRESETS: button.enabled=!sync; break;
                case BILL: button.enabled=projectable && !sync && build; break;
                case PROJECT:
                    button.enabled = projectable && !sync;
                    button.displayString = tr(build ? "project" : "projectOnly");
                    break;
                default: break;
            }
        }
    }

    private String channelLabel() {
        return menu == Menu.TIERS ? tr("structureTier") : labelFor(channel);
    }

    private static String labelFor(String key) {
        if (Settings.GLASS.equals(key)) return tr("glass");
        if (Settings.COIL.equals(key)) return tr("coil");
        if (Settings.HEIGHT.equals(key)) return tr("controllerHeight");
        if (Settings.LENGTH.equals(key)) return tr("controllerLength");
        return ChannelCatalog.label(key);
    }

    private String glassLabel() {
        if (held() == null) return tr("auto");
        int selected = Settings.channel(held(), Settings.GLASS);
        if (selected != displayedGlass) {
            displayedGlass = selected;
            glassIcon = ChannelCatalog.glassItem(selected);
        }
        if (selected == 0) return tr("auto");
        return glassIcon == null ? Integer.toString(selected) : glassIcon.getDisplayName();
    }

    private ItemStack coilItem(HeatingCoilLevel material) {
        if (material != displayedCoil) {
            displayedCoil = material;
            coilIcon = new ItemStack(GregTechAPI.sBlockCasings5, 1, BlockCasings5.getMetaFromCoilHeat(material));
        }
        return coilIcon;
    }

    private static String coilLabel(HeatingCoilLevel material) {
        return material.getName() + " " + material.getHeat() + " K";
    }

    private String trim(String label, int maxWidth) {
        if (fontRendererObj.getStringWidth(label) <= maxWidth) return label;
        return fontRendererObj.trimStringToWidth(label, maxWidth - fontRendererObj.getStringWidth("…")) + "…";
    }

    void centered(String label, int x, int y) {
        line(label, x - fontRendererObj.getStringWidth(label) / 2, y);
    }

    void line(String label, int x, int y) {
        fontRendererObj.drawString(label, x, y, TerminalTheme.current().panel.text);
    }

    private static String tr(String key) {
        return StatCollector.translateToLocal("terminal." + key);
    }

    private static final class Option {
        final String label;
        final ItemStack icon;
        final boolean selected;
        final Runnable action;

        Option(String label, Runnable action) {
            this(label, null, action);
        }

        Option(String label, ItemStack icon, Runnable action) {
            this(label, icon, false, action);
        }

        Option(String label, ItemStack icon, boolean selected, Runnable action) {
            this.label = label;
            this.icon = icon;
            this.selected = selected;
            this.action = action;
        }
    }
}
