package local.gtnh.terminal.client;

import java.nio.FloatBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/** Project the three block axes using Minecraft's world matrices, including bobbing and FOV.
 * Mouse deltas use the basis at mouse-down, so integer rounding never accumulates. */
final class ProjectionHandles {
    private static final int[] COLORS = {0xfffa6057,0xff73ed76,0xff69aaff};
    private static final int ARM = 38;
    private final FloatBuffer model = BufferUtils.createFloatBuffer(16), projection = BufferUtils.createFloatBuffer(16);
    private final double[] vx = new double[3], vy = new double[3], pixels = new double[3];
    private final int[] start = new int[3];
    private final WorldProjection view;
    private int x,y,downX,downY,drag=-1,previous=-1;
    private long lastPress;
    private boolean visible;
    private double yaw;

    ProjectionHandles(WorldProjection view) { this.view=view; }

    private double component(int row, int col) {
        double sum=0;
        for (int i=0; i<4; i++) sum+=projection.get(4*i+row)*model.get(4*col+i);
        return sum;
    }

    private double center(int row) {
        return component(row,3)+.5*(component(row,0)+component(row,1)+component(row,2));
    }

    void project(int width,int height,int panelX) {
        model.clear();
        projection.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX,model);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX,projection);
        double w=center(3);
        visible=w>.05;
        if (!visible) return;
        double sx=center(0)/w, sy=center(1)/w;
        x=(int)Math.round(width*.5*(1+sx));
        y=(int)Math.round(height*.5*(1-sy));
        visible=x>=0 && x<width && y>=0 && y<height;
        if (!visible || drag>=0) return;
        yaw=Math.toRadians(Minecraft.getMinecraft().thePlayer.rotationYaw);
        for(int i=0;i<3;i++) {
            double dx=(component(0,i)-sx*component(3,i))*width/(2*w);
            double dy=(sy*component(3,i)-component(1,i))*height/(2*w);
            pixels[i]=Math.hypot(dx,dy);
            if (pixels[i] < .01) { dx=0; dy=1; }
            double angle=Math.atan2(dy,dx);
            // Looking straight down an axis would otherwise leave no clickable target.
            if (pixels[i]<2 && i!=1) angle=dy<0 ? -Math.PI/3 : Math.PI/3;
            for (int j=0;j<i;j++) {
                if (Math.cos(angle)*vx[j]+Math.sin(angle)*vy[j]>.89) angle+=.65;
            }
            vx[i]=Math.cos(angle);
            vy[i]=Math.sin(angle);
            pixels[i]=Math.max(7,Math.min(42,pixels[i]));
        }
    }

    private int hit(int mx,int my) {
        if (!visible) return -1;
        int dx=mx-x,dy=my-y;
        if (Math.abs(dx)<=7 && Math.abs(dy)<=7) return 3;
        double best=6;
        int match=-1;
        for (int a=0;a<3;a++) {
            double along=vx[a]*dx+vy[a]*dy, across=Math.abs(vx[a]*dy-vy[a]*dx);
            if (along>=9 && along<=ARM+10 && across<best) { best=across; match=a; }
        }
        return match;
    }

    boolean press(ProjectionScreen panel,int mx,int my) {
        int h=hit(mx,my);
        if (h<0) return false;
        long now=Minecraft.getSystemTime();
        if (h<3 && previous==h && now-lastPress<330 && Math.hypot(mx-downX,my-downY)<6) {
            previous=drag=-1;
            panel.editCoordinate(h);
            return true;
        }
        drag=previous=h;
        lastPress=now;
        downX=mx; downY=my;
        for (int i=0;i<3;i++) start[i]=view.coordinate(i);
        return true;
    }

    boolean dragging() { return drag>=0; }
    void release() { drag=-1; }
    void cancel() {
        if (drag>=0) view.position(start[0],start[1],start[2]);
        release();
    }

    void move(int mx,int my) {
        if (drag<0) return;
        int dx=mx-downX,dy=my-downY;
        if (Math.abs(dx)+Math.abs(dy)>3) previous=-1;
        int step=GuiScreen.isCtrlKeyDown()?16:GuiScreen.isShiftKeyDown()?5:1;
        int[] next=start.clone();
        if (drag==3) {
            // On a nearly edge-on floor, use camera-relative forward/right instead of dividing by zero.
            double det=vx[0]*vy[2]-vx[2]*vy[0];
            if (Math.abs(det)>.35 && pixels[0]>7 && pixels[2]>7) {
                next[0]+=step*(int)Math.round((dx*vy[2]-dy*vx[2])/(det*pixels[0]));
                next[2]+=step*(int)Math.round((dy*vx[0]-dx*vy[0])/(det*pixels[2]));
            } else {
                double unit=Math.max(pixels[0],pixels[2]);
                next[0]+=step*(int)Math.round((-dx*Math.cos(yaw)+dy*Math.sin(yaw))/unit);
                next[2]+=step*(int)Math.round((-dx*Math.sin(yaw)-dy*Math.cos(yaw))/unit);
            }
        } else next[drag]+=step*(int)Math.round((vx[drag]*dx+vy[drag]*dy)/pixels[drag]);
        for (int a=0;a<3;a++) next[a]=view.clamp(a,next[a]);
        if (next[0]!=view.coordinate(0) || next[1]!=view.coordinate(1) || next[2]!=view.coordinate(2))
            view.position(next[0],next[1],next[2]);
    }

    void draw(int mouseX,int mouseY,int panelX) {
        if (!visible) return;
        int hover=drag<0 ? hit(mouseX,mouseY):drag;
        Minecraft mc=Minecraft.getMinecraft();
        GL11.glPushMatrix();
        // Leave all handles accessible at the smallest supported resolution.
        GL11.glTranslatef(x,y,0);
        try {
            for (int i=0;i<3;i++) {
                int color=hover==i ? 0xffffffff:COLORS[i];
                GL11.glPushMatrix();
                GL11.glRotatef((float)Math.toDegrees(Math.atan2(vy[i],vx[i])),0,0,1);
                Gui.drawRect(6,-2,ARM-4,2,0xbb101010);
                Gui.drawRect(6,-1,ARM-5,1,color);
                for(int j=0;j<4;j++) Gui.drawRect(ARM-12+j,j-4,ARM-11+j,4-j,color);
                GL11.glPopMatrix();
                int u=(int)Math.round(ARM*vx[i]),v=(int)Math.round(ARM*vy[i]);
                Gui.drawRect(u-6,v-6,u+6,v+6,0xe8131313);
                mc.fontRenderer.drawString("XYZ".substring(i,i+1),u-3,v-4,color);
            }
            Gui.drawRect(-7,-7,7,7,0xe8131313);
            int ink=hover==3?0xffffffff:0xffffce44;
            Gui.drawRect(-5,-5,5,5,ink);
            Gui.drawRect(-3,-3,3,3,0xff252525);
        } finally { GL11.glPopMatrix(); }
        if (drag>=0 || hover>=0 && mouseX<panelX) {
            String msg=drag>=0 ? "X "+view.coordinate(0)+"   Y "+view.coordinate(1)+"   Z "+view.coordinate(2)
                : WorldProjection.tr(hover==3?"dragPlane":"dragAxis");
            int w=mc.fontRenderer.getStringWidth(msg);
            int at=Math.max(4,Math.min(mouseX+9,panelX-w-6)), top=Math.max(4,mouseY-18);
            Gui.drawRect(at-3,top-2,at+w+3,top+10,0xda141414);
            mc.fontRenderer.drawStringWithShadow(msg,at,top,0xffffff);
        }
    }
}
