package local.gtnh.terminal.client;

import cpw.mods.fml.common.Loader;
import local.gtnh.terminal.AdvancedTerminal;
import local.gtnh.terminal.TerminalContainer;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

public final class ClientGui extends AdvancedTerminal.Gui {
    @Override
    public void init() {
        TerminalTheme.register();
        WorldProjection.register();
        ObstructionOverlay.register();
        if (Loader.isModLoaded("NotEnoughItems")) TerminalNei.register();
    }
    @Override
    public void obstructionResult(local.gtnh.terminal.ObstructionReport result) {
        ObstructionOverlay.receive(result);
    }
    @Override
    public void referenceResult(local.gtnh.terminal.ReferenceQuery.Answer result) {
        WorldProjection.reference(result);
    }
    @Override
    public void placementResult(int request, boolean placed) {
        WorldProjection.receive(request, placed);
    }
    @Override
    public Object getClientGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (id == AdvancedTerminal.DISMANTLE_CONFIRM_GUI && holding(player)) {
            return new DismantleConfirmScreen(new TerminalContainer(player));
        }
        return id == 0 && holding(player) ? new TerminalScreen(new TerminalContainer(player)) : null;
    }
}
