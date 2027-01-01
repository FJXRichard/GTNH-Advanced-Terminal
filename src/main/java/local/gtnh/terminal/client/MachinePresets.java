package local.gtnh.terminal.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.gtnewhorizon.structurelib.StructureLib;
import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import gregtech.api.GregTechAPI;
import local.gtnh.terminal.AdvancedTerminal;
import local.gtnh.terminal.ControllerProfile;
import local.gtnh.terminal.Settings;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;

/** A local, per-player library of build parameters. No stack NBT, ME address or inventory is saved. */
final class MachinePresets {
    private static final Gson JSON=new GsonBuilder().setPrettyPrinting().create();
    private static MachinePresets instance;
    private transient Path path;
    private transient boolean readOnly;
    private Map<Integer,Entry> last=new LinkedHashMap<>();
    final List<Entry> entries=new ArrayList<>();

    static final class Entry {
        String name;
        boolean favorite;
        private int model,repeat,speed;
        private boolean ae;
        private final Map<String,Integer> channels=new LinkedHashMap<>();

        Entry(ItemStack stack,String name) {
            this.name=name;
            model=ControllerProfile.selected(stack).getItemDamage();
            Settings settings=new Settings(stack);
            repeat=settings.repeat;
            speed=settings.buildMode.ordinal();
            ae=settings.useAE;
            ChannelDataAccessor.iterateChannelData(stack).forEach(e->channels.put(e.getKey(),e.getValue()));
        }

        ItemStack controller() {
            if (model<0 || model>=GregTechAPI.METATILEENTITIES.length) return null;
            ItemStack stack=new ItemStack(GregTechAPI.sBlockMachines,1,model);
            return ControllerProfile.supported(stack) ? stack : null;
        }

        String modelName() {
            ItemStack item=controller();
            return item==null ? "#"+model:item.getDisplayName();
        }

        boolean usable() {
            return name!=null && name.length()<=48 && channels!=null && channels.size()<=128 &&
                channels.entrySet().stream().allMatch(e->e.getKey()!=null && e.getKey().length()<=128 &&
                    e.getValue()!=null && e.getValue()>0) && controller()!=null;
        }

        boolean same(Entry other) {
            return other!=null && repeat==other.repeat && speed==other.speed && ae==other.ae && channels.equals(other.channels);
        }

        void restore(ItemStack stack) {
            ChannelDataAccessor.wipeChannelData(stack);
            ControllerProfile.select(stack,controller());
            channels.forEach((key,value)->{
                if (!"gtnhterminal_controller".equals(key)) Settings.setChannel(stack,key,value);
            });
            Settings.preferences(stack,repeat,speed,ae);
        }
    }

    static MachinePresets get() {
        Minecraft mc=Minecraft.getMinecraft();
        Path path=mc.mcDataDir.toPath().resolve("config/gtnhterminal/presets-"+mc.thePlayer.getUniqueID()+".json");
        if (instance!=null && path.equals(instance.path)) return instance;
        try {
            MachinePresets result=Files.exists(path) ?
                JSON.fromJson(new String(Files.readAllBytes(path),StandardCharsets.UTF_8),MachinePresets.class) : new MachinePresets();
            if (result==null || result.entries==null || result.last==null) throw new IOException("Invalid presets");
            result.path=path;
            result.entries.removeIf(e->e==null || !e.usable());
            result.last.entrySet().removeIf(e->e.getValue()==null || !e.getValue().usable() || e.getValue().model!=e.getKey());
            instance=result;
        } catch (RuntimeException | IOException failure) {
            instance=new MachinePresets();
            instance.path=path;
            instance.readOnly=true;
            instance.warn(failure);
        }
        return instance;
    }

    private void warn(Exception error) {
        org.apache.logging.log4j.LogManager.getLogger(AdvancedTerminal.ID).warn("Machine presets: "+path,error);
        Minecraft.getMinecraft().thePlayer.addChatMessage(new ChatComponentTranslation("terminal.presetError"));
    }

    boolean store() {
        if (readOnly) return false;
        try {
            Files.createDirectories(path.getParent());
            Path temp=path.resolveSibling(path.getFileName()+".tmp");
            Files.write(temp,JSON.toJson(this).getBytes(StandardCharsets.UTF_8));
            try { Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (RuntimeException | IOException failure) { warn(failure); return false; }
    }

    static void remember(ItemStack stack) {
        if (stack==null || stack.getItem()!=AdvancedTerminal.ITEM || ControllerProfile.selected(stack)==null) return;
        MachinePresets book=get();
        Entry now=new Entry(stack,"");
        if (now.same(book.last.get(now.model))) return;
        book.last.put(now.model,now);
        book.store();
    }

    static boolean choose(ItemStack stack,ItemStack item) {
        if (stack==null || stack.getItem()!=AdvancedTerminal.ITEM || !ControllerProfile.supported(item)) return false;
        ItemStack old=ControllerProfile.selected(stack);
        if (old!=null && old.isItemEqual(item)) return true;
        remember(stack);
        Entry entry=get().last.get(item.getItemDamage());
        if (entry!=null) entry.restore(stack);
        else ControllerProfile.select(stack,item);
        StructureLib.instance().proxy().uploadChannels(stack);
        return true;
    }

    void load(Entry entry,ItemStack stack) {
        if (!entries.contains(entry) || !entry.usable()) return;
        remember(stack);
        entry.restore(stack);
        StructureLib.instance().proxy().uploadChannels(stack);
        remember(stack);
    }

    List<Entry> filter(String query) {
        List<Entry> items=new ArrayList<>();
        String needle=query.trim().toLowerCase(Locale.ROOT);
        for (Entry e:entries) if ((e.name+" "+e.modelName()).toLowerCase(Locale.ROOT).contains(needle)) items.add(e);
        items.sort((a,b)->Boolean.compare(b.favorite,a.favorite));
        return items;
    }
}
