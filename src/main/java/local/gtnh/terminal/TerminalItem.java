package local.gtnh.terminal;

import java.util.List;
import appeng.api.networking.IGridHost;
import com.gtnewhorizon.structurelib.StructureLibAPI;
import com.gtnewhorizon.structurelib.ConfigurationHandler;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructableProvider;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.item.ItemConstructableTrigger;
import com.gtnewhorizon.structurelib.structure.IItemSource;
import com.gtnewhorizon.structurelib.util.InventoryIterable;
import com.gtnewhorizon.structurelib.util.InventoryUtility;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import local.gtnh.terminal.mixin.ConstructableCooldownAccessor;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;

public final class TerminalItem extends ItemConstructableTrigger {
    TerminalItem() {
        setMaxStackSize(1);
        setCreativeTab(CreativeTabs.tabTools);
        setUnlocalizedName("gtnhterminal.advanced_terminal");
        setTextureName("gtnhterminal:advanced_terminal");
    }
    @Override
    public ItemStack onItemRightClick(ItemStack held, World world, EntityPlayer player) {
        if (!world.isRemote && !(player instanceof FakePlayer)) {
            Settings.migrate(held);
            player.openGui(AdvancedTerminal.instance, 0, world, 0, 0, 0);
        }
        return held;
    }
    @Override
    public void onUpdate(ItemStack held, World world, net.minecraft.entity.Entity entity, int slot, boolean selected) {
        if (!world.isRemote) Settings.migrate(held);
    }
    @Override
    public boolean onItemUse(ItemStack held, EntityPlayer player, World world, int x, int y, int z,
        int side, float hitX, float hitY, float hitZ) {
        // The block packet has now been sent. Suppress the following use-in-air/settings packet.
        if (!world.isRemote) return false;
        TileEntity tile = world.getTileEntity(x, y, z);
        return targetAt(tile) != null || (player.isSneaking() && tile instanceof IGridHost);
    }
    static IConstructable targetAt(TileEntity tile) {
        return tile instanceof IConstructableProvider ? ((IConstructableProvider) tile).getConstructable()
            : tile instanceof IConstructable ? (IConstructable) tile : null;
    }
    @Override
    public boolean onItemUseFirst(ItemStack stack, EntityPlayer player, World world, int x, int y, int z,
        int side, float hitX, float hitY, float hitZ) {
        TileEntity tile = world.getTileEntity(x, y, z);
        IConstructable target = targetAt(tile);
        if (player instanceof FakePlayer) return false;
        if (target == null) {
            if (!world.isRemote && player.isSneaking() && player instanceof EntityPlayerMP && tile instanceof IGridHost) {
                MeMaterials.bind(stack, (EntityPlayerMP) player, tile, side);
                return true;
            }
            return false;
        }
        Settings settings = new Settings(stack);
        ItemStack trigger = settings.trigger(stack, target);
        if (world.isRemote) {
            if (!player.isSneaking()) {
                StructureLibAPI.startHinting(world);
                try {
                    if (target.getClass() == gregtech.common.tileentities.machines.multi.MTECleanroom.class)
                        Cleanroom.read(trigger).hints(tile);
                    else target.construct(trigger, true);
                }
                finally { StructureLibAPI.endHinting(world); }
            }
            // Forge sends the normal block-use packet when this hook returns false on the client.
            return false;
        }
        if (!(player instanceof EntityPlayerMP)) return true;
        EntityPlayerMP actor = (EntityPlayerMP) player;
        if (player.isSneaking() && ConstructionJobs.cancel(actor)) return true;
        if (player.isSneaking() && (!world.canMineBlock(player, x, y, z) || !player.canPlayerEdit(x,y,z,side,stack))) {
            say(player, "denied");
            return true;
        }
        MeMaterials me = null;
        if (player.isSneaking() && settings.dismantle) {
            StructureDismantle.request(target, tile, actor, trigger);
            return true;
        }
        boolean replacing = player.isSneaking() && settings.replaceBlocks;
        if (settings.useAE && (replacing || !actor.capabilities.isCreativeMode)
            && (player.isSneaking() || ShellPlan.supports(target)
                || (settings.operation() == Settings.BUILD && target instanceof ISurvivalConstructable))) {
            me = MeMaterials.resolve(stack, world, actor, replacing ? MeMaterials.Access.EXCHANGE : MeMaterials.Access.TAKE);
            if (me == null) return true;
        }
        if (replacing) {
            if (!StructureReplacement.apply(target, tile, actor, stack, trigger, settings, me)) {
                say(actor, "replaceUnsupported");
            }
            return true;
        }
        return build(actor, stack, tile, target, trigger, settings, side, me, player.isSneaking(), null);
    }

