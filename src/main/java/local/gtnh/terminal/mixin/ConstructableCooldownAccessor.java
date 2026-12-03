package local.gtnh.terminal.mixin;

import com.gtnewhorizon.structurelib.alignment.constructable.ConstructableUtility;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = ConstructableUtility.class, remap = false)
public interface ConstructableCooldownAccessor {
    @Invoker("getLastUseMilis")
    static long terminalLastUse(EntityPlayer player) {
        throw new AssertionError();
    }

    @Invoker("setLastUseMilis")
    static void terminalRecordUse(EntityPlayer player) {
        throw new AssertionError();
    }
}
