package local.gtnh.terminal.client;

import java.util.List;
import local.gtnh.terminal.ControllerProfile;
import local.gtnh.terminal.client.MachinePresets.Entry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Keyboard;

/** A named preset is separate from the automatic last-used record. */
final class PresetPanel {
    private static final int SIZE=7;
    private final MachinePresets book=MachinePresets.get();
    private final TerminalScreen screen;
    private final Minecraft mc=Minecraft.getMinecraft();
    private final TerminalButton[] rows=new TerminalButton[SIZE];
    private final TerminalButton[] stars=new TerminalButton[SIZE];
    private GuiTextField input;
    private TerminalButton load,rename,remove,save,prev,next;
    private List<Entry> filtered;
    private int offset;
    private Entry selection;
    private String query="",error;
    private enum Action { LIST, SAVE, RENAME, REMOVE }
    private Action action=Action.LIST;

    PresetPanel(TerminalScreen screen) { this.screen=screen; }
    private static String tr(String key) { return WorldProjection.tr(key); }
    private ItemStack held() { return mc.thePlayer.getHeldItem(); }
    private TerminalButton add(int id,int x,int y,int w,String text) {
        return screen.button(id,x,y,w,20,text);
    }

    void build() {
        String value=input==null ? null:input.getText();
        boolean focused=input!=null && input.isFocused();
        stop();
        if (action!=Action.LIST) {
            if (action!=Action.REMOVE) {
                input=text(13,85,274);
                ItemStack item=ControllerProfile.selected(held());
                input.setText(value!=null?value:action==Action.RENAME ? selection.name : item==null?"":item.getDisplayName());
                input.setFocused(true);
                input.setSelectionPos(0);
            }
            add(100,8,119,140,tr(action==Action.REMOVE?"presetDelete":"apply"));
            add(101,152,119,140,tr("cancelHeight"));
            return;
        }
        input=text(54,36,233);
        input.setText(query);
        input.setFocused(focused);
        for (int i=0;i<SIZE;i++) {
            rows[i]=add(80+i,8,55+22*i,255,"");
            stars[i]=add(87+i,266,55+22*i,26,"");
        }
        prev=add(94,8,211,36,"<");
        next=add(95,256,211,36,">");
        save=add(96,8,246,76,tr("presetSave"));
        load=add(97,88,246,62,tr("presetLoad"));
        rename=add(98,154,246,70,tr("presetRename"));
        remove=add(99,228,246,64,tr("presetDelete"));
        refresh();
    }

    private GuiTextField text(int x,int y,int w) {
        GuiTextField field=new GuiTextField(mc.fontRenderer,x,y,w,11);
        field.setEnableBackgroundDrawing(false);
        field.setMaxStringLength(48);
        return field;
    }

    void stop() {
        if (input!=null) input.setFocused(false);
        input=null;
    }

    private void refresh() {
        filtered=book.filter(query);
        offset=Math.max(0,Math.min(offset,Math.max(0,(filtered.size()-1)/SIZE*SIZE)));
        if (!filtered.contains(selection)) selection=null;
        for (int i=0;i<SIZE;i++) {
            TerminalButton b=rows[i];
            b.visible=stars[i].visible=offset+i<filtered.size();
            if (!b.visible) continue;
            Entry e=filtered.get(offset+i);
            b.icon=e.controller();
            b.selected=e==selection;
            String label=e.name.equals(e.modelName())?e.name:e.name+"   ·   "+e.modelName();
            b.displayString=mc.fontRenderer.trimStringToWidth(label,b.labelWidth()-5);
            stars[i].displayString=e.favorite?"★":"☆";
        }
        prev.enabled=offset>0;
        next.enabled=offset+SIZE<filtered.size();
        save.enabled=ControllerProfile.selected(held())!=null;
        rename.enabled=remove.enabled=load.enabled=selection!=null;
    }

    void draw(TerminalTheme theme) {
        screen.line(tr("presets"),38,10);
        if (action==Action.LIST) {
            screen.line(tr("presetSearch"),8,36);
            theme.field.drawFramed(mc,49,30,243,20);
            if (filtered.isEmpty()) screen.centered(tr(query.isEmpty()?"presetEmpty":"presetNoMatch"),150,112);
            screen.centered((offset/SIZE+1)+" / "+Math.max(1,(filtered.size()+SIZE-1)/SIZE),150,217);
        } else {
            screen.centered(tr(action==Action.SAVE?"presetSave":action==Action.RENAME?"presetRename":"presetConfirm"),150,50);
            if (input!=null) theme.field.drawFramed(mc,8,79,284,20);
            else screen.centered(mc.fontRenderer.trimStringToWidth(selection.name,276),150,85);
            if (error!=null) screen.centered(error,150,151);
        }
        if (input!=null) {
            input.setTextColor(theme.field.text);
            input.drawTextBox();
        }
    }

    private void switchTo(Action next) {
        stop();
        action=next;
        error=null;
        screen.rebuild();
    }

    boolean back() {
        if (action==Action.LIST) { stop(); return false; }
        switchTo(Action.LIST);
        return true;
    }

    private void commit() {
        if (action==Action.REMOVE) {
            book.entries.remove(selection);
            selection=null;
        } else {
            String name=input.getText().trim();
            if (name.isEmpty()) { error=tr("presetName"); return; }
            for (Entry e:book.entries) if (e.name.equalsIgnoreCase(name) && (action==Action.SAVE || e!=selection)) {
                error=tr("presetDuplicate"); return;
            }
            if (action==Action.SAVE) {
                if (ControllerProfile.selected(held())==null) return;
                selection=new Entry(held(),name);
                book.entries.add(0,selection);
            } else selection.name=name;
            query="";
            offset=Math.max(0,book.filter("").indexOf(selection))/SIZE*SIZE;
        }
        book.store();
        switchTo(Action.LIST);
    }

    void press(int id) {
        if (id==100) { commit(); return; }
        if (id==101) { back(); return; }
        if (id>=80 && id<=93) {
            Entry e=filtered.get(offset+(id-80)%SIZE);
            if (id>=87) {
                e.favorite=!e.favorite;
                book.store();
                offset=book.filter(query).indexOf(e)/SIZE*SIZE;
            }
            selection=e;
            refresh();
        } else if (id==94 || id==95) scroll(id==94?-1:1);
        else if (id==96) switchTo(Action.SAVE);
        else if (id==97 && selection!=null) {
            book.load(selection,held());
            screen.home();
        } else if (id==98) switchTo(Action.RENAME);
        else if (id==99) switchTo(Action.REMOVE);
    }

    void scroll(int step) {
        if (action==Action.LIST) { offset+=step*SIZE; refresh(); }
    }

    void click(int x,int y,int button) {
        if (input!=null) input.mouseClicked(x,y,button);
    }

    boolean key(char c,int key) {
        if (key==Keyboard.KEY_ESCAPE) return false;
        if (input==null || !input.isFocused()) return action!=Action.LIST;
        if (key==Keyboard.KEY_RETURN || key==Keyboard.KEY_NUMPADENTER) {
            if (action!=Action.LIST) commit();
            else if (filtered.size()==1) { selection=filtered.get(0); press(97); }
            return true;
        }
        if (input.textboxKeyTyped(c,key) && action==Action.LIST) {
            query=input.getText();
            offset=0;
            refresh();
        }
        return true;
    }
}