    static boolean build(EntityPlayerMP actor, ItemStack stack, TileEntity tile, IConstructable target,
            ItemStack trigger, Settings settings, int side, MeMaterials me, boolean constructing, net.minecraft.util.ChunkCoordinates anchor) {
        boolean creative = actor.capabilities.isCreativeMode;
        int budget = ConfigurationHandler.INSTANCE.getAutoPlaceBudget();
        if (constructing && !creative
            && (target instanceof ISurvivalConstructable || ShellPlan.use(target,settings))) {
            long elapsed = System.currentTimeMillis() - ConstructableCooldownAccessor.terminalLastUse(actor);
            int interval = ConfigurationHandler.INSTANCE.getAutoPlaceInterval();
            if (elapsed < interval) {
                actor.addChatMessage(new ChatComponentTranslation("item.structurelib.constructableTrigger.too_fast",
                    interval - elapsed));
                return true;
            }
            ConstructableCooldownAccessor.terminalRecordUse(actor);
            if (settings.buildMode != Settings.BuildMode.PRECISE || !ShellPlan.use(target,settings)) {
                ConstructionJobs.start(actor, stack, target, tile, side, trigger, settings, me, anchor);
                return true;
            }
        }
        if (ShellPlan.use(target,settings) || (!constructing && ShellPlan.supports(target))) {
            ShellPlan plan = new ShellPlan(actor, tile, settings, me);
            plan.scan(target, trigger);
            if (!constructing) {
                plan.report();
                return true;
            }
            if (ShellPlan.use(target,settings)) {
                try {
                    plan.build(materials(actor, me), creative ? Integer.MAX_VALUE : budget);
                } finally {
                    if (!actor.capabilities.isCreativeMode) syncConstructionInventory(actor);
                }
                return true;
            }
        } else if (!constructing) {
            say(actor, "nativePreview");
            if (!creative && settings.operation() == Settings.BUILD && target instanceof ISurvivalConstructable) {
                MaterialBill bill = new MaterialBill();
                ConstructionStatus.scan(target,tile,trigger,actor,settings.shellOnly,new FluidConstruction(actor,me),bill);
                bill.report(actor,me);
            }
            return true;
        }
        if (actor.capabilities.isCreativeMode) {
            if (!CreativeStructureBuild.apply(target, tile, actor, stack, trigger, settings.shellOnly)) {
                say(actor, "previewOnly");
            }
            return true;
        }
        say(actor, "previewOnly");
        return true;
    }
    static void syncConstructionInventory(EntityPlayerMP actor) {
        actor.inventory.markDirty();
        // The vanilla block-use handler can suppress slot deltas while updating the container cache.
        actor.sendContainerToPlayer(actor.inventoryContainer);
    }
    static IItemSource materials(EntityPlayer actor, MeMaterials me) {
        IItemSource bag = backpack(actor);
        if (me == null) return bag;
        return new IItemSource() {
            @Override public java.util.Map<ItemStack, Integer> take(java.util.function.Predicate<ItemStack> filter,
                    boolean simulate, int count) {
                java.util.Map<ItemStack, Integer> result = me.take(filter, simulate, count);
                int left = count;
                for (int amount : result.values()) left -= amount;
                if (left > 0) bag.take(filter, simulate, left).forEach((stack, amount) ->
                    result.merge(stack, amount, Integer::sum));
                return result;
            }

            @Override public boolean takeOne(ItemStack stack, boolean simulate) {
                return me.takeOne(stack, simulate) || bag.takeOne(stack, simulate);
            }
        };
    }

    static IItemSource backpack(EntityPlayer actor) {
        InventoryIterable<?> slots = new InventoryIterable<>(actor.inventory);
        return (filter, simulate, count) -> InventoryUtility.takeFromInventory(slots, filter, simulate, count, false);
    }
    static boolean isHatch(ItemStack stack) {
        int id = stack.getItemDamage();
        return stack.getItem() == Item.getItemFromBlock(GregTechAPI.sBlockMachines)
            && id >= 0 && id < GregTechAPI.METATILEENTITIES.length && GregTechAPI.METATILEENTITIES[id] instanceof MTEHatch;
    }
    static boolean isHatchAt(TileEntity tile) {
        return tile instanceof IGregTechTileEntity && ((IGregTechTileEntity) tile).getMetaTileEntity() instanceof MTEHatch;
    }
    static void say(EntityPlayer player, String key, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("terminal." + key, args));
    }
    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void addInformation(ItemStack stack, EntityPlayer player, List lines, boolean advanced) {
        Settings settings = new Settings(stack);
        lines.add(StatCollector.translateToLocal("terminal.tip"));
        lines.add(StatCollector.translateToLocal("terminal.controls"));
        lines.add(StatCollector.translateToLocal("terminal.mode") + " · "
            + StatCollector.translateToLocal("terminal.mode" + settings.buildMode));
        lines.add(settings.material().getName() + "  " + settings.material().getHeat() + " K");
    }
}
