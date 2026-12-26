package local.gtnh.terminal;

import java.util.ArrayDeque;
import java.util.Deque;
import org.apache.logging.log4j.LogManager;

import com.gtnewhorizon.structurelib.alignment.IAlignment;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IItemSource;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

/** Server-thread only. Nothing in the queue owns extracted items between ticks. */
public final class ConstructionJobs {
    private static final Deque<Job> queue = new ArrayDeque<>();
    private static final ThreadLocal<Job> active = new ThreadLocal<>();
    private static final long SMART_NS = 6_000_000L;
    private static final long FAST_NS = 35_000_000L;

    static void start(EntityPlayerMP actor, ItemStack stack, IConstructable target, TileEntity tile, int side,
            ItemStack trigger, Settings settings, MeMaterials me, net.minecraft.util.ChunkCoordinates anchor) {
        Job job = new Job(actor, stack, target, tile, side, trigger, settings);
        job.anchor = anchor;
        if (job.run(me)) queue.addLast(job);
    }

    static boolean cancel(EntityPlayerMP actor) {
        if (!queue.removeIf(job -> job.actor == actor)) return false;
        TerminalItem.say(actor, "buildStopped");
        return true;
    }

    static void clear() { queue.clear(); }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!event.player.worldObj.isRemote) queue.removeIf(job -> job.actor == event.player);
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START || queue.isEmpty()) return;
        long start = System.nanoTime();
        for (int left = queue.size(); left > 0 && !queue.isEmpty(); left--) {
            Job job = queue.removeFirst();
            try {
                if (job.resume()) queue.addLast(job);
            } catch (RuntimeException failure) {
                job.failed(failure);
            }
            if (System.nanoTime() - start >= SMART_NS) break;
        }
    }

    // Optional pool cells must not be processed as ordinary ItemBlocks.
    public static boolean deferFluid(Object machine, com.gtnewhorizon.structurelib.structure.IStructureElement<?> element) {
        Job job = active.get();
        return job != null && machine == job.target && FluidElements.fluid(element) != null;
    }

    // Yield only after a successful placement so a long prefix cannot stall the job.
    public static boolean shouldYield(Object machine, int built) {
        Job job = active.get();
        if (job == null || machine != job.target || built <= 0 || job.deadline == 0) return false;
        long now = System.nanoTime();
        if (!job.startedPlacing) {
            job.startedPlacing = true;
            // Some controllers rescan the entire prefix. Leave a small window for actual
            // placement even when that scan alone has exhausted the slice.
            if (job.deadline - now < 1_000_000L) job.deadline = now + 1_000_000L;
        }
        return now - job.deadline >= 0;
    }

    private static final class Job {
        final EntityPlayerMP actor;
        final ItemStack held, trigger;
        final IConstructable target;
        final TileEntity tile;
        final World world;
        final Settings settings;
        final int side, slot;
        final Object facing;
        net.minecraft.util.ChunkCoordinates anchor;
        long deadline, total;
        int rounds;
        boolean startedPlacing;

        Job(EntityPlayerMP actor, ItemStack stack, IConstructable target, TileEntity tile, int side,
                ItemStack trigger, Settings settings) {
            this.actor = actor;
            held = stack.copy();
            this.target = target;
            this.tile = tile;
            world = tile.getWorldObj();
            this.side = side;
            slot = actor.inventory.currentItem;
            this.trigger = trigger;
            this.settings = settings;
            facing = facing();
        }

        Object facing() {
            if (target instanceof gregtech.common.tileentities.machines.multi.MTECleanroom)
                return ((gregtech.api.interfaces.tileentity.IGregTechTileEntity)tile).getFrontFacing();
            return target instanceof IAlignment ? ((IAlignment) target).getExtendedFacing() : null;
        }

        boolean resume() {
            int x = tile.xCoord, y = tile.yCoord, z = tile.zCoord;
            if (actor.worldObj != world || !actor.isEntityAlive() || actor.capabilities.isCreativeMode
                    || actor.inventory.currentItem != slot || !ItemStack.areItemStacksEqual(held, actor.getHeldItem())
                    || (actor.getDistanceSq(x + .5, y + .5, z + .5) > 64 && (anchor == null
                        || actor.getDistanceSq(anchor.posX+.5, anchor.posY+.5, anchor.posZ+.5)
                            > Math.pow(AdvancedTerminal.projectionReach + 3, 2)))
                    || tile.isInvalid() || !world.blockExists(x,y,z) || world.getTileEntity(x,y,z) != tile
                    || TerminalItem.targetAt(tile) != target || facing != facing()
                    || !world.canMineBlock(actor,x,y,z) || !actor.canPlayerEdit(x,y,z,side,actor.getHeldItem())) {
                TerminalItem.say(actor, "buildStopped");
                return false;
            }
            MeMaterials me = settings.useAE ? MeMaterials.resolve(held, world, actor, MeMaterials.Access.TAKE) : null;
            return (!settings.useAE || me != null) && run(me);
        }

        void failed(RuntimeException failure) {
            LogManager.getLogger(AdvancedTerminal.ID).error("Stopped construction for " + target, failure);
            TerminalItem.say(actor, "buildStopped");
        }

        boolean run(MeMaterials me) {
            startedPlacing = false;
            boolean fast = settings.buildMode == Settings.BuildMode.FAST;
            boolean precise = settings.buildMode == Settings.BuildMode.PRECISE;
            int budget = precise ? com.gtnewhorizon.structurelib.ConfigurationHandler.INSTANCE.getAutoPlaceBudget()
                : fast ? 65536 : 4096;
            deadline = precise ? 0 : System.nanoTime() + (fast ? FAST_NS : SMART_NS);
            try {
                IItemSource inventory = TerminalItem.materials(actor, me);
                if (me != null && !precise) me.beginBatch();
                if (ShellPlan.use(target,settings)) {
                    ShellPlan plan = new ShellPlan(actor, tile, settings, me);
                    plan.scan(target, trigger);
                    int count = plan.build(inventory, fast ? 384 : 128, total, true);
                    if (count > 0) {
                        total += count;
                        if (++rounds == 1) TerminalItem.say(actor,"buildProgress",total);
                        return true;
                    }
                    return false;
                }
                IItemSource source = settings.shellOnly ? new ShellSource(inventory) : inventory;
                active.set(this);
                int placed;
                try {
                    placed = ((ISurvivalConstructable)target).survivalConstruct(trigger.copy(), budget,
                        ISurvivalBuildEnvironment.create(source, actor));
                } finally {
                    active.remove();
                }
                if (placed > 0 && !precise) {
                    total += placed;
                    if (++rounds % 20 == 0 || rounds == 1) TerminalItem.say(actor, "buildProgress", total);
                    return true;
                }
                if (placed == -2) {
                    TerminalItem.say(actor, "previewOnly");
                    return false;
                }
                total += Math.max(0, placed);
                FluidConstruction fluids = new FluidConstruction(actor,me);
                MaterialBill bill = new MaterialBill();
                boolean solid = ConstructionStatus.scan(target,tile,trigger,actor,settings.shellOnly,fluids,bill);
                if (solid) {
                    boolean done = fluids.fill(budget - Math.max(0,placed),deadline);
                    total += fluids.placed;
                    if (fluids.stopped) return false;
                    if (done) {
                        if (total == 0) TerminalItem.say(actor, "nativeDone");
                        else TerminalItem.say(actor, "constructionDone", total);
                        return false;
                    }
                    if (!precise && fluids.placed > 0) {
                        if (++rounds % 20 == 0 || rounds == 1) TerminalItem.say(actor, "buildProgress", total);
                        return true;
                    }
                }
                if (precise && total > 0) TerminalItem.say(actor, "nativePlaced", total);
                else TerminalItem.say(actor, "buildPending", total);
                if (!solid) bill.report(actor,me);
                return false;
            } catch (RuntimeException failure) {
                failed(failure);
                return false;
            } finally {
                if (me != null) me.endBatch();
                TerminalItem.syncConstructionInventory(actor);
            }
        }
    }

    // Preserve the exact-stack path: the generic predicate fallback scans the entire ME inventory.
    private static final class ShellSource implements IItemSource {
        final IItemSource inventory;
        ShellSource(IItemSource inventory) { this.inventory = inventory; }
        @Override public java.util.Map<ItemStack, Integer> take(java.util.function.Predicate<ItemStack> filter,
                boolean simulate, int count) {
            return inventory.take(s -> !TerminalItem.isHatch(s) && filter.test(s), simulate, count);
        }
        @Override public boolean takeOne(ItemStack stack, boolean simulate) {
            return !TerminalItem.isHatch(stack) && inventory.takeOne(stack, simulate);
        }
        @Override public boolean takeAll(ItemStack stack, boolean simulate) {
            return !TerminalItem.isHatch(stack) && inventory.takeAll(stack, simulate);
        }
    }
}
