package local.gtnh.terminal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.StatCollector;

/** A short-lived, read-only bill for still-empty positions or unsuccessful swaps. */
final class MaterialBill {
    private final Map<Part, Part> parts = new LinkedHashMap<>();
    private final Map<Set<Part>, Requirement> groups = new LinkedHashMap<>();
    private final Set<ChunkCoordinates> counted = new HashSet<>();
    private int unknown;
    private boolean partial;

    void add(ItemStack stack) {
        record(Collections.singleton(part(stack)));
    }

    // Repeated structure pieces may share a face. One position can only consume one block.
    boolean add(int x, int y, int z, Iterable<ItemStack> choices, boolean shellOnly) {
        boolean required = choices == null && !shellOnly;
        Set<Part> options = new LinkedHashSet<>();
        if (choices != null) for (ItemStack stack : choices) {
            if (stack == null || stack.getItem() == null || (shellOnly && TerminalItem.isHatch(stack))) continue;
            required = true;
            if (stack.getItemDamage() == net.minecraftforge.oredict.OreDictionary.WILDCARD_VALUE) continue;
            options.add(part(stack));
        }
        if (!required || !counted.add(new ChunkCoordinates(x,y,z))) return required;
        if (options.isEmpty()) unknown++;
        else record(options);
        return true;
    }

    void incomplete() { partial = true; }

    private Part part(ItemStack stack) {
        Part key = new Part(stack);
        Part saved = parts.get(key);
        if (saved != null) return saved;
        ItemStack copy = stack.copy();
        copy.stackSize = 1;
        saved = new Part(copy);
        parts.put(saved,saved);
        return saved;
    }

    private void record(Set<Part> options) {
        groups.computeIfAbsent(options, Requirement::new).count++;
    }

    static int available(EntityPlayerMP actor, MeMaterials me, ItemStack item) {
        long have = me == null ? 0 : me.available(item);
        for (int slot = 0; slot < actor.inventory.getSizeInventory(); slot++) {
            ItemStack stack = actor.inventory.getStackInSlot(slot);
            if (stack != null && stack.stackSize > 0 && stack.isItemEqual(item)
                && ItemStack.areItemStackTagsEqual(stack,item)) have += stack.stackSize;
        }
        return (int)Math.min(Integer.MAX_VALUE,have);
    }

    // Keep Minecraft's item hover text, and let the client translate standard block names.
    static IChatComponent name(ItemStack item) {
        IChatComponent link = item.func_151000_E();
        String key = item.getUnlocalizedName() + ".name";
        if (!item.hasDisplayName() && StatCollector.canTranslate(key)
            && StatCollector.translateToLocal(key).trim().equals(item.getDisplayName())) {
            return new ChatComponentTranslation(key).setChatStyle(link.getChatStyle());
        }
        return link;
    }

    void report(EntityPlayerMP actor, MeMaterials me) {
        if (partial) TerminalItem.say(actor,"billPartial");
        if (unknown > 0) TerminalItem.say(actor,"billUnknown",unknown);
        if (groups.isEmpty()) return;
        // One exact simulated ME extraction per distinct material, never one per cell.
        for (Part part : parts.values()) part.free = available(actor,me,part.item);
        List<Requirement> rows = new ArrayList<>(groups.values());
        rows.sort(Comparator.comparingInt(row -> row.options.size()));
        int total = 0;
        for (Requirement row : rows) {
            row.missing = row.count;
            while (row.missing > 0) {
                int assigned = row.reserve(row.missing, new HashSet<>());
                if (assigned == 0) break;
                row.missing -= assigned;
            }
            total += row.missing;
        }
        if (total == 0) return;
        rows.removeIf(row -> row.missing == 0);
        rows.sort(Comparator.comparingInt((Requirement row) -> row.missing).reversed());
        TerminalItem.say(actor,me == null ? "billShort" : "billShortME",total);
        for (Requirement row : rows) {
            TerminalItem.say(actor,"billLine",row.label(),row.missing,row.count,row.count-row.missing);
        }
    }

    private static final class Part {
        final ItemStack item;
        final Map<Requirement,Integer> used = new LinkedHashMap<>();
        int free;

        Part(ItemStack item) { this.item = item; }

        @Override public int hashCode() { return 31 * item.getItem().hashCode() + item.getItemDamage(); }
        @Override public boolean equals(Object obj) {
            if (!(obj instanceof Part)) return false;
            ItemStack other = ((Part)obj).item;
            return item.isItemEqual(other) && ItemStack.areItemStackTagsEqual(item,other);
        }
    }

    private static final class Requirement {
        final Set<Part> options;
        int count, missing;

        Requirement(Set<Part> options) { this.options = options; }

        // An alternative can be shared with a more constrained row. Reassign its earlier
        // allocation if another compatible block is free, without counting the same stock twice.
        int reserve(int limit, Set<Part> visited) {
            for (Part part : options) {
                if (part.free == 0 || visited.contains(part)) continue;
                int taken = Math.min(limit,part.free);
                part.free -= taken;
                part.used.merge(this,taken,Integer::sum);
                return taken;
            }
            for (Part part : options) {
                if (!visited.add(part)) continue;
                for (Map.Entry<Requirement,Integer> entry : part.used.entrySet()) {
                    if (entry.getKey() == this || entry.getValue() == 0) continue;
                    int moved = entry.getKey().reserve(Math.min(limit,entry.getValue()),visited);
                    if (moved > 0) {
                        entry.setValue(entry.getValue()-moved);
                        part.used.merge(this,moved,Integer::sum);
                        return moved;
                    }
                }
            }
            return 0;
        }

        IChatComponent label() {
            Iterator<Part> it = options.iterator();
            Part first = it.next();
            if (!it.hasNext()) return name(first.item);
            if (options.size() == 2)
                return new ChatComponentTranslation("terminal.billEither",name(first.item),name(it.next().item));
            for (Part choice : options) {
                if (!TerminalItem.isHatch(choice.item)) { first = choice; break; }
            }
            return new ChatComponentTranslation("terminal.billChoice",name(first.item),options.size());
        }
    }
}
