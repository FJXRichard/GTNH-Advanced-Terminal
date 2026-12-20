package local.gtnh.terminal;

import net.minecraft.util.ChunkCoordinates;
import net.minecraftforge.common.util.ForgeDirection;

/** Integer block geometry. A plan knows nothing about the rendered subset or placement. */
public final class AlignmentPlan {
    public enum Rule { LOW, HIGH, CENTER, CENTER_PLUS, CONTROLLER, FRONT }
    public final ProjectionBounds reference;
    public final ChunkCoordinates controller;
    public final ForgeDirection front;
    public final Rule[] rules = {Rule.CENTER,Rule.LOW,Rule.CENTER};
    // West, east, down, up, north, south. Each consecutive pair is one axis.
    public int side, gap, radius = 1;
    public boolean snap;

    public AlignmentPlan(ProjectionBounds box, ChunkCoordinates controller, ForgeDirection front) {
        reference = box;
        this.controller = controller;
        this.front = front;
    }

    public AlignmentPlan(AlignmentPlan plan) {
        this(plan.reference,plan.controller,plan.front);
        System.arraycopy(plan.rules,0,rules,0,3);
        side = plan.side;
        gap = plan.gap;
        snap = plan.snap;
        radius = plan.radius;
    }

    public int axis() { return side/2; }
    public int cross(int index) { return index < axis() ? index : index+1; }

    public void recommend(ProjectionBounds current, ForgeDirection facing) {
        int best = Integer.MIN_VALUE;
        for (int a : new int[]{0,2,1}) {
            int delta = current.centerTwice(a)-reference.centerTwice(a);
            int score = Math.abs(delta)-current.size(a)-reference.size(a);
            if (score > best) {
                best = score;
                side = 2*a + (delta >= 0 ? 1 : 0);
            }
            if (hasFront(a,facing)) rules[a] = Rule.FRONT;
        }
    }

    private static int component(ForgeDirection d, int a) {
        return a == 0 ? d.offsetX : a == 1 ? d.offsetY : d.offsetZ;
    }

    private boolean hasFront(int a, ForgeDirection face) {
        return front != null && component(front,a) != 0 && component(face,a) != 0;
    }

    public boolean odd(int a, ProjectionBounds shape) { return ((shape.size(a)^reference.size(a)) & 1) != 0; }

    public boolean available(int a, Rule rule, ProjectionBounds shape, ForgeDirection face) {
        if (rule == Rule.CONTROLLER) return controller != null;
        if (rule == Rule.FRONT) return hasFront(a,face);
        if (rule == Rule.CENTER_PLUS) return odd(a,shape);
        return true;
    }

    public void cycle(int a, ProjectionBounds shape, ForgeDirection face, int step) {
        Rule[] values = Rule.values();
        do {
            rules[a] = values[(rules[a].ordinal()+step+values.length)%values.length];
        } while (!available(a,rules[a],shape,face));
    }

    public int target(int a, ProjectionBounds shape, ForgeDirection face) {
        if (a == axis()) return (side & 1) == 1
            ? reference.max(a)+gap+1-shape.min(a) : reference.min(a)-gap-1-shape.max(a);
        if (!available(a,rules[a],shape,face)) rules[a] = Rule.CENTER;
        return aligned(a,rules[a],shape,face);
    }

    public int aligned(int a, Rule rule, ProjectionBounds shape, ForgeDirection face) {
        switch (rule) {
            case LOW: return reference.min(a) - shape.min(a);
            case HIGH: return reference.max(a) - shape.max(a);
            case CONTROLLER: return ProjectionBounds.component(controller,a);
            case FRONT:
                return (component(front,a)<0 ? reference.min(a) : reference.max(a))
                    - (component(face,a)<0 ? shape.min(a) : shape.max(a));
            default:
                int delta = reference.centerTwice(a)-shape.centerTwice(a);
                return Math.floorDiv(delta + (rule == Rule.CENTER_PLUS ? 1 : 0),2);
        }
    }

    /** Only attract in the direction of travel. One more nudge always leaves a snapped point. */
    public Rule nearest(int a, int start, int step, ProjectionBounds shape, ForgeDirection face) {
        Rule best = null;
        int distance = radius + 2;
        for (Rule candidate : Rule.values()) {
            if (!available(a,candidate,shape,face)) continue;
            int d = (aligned(a,candidate,shape,face)-start)*step;
            if (d > 0 && (d < distance || d == distance && best != null && candidate == rules[a])) {
                distance = d;
                best = candidate;
            }
        }
        return best;
    }
}
