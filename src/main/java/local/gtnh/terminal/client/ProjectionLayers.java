package local.gtnh.terminal.client;

import local.gtnh.terminal.ProjectionBounds;
import net.minecraft.util.ChunkCoordinates;

/** A client-only viewing window. All layer numbers in the UI are one-based. */
final class ProjectionLayers {
    enum Mode { FULL, SINGLE, NEGATIVE, POSITIVE, RANGE }

    private ProjectionBounds bounds;
    private Mode mode = Mode.FULL;
    private int axis = 1;
    // Keep proportions even through a turn onto a shorter axis and back.
    private double low, high = 1;
    private boolean editingEnd;

    ProjectionLayers() {}

    ProjectionLayers(ProjectionLayers other) {
        bounds = other.bounds;
        mode = other.mode;
        axis = other.axis;
        low = other.low;
        high = other.high;
        editingEnd = other.editingEnd;
    }

    void orient(ProjectionBounds next) {
        boolean first = bounds == null;
        bounds = next;
        if (first) low = fraction(controller());
    }

    ProjectionBounds bounds() { return bounds; }
    int axis() { return axis; }
    Mode mode() { return mode; }
    boolean full() { return mode == Mode.FULL; }
    boolean range() { return mode == Mode.RANGE; }
    boolean end() { return range() && editingEnd; }
    int total() { return bounds.size(axis); }
    int controller() { return 1 - bounds.min(axis); }
    int start() { return 1 + (int)Math.round(low * (total()-1)); }
    int finish() { return 1 + (int)Math.round(high * (total()-1)); }
    int current() { return end() ? finish() : start(); }
    int relative(int layer) { return bounds.min(axis) + layer - 1; }
    int first() { return full() || mode == Mode.NEGATIVE ? bounds.min(axis) : relative(start()); }
    int last() {
        if (full() || mode == Mode.POSITIVE) return bounds.max(axis);
        return relative(range() ? finish() : start());
    }

    boolean includes(ChunkCoordinates point) {
        int n = ProjectionBounds.component(point,axis);
        return first() <= n && n <= last();
    }

    void axis(int next) {
        if (axis == next) return;
        axis = next;
        if (full()) low = fraction(controller());
    }

    void mode(Mode next) {
        if (mode == next) return;
        if (end()) low = high;
        editingEnd = next == Mode.RANGE;
        high = 1;
        mode = next;
    }

    void editEnd(boolean value) { editingEnd = range() && value; }

    private double fraction(int layer) {
        return total() <= 1 ? 0 : (double)(layer-1)/(total()-1);
    }

    void set(int layer) {
        if (full()) mode(Mode.SINGLE);
        double value = fraction(Math.min(total(),Math.max(1,layer)));
        if (end()) high = Math.max(low,value);
        else low = Math.min(high,value);
    }

    void step(int delta) { set(current()+delta); }

    String modeLabel(Mode value) {
        String key;
        switch (value) {
            case SINGLE: key = "layerSingle"; break;
            case NEGATIVE: key = "layerLow" + axis; break;
            case POSITIVE: key = "layerHigh" + axis; break;
            case RANGE: key = "layerRange"; break;
            default: key = "layerFull";
        }
        return WorldProjection.tr(key);
    }

    String hud(int origin) {
        String label = (range() ? start() + "–" + finish() : Integer.toString(current())) + "/" + total();
        return "XYZ".charAt(axis) + " " + modeLabel(mode) + "  " + label + "  ·  " + coordinates(origin);
    }

    String coordinates(int origin) {
        return "XYZ".charAt(axis) + " = " + (origin + relative(start()))
            + (range() ? " … " + (origin + relative(finish())) : "");
    }
}
