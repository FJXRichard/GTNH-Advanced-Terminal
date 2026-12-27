package local.gtnh.terminal;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import com.gtnewhorizon.gtnhmixins.ILateMixinLoader;
import com.gtnewhorizon.gtnhmixins.LateMixin;

@LateMixin
public final class TerminalMixins implements ILateMixinLoader {
    @Override
    public String getMixinConfig() {
        return "mixins.gtnhterminal.late.json";
    }

    @Override
    public List<String> getMixins(Set<String> loadedMods) {
        return Arrays.asList("StructureDefinitionMixin", "StructureUtilityAccessor", "StructureCheckerMixin",
            "ConstructableCooldownAccessor", "SurvivalWalkerMixin", "FluidElementMixin", "StructureProbeMixin",
            "HatchElementMixin");
    }
}
