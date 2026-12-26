package local.gtnh.terminal.qa;

import static local.gtnh.terminal.qa.TerminalValidation.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import gregtech.api.enums.ItemList;
import local.gtnh.terminal.AdvancedTerminal;
import local.gtnh.terminal.ControllerProfile;
import local.gtnh.terminal.ProjectionBounds;
import local.gtnh.terminal.ProjectionShape;
import local.gtnh.terminal.Settings;
import local.gtnh.terminal.client.WorldProjection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraftforge.common.util.ForgeDirection;
import org.lwjgl.input.Keyboard;

/** Exercise the real 2.9.3 structure definitions, the live world renderer and the vanilla GUI. */
final class ProjectionCases {
    static Object field(Object owner, String name) throws Exception {
        Field f = (owner == null ? WorldProjection.class : owner.getClass()).getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
    }

    static Object view() throws Exception { return field(null,"INSTANCE"); }

    static Object call(Object owner, String name, Object... args) throws Exception {
        for (Method m : owner.getClass().getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterTypes().length != args.length) continue;
            m.setAccessible(true);
            return m.invoke(owner,args);
        }
        throw new AssertionError("Missing " + name);
    }

    static void key(GuiScreen screen, char c, int key) throws Exception {
        for (Method m : screen.getClass().getDeclaredMethods()) {
            if (!Arrays.equals(m.getParameterTypes(),new Class<?>[]{char.class,int.class})) continue;
            m.setAccessible(true);
            m.invoke(screen,c,key);
            return;
        }
        throw new AssertionError("Missing keyboard handler");
    }

    // 2.9.3 emits both a hardware key press and a character event. Use the actual LWJGL3ify
    // buffer and GuiScreen dispatch, without sending input to the user's desktop.
    static void press(int code, char c, boolean text) throws Exception {
        Class<?> keyboard=Class.forName("org.lwjglx.input.Keyboard");
        Class<?> event=Class.forName("org.lwjglx.input.Keyboard$KeyEvent");
        Class<?> state=Class.forName("org.lwjglx.input.Keyboard$KeyState");
        Object press=event.getConstructor(int.class,int.class,int.class,state,long.class)
            .newInstance(code,code,(int)c,state.getField("PRESS").get(null),System.nanoTime());
        keyboard.getMethod("addRawKeyEvent",event).invoke(null,press);
        if (text) {
            Class<?> input=Class.forName("me.eigenraven.lwjgl3ify.api.InputEvents");
            Class<?> t=Class.forName(input.getName()+"$TextEvent");
            input.getMethod("injectTextEvent",t).invoke(null,t.getConstructor(String.class).newInstance(String.valueOf(c)));
            keyboard.getMethod("addCharEvent",int.class,int.class).invoke(null,0,(int)c);
        }
        for (int i=0;i<(text?2:1);i++) {
            require(Keyboard.next(),"LWJGL key queue");
            GuiScreen screen=Minecraft.getMinecraft().currentScreen;
            if (screen!=null) screen.handleKeyboardInput();
            else call(view(),"key",new cpw.mods.fml.common.gameevent.InputEvent.KeyInputEvent());
        }
    }

    static void typeNumber(int value) throws Exception {
        for (char c:Integer.toString(value).toCharArray())
            press(c=='-' ? Keyboard.KEY_MINUS : c=='0'?Keyboard.KEY_0:Keyboard.KEY_1+c-'1',c,true);
    }

    static void number(Minecraft mc, int x, int y, int value) throws Exception {
        click(mc,x,y,0);
        typeNumber(value);
        Field editor = field(mc.currentScreen,"page").getClass().getSuperclass().getDeclaredField("input");
        editor.setAccessible(true);
        net.minecraft.client.gui.GuiTextField input = (net.minecraft.client.gui.GuiTextField)editor.get(field(mc.currentScreen,"page"));
        require(input != null && input.getText().equals(Integer.toString(value)), "edit field expected " + value
            + ", actual " + (input == null ? "missing" : input.getText()));
        key(mc.currentScreen,'\r',Keyboard.KEY_RETURN);
    }

    private static ProjectionShape shape(ItemStack model, String channel, int n) {
        ItemStack terminal = new ItemStack(AdvancedTerminal.ITEM);
        require(ControllerProfile.select(terminal,model),"select " + model);
        Settings.setChannel(terminal,channel,n);
        ProjectionShape shape = ProjectionShape.read(terminal);
        require(shape != null,"native projection for " + model);
        return shape;
    }

    static void shapes(ProjectionShape furnace) {
        checkSlices(furnace,"EBF",4,false);
        for (int height : new int[]{3,6,12}) checkSlices(shape(ItemList.Distillation_Tower.get(1),
            Settings.HEIGHT,height),"tower " + height,height,false);
        checkSlices(shape(controllerNamed("MTENanoForge"),ControllerProfile.TIER,4),"Nano Forge T4",0,true);
    }

    private static void checkSlices(ProjectionShape shape, String name, int height, boolean large) {
        int count = -1;
        for (ForgeDirection face : new ForgeDirection[]{ForgeDirection.NORTH,ForgeDirection.EAST,
                ForgeDirection.SOUTH,ForgeDirection.WEST}) for (boolean mirror : new boolean[]{false,true}) {
            ProjectionBounds box = shape.bounds(face,mirror);
            require(height == 0 || box.size(1) == height,name + " height " + box.size(1));
            ProjectionShape.Preview full = shape.preview(face,mirror,1,box.min(1),box.max(1));
            if (count == -1) count = full.count;
            require(full.count == count && full.sampled() == large && full.offsets.length == Math.min(4096,count),
                name + " visible budget, total " + count);
            Set<ChunkCoordinates> all = null;
            for (int axis=0;axis<3;axis++) {
                Set<ChunkCoordinates> seen = new HashSet<>();
                for (int n=box.min(axis);n<=box.max(axis);n++) {
                    ProjectionShape.Preview slice = shape.preview(face,mirror,axis,n,n);
                    require(!slice.sampled(),name + " individual slice must fit");
                    for (ChunkCoordinates p : slice.offsets) require(ProjectionBounds.component(p,axis)==n && seen.add(p),
                        "unique projected block on the correct plane");
                }
                require(seen.size()==count && (all==null || all.equals(seen)) && seen.containsAll(Arrays.asList(full.offsets)),
                    name + " complete set before sampling on axis " + axis + " " + seen.size() + "/" + count);
                all = seen;
            }
        }
        log("PASS XYZ layers, four facings and mirror, " + name + " " + count + " shell coordinates");
    }

    static void fit(Minecraft mc) {
        GuiScreen s = mc.currentScreen;
        int w = s.width, h = s.height;
        s.setWorldAndResolution(mc,320,240);
        for (Object entry : screenButtons(s)) {
            GuiButton b = (GuiButton)entry;
            if (!b.visible) continue;
            require(b.xPosition > 160 && b.yPosition >= 0 && b.xPosition+b.width <= 320 && b.yPosition+b.height <= 240,
                "panel stays right of crosshair " + b.id);
            for (Object other : screenButtons(s)) {
                GuiButton c = (GuiButton)other;
                if (c == b || !c.visible) continue;
                require(b.xPosition+b.width <= c.xPosition || c.xPosition+c.width <= b.xPosition
                    || b.yPosition+b.height <= c.yPosition || c.yPosition+c.height <= b.yPosition,
                    "overlapping controls " + b.id + " and " + c.id);
            }
        }
        s.setWorldAndResolution(mc,w,h);
    }

    static void single() throws Exception {
        Object layers = field(view(),"layers");
        require((int)call(layers,"axis")==1 && (int)call(layers,"current")==2
            && call(layers,"mode").toString().equals("SINGLE"),"second Y layer kept");
        checkRange(1,1);
    }

    private static void checkRange(int from, int to) throws Exception {
        Object view = view(), layers = field(view,"layers");
        int axis = (int)call(layers,"axis");
        require((int)call(layers,"first")==from && (int)call(layers,"last")==to,
            "inclusive slice " + from + ".." + to + ", got " + call(layers,"first") + ".." + call(layers,"last"));
        ChunkCoordinates[] cells = (ChunkCoordinates[])field(view,"cells");
        require(cells.length > 0, "visible furnace layers");
        for (ChunkCoordinates p : cells) {
            int n = ProjectionBounds.component(p,axis);
            require(n>=from && n<=to,"renderer cuts the right axis");
        }
    }

    static void layers(Minecraft mc) throws Exception {
        GuiScreen screen = mc.currentScreen;
        Object view = view(), layers = field(view,"layers");
        Object support = field(view,"support");
        require((boolean)call(layers,"full"),"full by default");
        require(Arrays.stream(mc.gameSettings.keyBindings).filter(k -> k.getKeyDescription().startsWith("terminal.key.")
            && k.getKeyCode() == Keyboard.KEY_NONE).count()==2,"two unbound optional shortcuts");
        clickButton(mc,17);
        fit(mc);
        clickButton(mc,23);
        clickButton(mc,29);
        checkRange(0,0);
        clickButton(mc,28);
        single();
        clickButton(mc,25);
        checkRange(0,1);
        clickButton(mc,26);
        checkRange(1,3);
        clickButton(mc,24);
        checkRange(1,3);
        clickButton(mc,27);
        checkRange(1,2);
        GuiButton minus = button(screen,27);
        int x = minus.xPosition, y = minus.yPosition;
        number(mc,x+40,y+8,1);
        checkRange(0,2);
        number(mc,x+90,y+8,4);
        checkRange(0,3);
        clickButton(mc,23);
        clickButton(mc,30);
        checkRange(0,0);
        int rot = (int)field(view,"rotation");
        require((boolean)call(screen,"scroll",x+20,y+24,1) && rot==(int)field(view,"rotation"),"wheel slices only");
        single();
        click(mc,x+6,y+25,0);
        call(field(screen,"page"),"drag",135);
        checkRange(3,3);
        clickButton(mc,32);
        checkRange(0,3);
        clickButton(mc,23);
        clickButton(mc,31);
        checkRange(3,3);
        require(support == field(view,"support"),"slicing does not change physical support");
        for (int axis : new int[]{0,2,1}) {
            clickButton(mc,20+axis);
            require((int)call(layers,"axis") == axis,"axis " + axis);
            clickButton(mc,29);
            int start = (int)call(layers,"first");
            checkRange(start,start);
            require(!(boolean)call(screen,"scroll",5,5,1) && rot==(int)field(view,"rotation"),"wheel outside stays neutral");
            press(Keyboard.KEY_R,'r',false);
            require(((rot+1)&3)==(int)field(view,"rotation"),"R turns the sliced preview");
            withShift(() -> press(Keyboard.KEY_R,'R',false));
            require(rot==(int)field(view,"rotation"),"Shift R reverses");
            click(mc,5,5,2);
            click(mc,5,5,2);
            checkRange(start,start);
        }
        number(mc,x+54,y+8,2);
        single();
        escapeMenu(screen);
        require(button(screen,17) != null && isSelected(button(screen,17)),"Esc returns with layer active");
        clickButton(mc,3);
        require(call(layers,"coordinates",call(view,"coordinate",1)).equals("Y = 162"),"layer translates with controller");
        clickButton(mc,2);
        clickButton(mc,17);
        single();
        log("PASS full, single, both cuts, range, numeric edits, slider, wheel routing, restore, XYZ, movement, Esc");
    }
}
