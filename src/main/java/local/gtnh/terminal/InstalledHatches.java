package local.gtnh.terminal;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;

import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElementChain;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import net.minecraft.tileentity.TileEntity;

/** GT's item filter only offers hatches still needed to reach a quota. A hatch already
 * installed at a permitted spot must use the same skip predicate as survivalPlaceBlock. */
public final class InstalledHatches {
    private static final Map<IStructureElement<?>, BiPredicate<?,?>> RULES =
        Collections.synchronizedMap(new WeakHashMap<>());

    public static <T> void register(IStructureElement<T> element,
            BiPredicate<? super T,? super IGregTechTileEntity> rule) {
        if (rule != null) RULES.put(element,rule);
    }

    static boolean accepted(Object machine, IStructureElement<?> element, TileEntity tile) {
        return TerminalItem.isHatchAt(tile) && matches(machine,element,(IGregTechTileEntity)tile);
    }

    @SuppressWarnings("unchecked")
    private static boolean matches(Object machine, IStructureElement<?> element, IGregTechTileEntity tile) {
        if (element instanceof IStructureElementChain) {
            for (IStructureElement<?> option : ((IStructureElementChain<?>)element).fallbacks()) {
                if (matches(machine,option,tile)) return true;
            }
        }
        BiPredicate<Object,IGregTechTileEntity> rule = (BiPredicate<Object,IGregTechTileEntity>)RULES.get(element);
        return rule != null && rule.test(machine,tile);
    }
}
