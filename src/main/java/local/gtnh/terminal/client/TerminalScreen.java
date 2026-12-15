package local.gtnh.terminal.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import com.gtnewhorizon.structurelib.StructureLib;
import cpw.mods.fml.common.Loader;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.HeatingCoilLevel;
import gregtech.common.blocks.BlockCasings5;
import local.gtnh.terminal.AdvancedTerminal;
import local.gtnh.terminal.ControllerProfile;
import local.gtnh.terminal.Settings;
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
    private static final int PRIMARY_X = 60;
    private static final int CHOICE_HEIGHT = 24;
    private static final int FIRST_ROW_Y = 24;
    private static final int CONTROLLER_SIZE = 24, CONTROLLER_Y = 4;
    private static final int CONTROLLER_X = WIDTH - PADDING - CONTROLLER_SIZE;
    private static final int CHANNEL_ROW_Y = 31, CHANNEL_ROW_HEIGHT = 23;
    private static final int FOOTER_HEIGHT = 14, FOOTER_BOTTOM = 12;
    private static final int FOOTER_Y = HEIGHT - FOOTER_BOTTOM - FOOTER_HEIGHT;
    private static final int RESULT_ROWS = 9;
    private static final int COIL_Y = 35, GLASS_Y = 66, REPEAT_Y = 97;
    private static final int MODE_Y = 129, SHELL_Y = 153, REPLACE_Y = 177, AE_Y = 201, DISMANTLE_Y = 225;
    private static final int TOGGLE_HEIGHT = 19;
    private static final int FIRST_RESULT = 40;
    private static final int OTHER = 12, BACK = 13, UP = 14, DOWN = 15, APPLY = 16;
    private static final int COIL = 10, GLASS = 11;
    private enum Menu { MAIN, OTHER, MACHINE, TIERS, GLASS_TIER, VALUES, NUMBER }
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

    private void rebuild() {
        buttonList.clear();
        rows.clear();
        int right = WIDTH - PADDING;
        int contentWidth = right - PADDING;
        if (menu == Menu.MAIN) {
            button(18, PADDING, 5, 80, 19, tr("project"));
            button(COIL, PRIMARY_X, COIL_Y, right - PRIMARY_X, CHOICE_HEIGHT, "");
            button(GLASS, PRIMARY_X, GLASS_Y, right - PRIMARY_X, CHOICE_HEIGHT, "");
            button(2, PRIMARY_X, REPEAT_Y, 20, 18, "-");
            button(3, right - 20, REPEAT_Y, 20, 18, "+");
            button(17, right - 72, MODE_Y, 72, TOGGLE_HEIGHT, "");
            button(4, right - 72, SHELL_Y, 72, TOGGLE_HEIGHT, "");
            button(5, right - 72, REPLACE_Y, 72, TOGGLE_HEIGHT, "");
            button(8, right - 72, AE_Y, 72, TOGGLE_HEIGHT, "");
            button(9, right - 72, DISMANTLE_Y, 72, TOGGLE_HEIGHT, "");
            button(OTHER, PADDING, HEIGHT - 32, contentWidth, 24, tr("other"));
            return;
        }
        button(BACK, PADDING, 6, 20, 16, "<");

        if (menu == Menu.NUMBER) {
            number = new GuiTextField(fontRendererObj, 18, 67, WIDTH - 36, 14);
            number.setEnableBackgroundDrawing(false);
            number.setMaxStringLength(8);
            int current = Settings.channel(held(), channel);
            if (current > 0) number.setText(Integer.toString(current));
            number.setFocused(true);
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
    private TerminalButton button(int id, int x, int y, int width, int height, String text) {
        TerminalButton button = new TerminalButton(id, guiLeft + Math.round(x * panelScale),
            guiTop + Math.round(y * panelScale), width, height, text, id == COIL || id == GLASS || id == OTHER, panelScale);
        buttonList.add(button);
        return button;
    }

    private void open(Menu view) {
        menu = view;
        offset = 0;
        options.clear();
        if (isChannelList(view)) {
            ItemStack controller = ControllerProfile.selected(held());
            if (view == Menu.MACHINE && !StructureTiers.choices(controller).isEmpty()) {
                int selected = Math.max(1, Settings.channel(held(), ControllerProfile.TIER));
                options.add(new Option(tr("structureTier") + "  ·  " + tierLabel(controller, selected), () -> open(Menu.TIERS)));
            }
            Iterable<String> keys = view == Menu.MACHINE ? ChannelCatalog.machineChannels(controller)
                : ChannelCatalog.otherChannels(held());
            for (String key : keys) {
                int selected = Settings.channel(held(), ChannelCatalog.nativeChannel(key));
                String label = Settings.COIL.equals(key) ? tr("coil") : Settings.GLASS.equals(key) ? tr("glass")
                    : Settings.HEIGHT.equals(key) ? tr("controllerHeight")
                    : Settings.LENGTH.equals(key) ? tr("controllerLength") : ChannelCatalog.label(key);
                if (selected > 0) label += "  ·  " + ChannelCatalog.valueLabel(key, selected);
                options.add(new Option(label, () -> {
                    channelPage = offset;
                    channelMenu = view;
                    if (Settings.GLASS.equals(key)) open(Menu.GLASS_TIER);
                    else openChannel(key, null);
                }));
            }
        } else if (view == Menu.TIERS) {
            ItemStack controller = ControllerProfile.selected(held());
            for (int value : StructureTiers.choices(controller)) {
                options.add(new Option(tierLabel(controller, value), () -> {
                    if (!ItemStack.areItemStacksEqual(controller, ControllerProfile.selected(held()))) {
                        open(Menu.MAIN);
                        return;
                    }
                    channelMenu = Menu.MACHINE;
                    channelPage = 0;
                    select(ControllerProfile.TIER, value == 1 ? 0 : value);
                }));
            }
        } else if (view == Menu.GLASS_TIER) {
            options.add(new Option(tr("auto"), () -> select(Settings.GLASS, 0)));
            for (Integer tier : ChannelCatalog.glassTiers()) {
                options.add(new Option(ChannelCatalog.voltage(tier), () -> openChannel(Settings.GLASS, tier)));
            }
        } else if (view == Menu.VALUES) {
            boolean farmGroup = ChannelCatalog.isFarmGroup(channel);
            if (!Settings.GLASS.equals(channel)) {
                options.add(new Option(tr(farmGroup ? "farmDefault" : "auto"), () -> select(channel, 0)));
            }
            for (ChannelCatalog.Choice choice : ChannelCatalog.choices(channel, glassTier)) {
                String label = farmGroup ? choice.name : choice.value + "  " + choice.name;
                options.add(new Option(label, choice.item, () -> select(channel, choice.value)));
            }
            if (!Settings.GLASS.equals(channel) && !farmGroup) options.add(new Option(tr("manual"), () -> open(Menu.NUMBER)));
        }
        rebuild();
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
        switch (menu) {
            case TIERS: open(Menu.MACHINE); break;
            case NUMBER: open(Menu.VALUES); break;
            case VALUES:
                if (Settings.GLASS.equals(channel)) open(Menu.GLASS_TIER);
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
        return view == Menu.OTHER || view == Menu.MACHINE;
    }

    boolean dropController(ItemStack item, int mouseX, int mouseY) {
        ItemStack terminal = held();
        if (menu != Menu.MAIN || terminal == null || !overController(mouseX, mouseY)) return false;
        if (!ControllerProfile.select(terminal, item)) {
            mc.thePlayer.addChatMessage(new ChatComponentTranslation("terminal.controllerUnsupported"));
            return true;
        }
        StructureLib.instance().proxy().uploadChannels(terminal);
        item.stackSize = 0; // NEI passes a drag preview (or a copy of the cursor stack).
        open(Menu.MACHINE);
        return true;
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
        switch (button.id) {
            case COIL: channelMenu = Menu.MAIN; openChannel(Settings.COIL, null); break;
            case GLASS: channelMenu = Menu.MAIN; open(Menu.GLASS_TIER); break;
            case OTHER: open(Menu.OTHER); break;
            case 18:
                if (WorldProjection.begin(held(), ((TerminalContainer)inventorySlots).projectionReach)) mc.thePlayer.closeScreen();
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
                    mc.playerController.sendEnchantPacket(inventorySlots.windowId, action);
                }
        }
    }

    private void applyNumber() {
        if (number.getText().matches("[0-9]{1,8}")) select(channel, Integer.parseInt(number.getText()));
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
                row.displayString = trim(option.label, row.labelWidth() - PADDING);
            } else row.icon = null;
        }
        up.enabled = offset > 0;
        down.enabled = offset + RESULT_ROWS < options.size();
    }

    @Override
    public void handleMouseInput() {
        int wheel = Mouse.getEventDWheel();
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
        if (menu == Menu.MAIN && button == 1 && overController(x, y)) {
            ItemStack terminal = held();
            if (ControllerProfile.selected(terminal) != null) {
                ControllerProfile.clear(terminal);
                StructureLib.instance().proxy().uploadChannels(terminal);
            }
            return;
        }
        if (menu == Menu.NUMBER) number.mouseClicked(panelCoordinate(x, guiLeft), panelCoordinate(y, guiTop), button);
        clicked = null;
        super.mouseClicked(x, y, button);
        if (clicked != null) activate(clicked);
        else if (menu == Menu.MAIN && button == 0 && overController(x, y)
            && ControllerProfile.selected(held()) != null) open(Menu.MACHINE);
    }

    private int panelCoordinate(int screenPosition, int origin) {
        return (int) Math.floor((screenPosition - origin) / panelScale);
    }

    @Override
    protected void keyTyped(char character, int key) {
        if (menu != Menu.MAIN && key == Keyboard.KEY_ESCAPE) {
            back();
            return;
        }
        if (menu == Menu.NUMBER) {
            if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) applyNumber();
            else number.textboxKeyTyped(character, key);
            return;
        }
        if (!rows.isEmpty() && (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN)) {
            scroll(key == Keyboard.KEY_UP ? -1 : 1);
            return;
        }
        super.keyTyped(character, key);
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
                    if (!label.equals(row.displayString)) drawHoveringText(Collections.singletonList(label), mx, my, fontRendererObj);
                    break;
                }
            }
            int x = panelCoordinate(mx, guiLeft);
            int y = panelCoordinate(my, guiTop);
            if (menu == Menu.MAIN && overController(mx, my)) {
                ItemStack controller = ControllerProfile.selected(held());
                List<String> tip = controller == null ? Collections.singletonList(tr("controllerDrop"))
                    : Arrays.asList(controller.getDisplayName(), tr("controllerOpen"), tr("controllerClear"));
                drawHoveringText(tip, mx, my, fontRendererObj);
            }
            if (menu == Menu.MAIN && x >= PRIMARY_X && x < WIDTH - PADDING) {
                if (y >= COIL_Y && y < COIL_Y + CHOICE_HEIGHT && displayedCoil != null) {
                    drawHoveringText(java.util.Collections.singletonList(coilLabel(displayedCoil)), mx, my, fontRendererObj);
                } else if (y >= GLASS_Y && y < GLASS_Y + CHOICE_HEIGHT) {
                    drawHoveringText(java.util.Collections.singletonList(glassLabel()), mx, my, fontRendererObj);
                } else if (y >= REPEAT_Y && y < REPEAT_Y + 18) {
                    drawHoveringText(java.util.Collections.singletonList(tr("repeatHint")), mx, my, fontRendererObj);
                } else if (y >= MODE_Y && y < MODE_Y + TOGGLE_HEIGHT) {
                    drawHoveringText(Arrays.asList(tr("modeHelp" + new Settings(held()).buildMode), tr("stopHelp")),
                        mx, my, fontRendererObj);
                } else if (y >= AE_Y && y < AE_Y + TOGGLE_HEIGHT) {
                    drawHoveringText(java.util.Collections.singletonList(tr("aeHelp")), mx, my, fontRendererObj);
                } else if (y >= DISMANTLE_Y && y < DISMANTLE_Y + TOGGLE_HEIGHT) {
                    drawHoveringText(java.util.Collections.singletonList(tr("dismantleHelp")), mx, my, fontRendererObj);
                }
            }
            if (menu == Menu.VALUES && ChannelCatalog.isFarmGroup(channel)
                && x >= 34 && x < WIDTH - PADDING && y >= 7 && y < 23) {
                drawHoveringText(java.util.Collections.singletonList(tr("farmTierHint")), mx, my, fontRendererObj);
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
            drawPanel();
        } finally {
            GL11.glPopMatrix();
        }
    }

    private void drawPanel() {
        TerminalTheme theme = TerminalTheme.current();
        theme.panel.draw(mc, 0, 0, WIDTH, HEIGHT);
        if (held() == null) return;
        if (menu == Menu.MAIN) {
            drawPanelTitle(tr("title"));
            theme.field.drawFramed(mc, CONTROLLER_X, CONTROLLER_Y, CONTROLLER_SIZE, CONTROLLER_SIZE);
            int tier = Settings.channel(held(), ControllerProfile.TIER);
            String controllerLabel = tier > 1 ? "T" + tier : trim(tr("controllerSlot"), 64);
            line(controllerLabel, CONTROLLER_X - 6 - fontRendererObj.getStringWidth(controllerLabel), 12);
            line(tr("coil"), PADDING, COIL_Y + 8);
            line(tr("glass"), PADDING, GLASS_Y + 8);
            line(tr("repeat"), PADDING, REPEAT_Y + 5);
            line(tr("mode"), PADDING, MODE_Y + 5);
            line(tr("shell"), PADDING, SHELL_Y + 5);
            line(tr("replace"), PADDING, REPLACE_Y + 5);
            line(tr("ae"), PADDING, AE_Y + 5);
            line(tr("dismantle"), PADDING, DISMANTLE_Y + 5);
            Settings state = new Settings(held());
            int height = Settings.channel(held(), Settings.HEIGHT);
            int length = Settings.channel(held(), Settings.LENGTH);
            String count = height > 0 || length > 0 ? StatCollector.translateToLocalFormatted("terminal.copied", height > 0 ? height : length)
                : Integer.toString(state.repeat);
            centered(count, (PRIMARY_X + WIDTH - PADDING) / 2, REPEAT_Y + 5);
            for (Object entry : buttonList) {
                if (!(entry instanceof TerminalButton)) continue;
                TerminalButton button = (TerminalButton) entry;
                switch (button.id) {
                    case COIL:
                        button.icon = coilItem(state.material());
                        button.displayString = trim(coilLabel(state.material()), button.labelWidth() - 4);
                        break;
                    case GLASS:
                        button.displayString = glassLabel();
                        button.icon = glassIcon;
                        button.displayString = trim(button.displayString, button.labelWidth() - 4);
                        break;
                    case 2: button.enabled = height > 0 || length > 0 || state.repeat > 1; break;
                    case 3: button.enabled = height > 0 || length > 0 || state.repeat < Settings.MAX_REPEAT; break;
                    case 17: button.displayString = tr("mode" + state.buildMode); break;
                    case 4: button.displayString = tr(state.shellOnly ? "on" : "off"); break;
                    case 5: button.displayString = tr(state.replaceBlocks ? "on" : "off"); break;
                    case 8: button.displayString = tr(!state.useAE ? "off" : state.hasMELink ? "on" : "aeNoLink"); break;
                    case 9: button.displayString = tr(state.dismantle ? "on" : "off"); break;
                    default: break;
                }
            }
        } else {
            String heading;
            if (menu == Menu.MACHINE) {
                ItemStack controller = ControllerProfile.selected(held());
                heading = controller == null ? tr("controllerSlot") : controller.getDisplayName();
                if (options.isEmpty()) centered(tr("controllerNoChannels"), WIDTH / 2, 74);
            } else {
                heading = menu == Menu.OTHER ? tr("other") : menu == Menu.GLASS_TIER ? tr("voltage") : channelLabel();
                if (glassTier != null && menu == Menu.VALUES) heading += " · " + ChannelCatalog.voltage(glassTier);
            }
            line(trim(heading, WIDTH - 34 - PADDING), 34, 10);
            if (menu == Menu.NUMBER) {
                line(tr("manualHint"), 14, 46);
                theme.field.drawFramed(mc, 14, 61, WIDTH - 28, 20);
                number.setTextColor(theme.field.text);
                number.drawTextBox();
            } else if (!options.isEmpty()) {
                centered((offset + 1) + "–" + Math.min(offset + RESULT_ROWS, options.size()) + " / " + options.size(),
                    WIDTH / 2, FOOTER_Y + (FOOTER_HEIGHT - 8) / 2);
            }
        }
    }

    private String channelLabel() {
        if (menu == Menu.TIERS) return tr("structureTier");
        if (Settings.GLASS.equals(channel)) return tr("glass");
        if (Settings.COIL.equals(channel)) return tr("coil");
        if (ChannelCatalog.isFarmGroup(channel)) return tr("farmTier");
        return ChannelCatalog.label(channel);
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

    private void centered(String label, int x, int y) {
        line(label, x - fontRendererObj.getStringWidth(label) / 2, y);
    }

    private void line(String label, int x, int y) {
        fontRendererObj.drawString(label, x, y, TerminalTheme.current().panel.text);
    }

    private static String tr(String key) {
        return StatCollector.translateToLocal("terminal." + key);
    }

    private static final class Option {
        final String label;
        final ItemStack icon;
        final Runnable action;

        Option(String label, Runnable action) {
            this(label, null, action);
        }

        Option(String label, ItemStack icon, Runnable action) {
            this.label = label;
            this.icon = icon;
            this.action = action;
        }
    }
}
