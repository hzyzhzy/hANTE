package cn.zbx1425.mtrsteamloco.data;

import mtr.data.Rail;
import mtr.data.RailType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;

import java.util.Map;
import java.util.List;
import java.util.ArrayList;

public interface RailExtraSupplier {
    String getModelKey();

    void setModelKey(String key);

    boolean getRenderReversed();

    void setRenderReversed(boolean value);

    float getVerticalCurveRadius();

    void setVerticalCurveRadius(float value);

    int getHeight();

    Map<Double, Float> getRollAngleMap();

    void setRollAngleMap(Map<Double, Float> rollAngleMap);

    Map<Double, Float> getHeightOffsetMap();

    void setHeightOffsetMap(Map<Double, Float> heightOffsetMap);

    /** Displacement of this direction's raw position 0 endpoint, in world blocks. */
    Vec3 getMoveStart();
    void setMoveStart(Vec3 offset);

    /** Displacement of this direction's raw position length endpoint, in world blocks. */
    Vec3 getMoveEnd();
    void setMoveEnd(Vec3 offset);

    /** Extra interior shaping points, sorted by normalized position. */
    List<RailMoveControlPoint> getMoveControls();
    void setMoveControls(List<RailMoveControlPoint> controls);

    /** Accumulated orbit orientation of the raw-start endpoint around the fixed far end (radians). */
    Vec3 getEndpointRotationStart();
    void setEndpointRotationStart(Vec3 radians);
    Vec3 getEndpointRotationEnd();
    void setEndpointRotationEnd(Vec3 radians);

    /** Euler orientation in radians (X, Y, Z), paired with getRotationTranslation(). */
    Vec3 getRotation();
    void setRotation(Vec3 rotationRadians);

    /** World-space rigid translation paired with getRotation(): P' = R * P + T. Null means legacy midpoint rotation. */
    Vec3 getRotationTranslation();
    void setRigidTransform(Vec3 rotationRadians, Vec3 translation);

    /** Position including local deformation but before the rigid rotation/translation. */
    Vec3 getUnrotatedPositionAt(double rawValue);

    /** Unrotated displacement at a raw rail parameter, including endpoint offsets and free points. */
    Vec3 getMoveOffsetAt(double rawValue);

    /** World-space midpoint of the original MTR curve; this is the rotation pivot. */
    Vec3 getRotationPivotPoint();

    /**
     * Local-to-world vector rotation. Euler order: R = Rx(rx) * Ry(ry) * Rz(rz),
     * i.e. Z is applied first, then Y, then X.
     */
    static double[] rotateVector(double x, double y, double z, double rx, double ry, double rz) {
        final double cz = Math.cos(rz), sz = Math.sin(rz);
        final double x1 = x * cz - y * sz;
        final double y1 = x * sz + y * cz;
        final double z1 = z;
        final double cy = Math.cos(ry), sy = Math.sin(ry);
        final double x2 = x1 * cy + z1 * sy;
        final double y2 = y1;
        final double z2 = -x1 * sy + z1 * cy;
        final double cx = Math.cos(rx), sx = Math.sin(rx);
        return new double[]{x2, y2 * cx - z2 * sx, y2 * sx + z2 * cx};
    }

    Map<String, String> getCustomConfigs();

    void setCustomConfigs(Map<String, String> customConfigs);

    Map<String, ConfigResponder> getCustomResponders();

    void setCustomResponders(Map<String, ConfigResponder> customResponders);

    void setOpeningDirection(int direction);

    void setOpeningDirectionRaw(int direction);

    int getOpeningDirection();

    int getOpeningDirectionRaw();

    void setRailType(RailType railType);

    void partialCopyFrom(Rail rail);

    void setRollingOffset(float rollingOffset);

    float getRollingOffset();

    boolean isStraightOnly();

    void changePathMode(int mode);

    int getPathMode();

    default BlockPos getPosStart() { return null; }
    default BlockPos getPosEnd() { return null; }

    /** Returns an independent copy of the custom cubic/general Bezier, or null in arc mode. */
    default BezierCurve getBezier() { return null; }

    /** Installs an edited control polygon; the rail switches to Bezier path mode. */
    default void setBezier(BezierCurve curve) { }

    static float getVTheta(Rail rail, double verticalCurveRadius) {
        double H = Math.abs(((RailExtraSupplier) rail).getHeight());
        double L = rail.getLength();
        double R = verticalCurveRadius;
        return 2 * (float) Mth.atan2(Math.sqrt(H * H - 4 * R * H + L * L) - L, H - 4 * R);
    }

    static float getRollAngle(Rail rail, double value) {
        Map<Double, Float> rollAngleMap = ((RailExtraSupplier) rail).getRollAngleMap();
        boolean reversed = ((RailExtraSupplier) rail).getRenderReversed();
        float k = reversed ? -1F : 1F;

        if (reversed) {
            value = rail.getLength() - value;
        }

        if (rollAngleMap.isEmpty()) {
            return 0;
        }

        List<Double> keys = new ArrayList<>(rollAngleMap.keySet());
        keys.sort(Double::compareTo);

        if (value <= keys.get(0)) {
            return k * rollAngleMap.get(keys.get(0));
        }

        int size = keys.size();
        if (value >= keys.get(size - 1)) {
            return k * rollAngleMap.get(keys.get(size - 1));
        }

        double lastKey = keys.get(0);
        for (int i = 1; i < size; i++) {
            double currentKey = keys.get(i);
            if (lastKey <= value && value < currentKey) {
                double t = (value - lastKey) / (currentKey - lastKey);
                double cosFactor = (1 - Math.cos(t * Math.PI)) / 2.0;
                float interpolated = (float) (rollAngleMap.get(lastKey) * (1 - cosFactor)
                                            + rollAngleMap.get(currentKey) * cosFactor);
                return k * interpolated;
            }
            lastKey = currentKey;
        }
        return 0;
    }

    /**
     * Vertical rail offset in blocks at a distance along the rail. Positions use
     * the same smooth cosine interpolation as roll nodes; values outside the
     * first/last node hold that node's height.
     */
    static float getHeightOffset(Rail rail, double value) {
        Map<Double, Float> heights = ((RailExtraSupplier) rail).getHeightOffsetMap();
        if (heights == null || heights.isEmpty()) return 0.0f;
        double length = rail.getLength();
        if (((RailExtraSupplier) rail).getRenderReversed()) {
            value = length - value;
        }
        List<Double> keys = new ArrayList<>(heights.keySet());
        keys.sort(Double::compareTo);
        if (value <= keys.get(0)) return heights.get(keys.get(0));
        int size = keys.size();
        if (value >= keys.get(size - 1)) return heights.get(keys.get(size - 1));
        double lastKey = keys.get(0);
        for (int i = 1; i < size; i++) {
            double currentKey = keys.get(i);
            if (lastKey <= value && value < currentKey) {
                double t = (value - lastKey) / (currentKey - lastKey);
                double cosFactor = (1.0 - Math.cos(t * Math.PI)) / 2.0;
                return (float) (heights.get(lastKey) * (1.0 - cosFactor)
                        + heights.get(currentKey) * cosFactor);
            }
            lastKey = currentKey;
        }
        return 0.0f;
    }
}
