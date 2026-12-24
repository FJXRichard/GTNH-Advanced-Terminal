package local.gtnh.terminal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.LogManager;

import com.gtnewhorizon.structurelib.structure.IChannelDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElement.BlocksToPlace;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import net.minecraft.item.ItemStack;

/** Distinct native projector inputs, not estimates of machine performance or the installed tier. */
public final class StructureTiers {
    static final int MAX_INPUT = 64;
    private static final Map<Integer, List<Integer>> CACHE = new HashMap<>();
    private static final ThreadLocal<StructureTiers> ACTIVE = new ThreadLocal<>();
    private final MTEEnhancedMultiBlockBase<?> probe;
    private final IStructureDefinition<?> definition;
    private final Map<String, List<IStructureElement<?>>> pieces = new HashMap<>();
    private final List<Object> signature = new ArrayList<>();
    private int remaining = 16384;

    private StructureTiers(MTEEnhancedMultiBlockBase<?> prototype) {
        // Never attach a world or call onPreviewConstruct on the registry instance or live controller.
        probe = (MTEEnhancedMultiBlockBase<?>) prototype.newMetaEntity(null);
        if (probe == prototype || probe.getBaseMetaTileEntity() != null) throw new IllegalStateException("Attached probe");
        definition = probe.getStructureDefinition();
    }

    public static synchronized List<Integer> choices(ItemStack controller) {
        MTEEnhancedMultiBlockBase<?> machine = ControllerProfile.machine(controller);
        if (machine == null || !Settings.HAS_MACHINE_CHANNELS || Settings.masterDimension(machine) != null
            || ACTIVE.get() != null) return Collections.emptyList();
        int id = controller.getItemDamage();
        List<Integer> found = CACHE.get(id);
        if (found == null) {
            try {
                found = new StructureTiers(machine).analyze();
            } catch (RuntimeException | LinkageError unsupported) {
                // Custom construct methods may require a live world. Leave their native default alone.
                LogManager.getLogger(AdvancedTerminal.ID).debug("Cannot probe projector inputs for " + id, unsupported);
                found = Collections.emptyList();
            }
            CACHE.put(id, found);
        }
        return found;
    }

    static void pinChannels(IStructureDefinition<?> definition, ItemStack trigger) {
        if (definition == null) return;
        java.util.Collection<IChannelDefinition> options = definition.getChannelDefinitions();
        if (options == null) return;
        for (IChannelDefinition option : options) {
            if (option == null) continue;
            String key = option.getChannel();
            if (key == null || key.trim().isEmpty()) continue;
            if (Settings.HATCH.equals(key) || "gt_no_hatch".equals(key) || "if_upgrade".equals(key)
                || com.gtnewhorizon.structurelib.StructureLibAPI.CHANNEL_SHOW_ERROR.equals(key)) continue;
            if (Settings.channel(trigger, key) == 0) Settings.setChannel(trigger, key, Math.max(1, option.getMinimumValue()));
        }
        if (Settings.channel(trigger, Settings.GLASS) == 0) Settings.setChannel(trigger, Settings.GLASS, 1);
        if (Settings.channel(trigger, Settings.COIL) == 0) Settings.setChannel(trigger, Settings.COIL, 1);
    }

    private List<Integer> analyze() {
        if (definition == null) return Collections.emptyList();
        ItemStack defaults = new ItemStack(AdvancedTerminal.ITEM);
        pinChannels(definition, defaults);
        Map<List<Object>, Integer> unique = new LinkedHashMap<>();
        ACTIVE.set(this);
        try {
            // Do not stop at a plateau: some structures switch pieces at a later threshold.
            for (int value = 1; value <= MAX_INPUT; value++) {
                ItemStack trigger = defaults.copy();
                trigger.stackSize = value;
                signature.clear();
                probe.construct(trigger, true);
                if (signature.isEmpty()) return Collections.emptyList();
                unique.putIfAbsent(new ArrayList<>(signature), value);
            }
        } finally {
            ACTIVE.remove();
        }
        return unique.size() < 2 ? Collections.emptyList()
            : Collections.unmodifiableList(new ArrayList<>(unique.values()));
    }

    /** Intercept only the detached probe, before GT tries to look up the controller's world. */
    public static boolean capture(Object machine, String name, ItemStack trigger, int a, int b, int c) {
        if (ProjectionShape.capture(machine, name, a, b, c)) return true;
        StructureTiers active = ACTIVE.get();
        if (active == null || active.probe != machine) return false;
        active.record(name, trigger, a, b, c);
        return true;
    }

    private void record(String name, ItemStack trigger, int a, int b, int c) {
        if (--remaining < 0) throw new IllegalStateException("Projector probe budget exceeded");
        // A piece name identifies an immutable layout in this definition. Record each occurrence and offset,
        // but sample each distinct element only once per piece, independent of the volume of the structure.
        signature.add(name);
        signature.add(a);
        signature.add(b);
        signature.add(c);
        for (IStructureElement<?> element : pieces.computeIfAbsent(name, this::elements)) {
            if (--remaining < 0) throw new IllegalStateException("Projector probe budget exceeded");
            signature.add(materials(element, trigger));
        }
    }

    private List<IStructureElement<?>> elements(String name) {
        List<IStructureElement<?>> result = new ArrayList<>();
        IdentityHashMap<IStructureElement<?>, Boolean> seen = new IdentityHashMap<>();
        for (IStructureElement<?> element : definition.getStructureFor(name)) {
            if (!element.isNavigating() && seen.put(element, true) == null) result.add(element);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private List<Object> materials(IStructureElement<?> element, ItemStack trigger) {
        try {
            BlocksToPlace blocks = ((IStructureElement<Object>) element).getBlocksToPlace(probe, null, 0, 0, 0, trigger, null);
            if (blocks == null || blocks.getStacks() == null) return null;
            List<Object> items = new ArrayList<>();
            int limit = 256;
            for (ItemStack item : blocks.getStacks()) {
                if (--limit < 0) return null;
                if (item == null) continue;
                items.add(item.getItem());
                items.add(item.getItemDamage());
                items.add(item.hasTagCompound() ? item.getTagCompound().copy() : null);
            }
            return items;
        } catch (RuntimeException needsWorld) {
            // A dynamic element cannot supply a world-independent material signature.
            return null;
        }
    }
}
