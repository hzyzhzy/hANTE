package cn.zbx1425.mtrsteamloco.render.rail;

import mtr.data.Rail;
import net.minecraft.world.phys.Vec3;

/**
 * Arc-length parameterization of a reshaped rail. The MTR rail parameter stays
 * the original [0, originalLength] value, while the move tool changes the
 * physical spacing of points along that parameter. Repeated rail pieces must be
 * laid out by physical distance so they neither stretch nor bunch up.
 */
public final class RailArcPath {
    private final Rail rail;
    private final double baseLength;
    private final double[] cumulativeArc;
    private final double totalLength;

    public RailArcPath(Rail rail) {
        this.rail = rail;
        this.baseLength = rail.getLength();
        int sampleCount = Math.max(128, Math.min(4096, (int) Math.ceil(Math.max(1.0, baseLength) * 16.0)));
        cumulativeArc = new double[sampleCount + 1];
        Vec3 previous = rail.getPosition(0.0);
        for (int i = 1; i <= sampleCount; i++) {
            Vec3 current = rail.getPosition(baseLength * i / sampleCount);
            double step = current.distanceTo(previous);
            cumulativeArc[i] = cumulativeArc[i - 1] + (Double.isFinite(step) ? step : 0.0);
            previous = current;
        }
        totalLength = cumulativeArc[sampleCount];
    }

    public double getLength() {
        return totalLength;
    }

    /** Map physical distance from the raw-start end back to MTR's raw parameter. */
    public double rawAtArc(double arc) {
        if (totalLength <= 1.0E-12) return 0.0;
        if (arc <= 0.0) return 0.0;
        if (arc >= totalLength) return baseLength;
        int low = 0, high = cumulativeArc.length - 1;
        while (low + 1 < high) {
            int mid = (low + high) >>> 1;
            if (cumulativeArc[mid] <= arc) low = mid;
            else high = mid;
        }
        double span = cumulativeArc[high] - cumulativeArc[low];
        double fraction = span > 1.0E-12 ? (arc - cumulativeArc[low]) / span : 0.0;
        return baseLength * (low + fraction) / (cumulativeArc.length - 1);
    }

    public Vec3 positionAtArc(double arc) {
        return rail.getPosition(rawAtArc(arc));
    }
}
