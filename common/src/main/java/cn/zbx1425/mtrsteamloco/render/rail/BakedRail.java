package cn.zbx1425.mtrsteamloco.render.rail;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.data.RailExtraSupplier;
import cn.zbx1425.mtrsteamloco.data.RailModelRegistry;
import cn.zbx1425.sowcer.math.Matrix4f;
import cn.zbx1425.sowcer.util.AttrUtil;
import net.minecraft.world.phys.Vec3;
import mtr.data.Rail;
import cn.zbx1425.mtrsteamloco.data.RailModelProperties;
import net.minecraft.util.Mth;
import java.util.ArrayList;
import java.util.HashMap;
import cn.zbx1425.mtrsteamloco.render.scripting.rail.RailScriptContext;

public class BakedRail {
    public HashMap<Long, ArrayList<Matrix4f>> coveredChunks = new HashMap<>();
    public final Rail rail;

    public static final int POS_SHIFT = 1;

    private static final double ACCEPT_THRESHOLD = 1.0E-2;
    private static final double HALF_ACCEPT_THRESHOLD = ACCEPT_THRESHOLD / 2;

    public String modelKey;
    public int color;
    public RailScriptContext scriptContext;
    /** Non-null only for rails whose alignment was reshaped by the move tool. */
    public final RailArcPath movedPath;

    public BakedRail(Rail rail) {
        this.rail = rail;
        RailExtraSupplier supplier = (RailExtraSupplier) rail;
        Vec3 moveStart = supplier.getMoveStart(), moveEnd = supplier.getMoveEnd();
        final boolean moved = moveStart.x != 0 || moveStart.y != 0 || moveStart.z != 0
                || moveEnd.x != 0 || moveEnd.y != 0 || moveEnd.z != 0
                || !supplier.getMoveControls().isEmpty();
        movedPath = moved ? new RailArcPath(rail) : null;
        modelKey = RailRenderDispatcher.getModelKeyForRender(rail);
        RailModelProperties prop = getProperties();
        color = AttrUtil.argbToBgr(rail.railType.color | 0xFF000000);

        if (prop.script != null) {
            scriptContext = new RailScriptContext(rail);
        }

        if (!modelKey.equals("null") && prop.repeatInterval > 0) {
            final boolean reverse = supplier.getRenderReversed();
            final float interval = prop.repeatInterval;
            final float yOffset = prop.yOffset;
            if (movedPath != null && movedPath.getLength() > 1.0E-7) {
                // Re-tile along the real reshaped curve: extending the end
                // increases the number of sleepers instead of stretching the
                // existing pieces. Bending likewise places every piece by
                // actual arc distance and orients it along the local tangent.
                final double totalLength = movedPath.getLength();
                final int pieceCount = Math.max(1, (int) Math.round(totalLength / interval));
                final double segmentLength = totalLength / pieceCount;
                for (int piece = 0; piece < pieceCount; piece++) {
                    final double fromArc = piece * segmentLength;
                    final double toArc = fromArc + segmentLength;
                    final double midArc = (fromArc + toArc) * 0.5;
                    final Vec3 pre = movedPath.positionAtArc(fromArc);
                    final Vec3 thi = movedPath.positionAtArc(toArc);
                    final Vec3 mid = movedPath.positionAtArc(midArc);
                    final double rawMid = movedPath.rawAtArc(midArc);
                    final float roll = RailExtraSupplier.getRollAngle(rail, rawMid);
                    final Vec3 bakePos;
                    if (ClientConfig.precisionFix) {
                        Vec3 chunkOrigin = new Vec3((int) mid.x & ~31, 0, (int) mid.z & ~31);
                        bakePos = mid.subtract(chunkOrigin);
                    } else {
                        bakePos = mid;
                    }
                    coveredChunks
                            .computeIfAbsent(chunkIdFromWorldPos((int) mid.x, (int) mid.z), ignored -> new ArrayList<>())
                            .add(getLookAtMat(bakePos, pre, thi, roll, yOffset, reverse, interval));
                }
                return;
            }
            final double length = rail.getLength() - ACCEPT_THRESHOLD;
            if (length > 0 && Double.isFinite(length)) {
                final double segmentLength = length / Math.max(1, Math.round(length / interval));
                Vec3 pre = rail.getPosition(HALF_ACCEPT_THRESHOLD);
                for (double i = segmentLength; i <= length + ACCEPT_THRESHOLD; i += segmentLength) {
                    Vec3 thi = rail.getPosition(i);
                    Vec3 mid = pre.add(thi).scale(0.5F);
                    float roll = RailExtraSupplier.getRollAngle(rail, i - interval / 2);
                    final Vec3 bakePos;
                    if (ClientConfig.precisionFix) {
                        Vec3 chunkOrigin = new Vec3((int) mid.x & ~31, 0, (int) mid.z & ~31);
                        bakePos = mid.subtract(chunkOrigin);
                    } else {
                        bakePos = mid;
                    }
                    coveredChunks
                        .computeIfAbsent(chunkIdFromWorldPos((int) mid.x, (int) mid.z), ignored -> new ArrayList<>())
                        .add(getLookAtMat(bakePos, pre, thi, roll, yOffset, reverse, interval));
                    pre = thi;
                }
            }
        }
    }

    public void dispose() {
        if (scriptContext != null) {
            scriptContext.dispose();
        }
    }

    public RailModelProperties getProperties() {
        return RailModelRegistry.getProperty(modelKey);
    }

    public static long chunkIdFromWorldPos(int bpX, int bpZ) {
        return ((long)(bpX >> (4 + POS_SHIFT)) << 32) | ((long)(bpZ >> (4 + POS_SHIFT)) & 0xFFFFFFFFL);
    }

    public static long chunkIdFromSectPos(int spX, int spZ) {
        return ((long)(spX >> POS_SHIFT) << 32) | ((long)(spZ >> POS_SHIFT) & 0xFFFFFFFFL);
    }

    public static Matrix4f getLookAtMat(Vec3 pos, Vec3 last, Vec3 next, float roll, float yOffset, boolean reverse, float interval) {
        Matrix4f result = getLookAtMat(pos, last, next, roll, yOffset, reverse);
        float len = (float) last.distanceTo(next);
        if (interval > 0) result.scale(1, 1, len / interval);
        return result;
    }

    public static Matrix4f getLookAtMat(Vec3 pos, Vec3 last, Vec3 next, float roll, float yOffset, boolean reverse) {
        Matrix4f matrix4f = new Matrix4f();
        matrix4f.translate((float) pos.x, (float) pos.y, (float) pos.z);

        if (reverse) {
            Vec3 temp = last;
            last = next;
            next = temp;
        }

        final float yaw = (float) Mth.atan2(next.x - last.x, next.z - last.z);
        final float pitch = (float) Mth.atan2(next.y - last.y, (float) Math.sqrt((next.x - last.x) * (next.x - last.x) + (next.z - last.z) * (next.z - last.z)));

        matrix4f.rotateY(yaw);
        matrix4f.rotateX(-pitch);
        matrix4f.translate(0, yOffset, 0);
        matrix4f.rotateZ(reverse ? -roll : roll);

        return matrix4f;
    }
}
