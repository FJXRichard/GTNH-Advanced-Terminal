package local.gtnh.terminal;

import com.gtnewhorizon.structurelib.StructureLibAPI;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.network.IGuiHandler;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.registry.GameRegistry;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.oredict.ShapedOreRecipe;

@Mod(modid = AdvancedTerminal.ID, name = "Tian Gong Ruler (GTNH Advanced Terminal)", version = "2.2.3",
    acceptedMinecraftVersions = "[1.7.10]",
    dependencies = "required-after:gregtech;required-after:structurelib;required-after:appliedenergistics2;after:NotEnoughItems")
public class AdvancedTerminal {
    public static final String ID = "gtnhterminal";
    public static final int DISMANTLE_CONFIRM_GUI = 1;
    @Mod.Instance(ID) public static AdvancedTerminal instance;
    @SidedProxy(clientSide = "local.gtnh.terminal.client.ClientGui", serverSide = "local.gtnh.terminal.AdvancedTerminal$Gui")
    public static Gui gui;
    public static final TerminalItem ITEM = new TerminalItem();
    private static final int DEFAULT_REACH = 64;
    static int projectionReach = DEFAULT_REACH;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        GameRegistry.registerItem(ITEM, "advanced_terminal");
        net.minecraftforge.common.config.Configuration config =
            new net.minecraftforge.common.config.Configuration(event.getSuggestedConfigurationFile());
        config.load();
        projectionReach = config.getInt("projectionReach", "projection", DEFAULT_REACH, 1, 128,
            "Maximum distance in blocks from the player's eyes to the projection anchor. Server authoritative.");
        if (config.hasChanged()) config.save();
        ProjectionPlacement.register();
        FMLCommonHandler.instance().bus().register(new ConstructionJobs());
        MinecraftForge.EVENT_BUS.register(new StructureDismantle());
        NetworkRegistry.INSTANCE.registerGuiHandler(this, gui);
    }

    @Mod.EventHandler
    public void stop(cpw.mods.fml.common.event.FMLServerStoppedEvent event) {
        ConstructionJobs.clear();
        ProjectionPlacement.clear();
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        gui.init();
        GameRegistry.addRecipe(new ShapedOreRecipe(new ItemStack(ITEM), "SPS", "PHP", "SPS",
            'S', "screwStainlessSteel", 'P', "plateStainlessSteel", 'H', StructureLibAPI.getDefaultHologramItem()));
    }

    public static class Gui implements IGuiHandler {
        public void init() {}
        public void obstructionResult(ObstructionReport result) {}
        public void referenceResult(ReferenceQuery.Answer result) {}
        public void placementResult(int request, boolean placed) {}
        @Override
        public Object getServerGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
            if (id == DISMANTLE_CONFIRM_GUI) return DismantleConfirmation.pending(player);
            return id == 0 && holding(player) ? new TerminalContainer(player) : null;
        }
        @Override
        public Object getClientGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
            return null;
        }
        protected boolean holding(EntityPlayer player) {
            return player.getHeldItem() != null && player.getHeldItem().getItem() == ITEM;
        }
    }
}
