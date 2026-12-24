package local.gtnh.terminal.qa;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;

import codechicken.nei.ItemPanels;
import codechicken.nei.ItemsPanelGrid;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.common.tileentities.machines.multi.MTEElectricBlastFurnace;
import local.gtnh.terminal.ControllerProfile;
import local.gtnh.terminal.Settings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;

/** Reproduce an add-on returning null without replacing any GT registry entries. */
final class ControllerCases {
    private static final class MissingDefinition extends MTEElectricBlastFurnace {
        private final boolean hasCopy;

        MissingDefinition(boolean hasCopy) {
            super("terminal.qa.missing");
            this.hasCopy = hasCopy;
        }

        @Override public IStructureDefinition<MTEElectricBlastFurnace> getStructureDefinition() {
            return null;
        }

        @Override public IMetaTileEntity newMetaEntity(IGregTechTileEntity tile) {
            return hasCopy ? new MTEElectricBlastFurnace("terminal.qa.copy") : new MissingDefinition(false);
        }
    }

    static void pickFromNei(Minecraft mc, ItemStack controller) {
        ItemsPanelGrid grid = ItemPanels.itemPanel.getGrid();
        GuiContainer screen = (GuiContainer)mc.currentScreen;
        ArrayList<ItemStack> before = grid.rawItems, pending = grid.newItems;
        int page = grid.getPage();
        try {
            // Show one known search result and use the same NEI hit testing as the player.
            grid.setItems(new ArrayList<>(Collections.singletonList(controller)));
            grid.refresh(screen);
            for (int y=0;y<screen.height;y+=4) for (int x=screen.width-1;x>=screen.width/2;x-=4) {
                ItemStack hit = ItemPanels.itemPanel.getStackMouseOver(x,y);
                if (hit == null || !hit.isItemEqual(controller)) continue;
                TerminalValidation.click(mc,x,y,2);
                ItemStack model = ControllerProfile.selected(mc.thePlayer.getHeldItem());
                TerminalValidation.require(model != null && model.isItemEqual(controller) && controller.stackSize == 1
                    && mc.thePlayer.inventory.getItemStack() == null && ItemPanels.itemPanel.draggedStack == null,
                    "middle click copies NEI selection without dragging or creating an item");
                TerminalValidation.log("PASS middle click on NEI item panel selects the tower");
                return;
            }
            throw new AssertionError("no visible NEI controller result");
        } finally {
            grid.setItems(before);
            grid.refresh(screen);
            grid.setPage(page);
            grid.newItems = pending;
        }
    }

    static void missingDefinition() {
        try {
            Method inspect = ControllerProfile.class.getDeclaredMethod("machineChannels",MTEEnhancedMultiBlockBase.class);
            inspect.setAccessible(true);
            Set<?> unavailable = (Set<?>)inspect.invoke(null,new MissingDefinition(false));
            Set<?> recovered = (Set<?>)inspect.invoke(null,new MissingDefinition(true));
            TerminalValidation.require(unavailable.isEmpty() && recovered.contains(Settings.COIL),
                "missing definitions return no channels, instance-only definitions restore coil");
            TerminalValidation.log("PASS missing controller structure definition and instance-only coil");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("missing controller definition",e);
        }
    }
}
