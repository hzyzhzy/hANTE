package cn.zbx1425.mtrsteamloco.render.rail;

import cn.zbx1425.mtrsteamloco.data.RailModelRegistry;
import cn.zbx1425.sowcer.batch.BatchManager;
import cn.zbx1425.sowcer.batch.ShaderProp;
import cn.zbx1425.sowcer.math.Matrix4f;
import mtr.data.Rail;
import mtr.data.RailAngle;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import cn.zbx1425.mtrsteamloco.render.scripting.util.DynamicModelHolder;
import cn.zbx1425.sowcerext.reuse.DrawScheduler;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.Closeable;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;

public abstract class RailChunkBase implements Closeable {
    public Long chunkId;
    public AABB boundingBox;
    public HashMap<BakedRail, ArrayList<Matrix4f>> containingRails = new HashMap<>();

    public final String modelKey;

    protected float modelYMin;
    protected float modelYMax;

    public boolean isDirty = false;
    public boolean bufferBuilt = false;
    public double cameraDistManhattanXZ = 0;

    public RailChunkBase(long chunkId, String modelKey) {
        this.chunkId = chunkId;
        this.modelKey = modelKey;
        long boundary = RailModelRegistry.getProperty(modelKey).getBoundingBox();
        modelYMin = Float.intBitsToFloat((int)(boundary >> 32));
        modelYMax = Float.intBitsToFloat((int)(boundary & 0xFFFFFFFFL));
        setBoundingBox(0, 0);
    }

    protected void setBoundingBox(float yMin, float yMax) {
        int posXMin = (int)(chunkId >> 32) << (4 + BakedRail.POS_SHIFT);
        int posZMin = (int)(chunkId & 0xFFFFFFFFL) << (4 + BakedRail.POS_SHIFT);
        int span = 1 << (4 + BakedRail.POS_SHIFT);

        double margin = 8.0;
        boundingBox = new AABB(posXMin - margin, yMin + modelYMin - 1 - margin, posZMin - margin,
                posXMin + span + margin, yMax + modelYMax + 1 + margin, posZMin + span + margin);
    }

    public boolean isEven() {
        return ((int)(chunkId >> 32) + (int)(chunkId & 0xFFFFFFFFL)) % 2 == 0;
    }

    public ChunkPos getChunkPos() {
        return new ChunkPos((int)(chunkId >> 32) << BakedRail.POS_SHIFT, (int)(chunkId & 0xFFFFFFFFL) << BakedRail.POS_SHIFT);
    }

    public boolean containsYSection(int yMin, int yMax) {
        return (yMin << 4) < boundingBox.minY || (yMax << 4) > boundingBox.maxY;
    }

    public double getCameraDistManhattanXZ(Vec3 cameraPos) {
        cameraDistManhattanXZ = Math.abs(cameraPos.x - (boundingBox.minX + boundingBox.maxX) / 2)
                + Math.abs(cameraPos.z - (boundingBox.minZ + boundingBox.maxZ) / 2);
        return cameraDistManhattanXZ;
    }

    public void addRail(BakedRail rail) {
        containingRails.put(rail, rail.coveredChunks.get(chunkId));
        isDirty = true;
    }

    public void removeRail(BakedRail rail) {
        containingRails.remove(rail);
        isDirty = true;
    }

    public void rebuildBuffer(Level world) {
        isDirty = false;
        bufferBuilt = true;
    }

    public Vec3 getChunkOrigin() {
        int posXMin = (int)(chunkId >> 32) << (4 + BakedRail.POS_SHIFT);
        int posZMin = (int)(chunkId & 0xFFFFFFFFL) << (4 + BakedRail.POS_SHIFT);
        return new Vec3(posXMin, 0, posZMin);
    }

    public static Matrix4f cameraRelativeMatrix(Matrix4f viewMatrix, double relX, double relY, double relZ) {
        float[] vals = new float[16];
        FloatBuffer buf = FloatBuffer.wrap(vals);
        viewMatrix.store(buf);

        double tx = vals[0] * relX + vals[4] * relY + vals[8]  * relZ;
        double ty = vals[1] * relX + vals[5] * relY + vals[9]  * relZ;
        double tz = vals[2] * relX + vals[6] * relY + vals[10] * relZ;
        vals[12] = (float) tx;
        vals[13] = (float) ty;
        vals[14] = (float) tz;
        buf.position(0);
        Matrix4f result = viewMatrix.copy();
        result.load(buf);
        return result;
    }

    public static boolean isCameraBakedIn(Matrix4f viewMatrix, Vec3 cameraPos) {
        float[] vals = new float[16];
        FloatBuffer buf = FloatBuffer.wrap(vals);
        viewMatrix.store(buf);
        double ex = -(vals[0] * cameraPos.x + vals[4] * cameraPos.y + vals[8]  * cameraPos.z);
        double ey = -(vals[1] * cameraPos.x + vals[5] * cameraPos.y + vals[9]  * cameraPos.z);
        double ez = -(vals[2] * cameraPos.x + vals[6] * cameraPos.y + vals[10] * cameraPos.z);

        final double tolerance = 16.0;
        return Math.abs(vals[12] - ex) < tolerance
                && Math.abs(vals[13] - ey) < tolerance
                && Math.abs(vals[14] - ez) < tolerance;
    }

    public static void setCameraRelativeTranslation(Matrix4f liveMatrix, double relX, double relY, double relZ) {
        float[] vals = new float[16];
        FloatBuffer buf = FloatBuffer.wrap(vals);
        liveMatrix.store(buf);
        vals[12] = (float)(vals[0] * relX + vals[4] * relY + vals[8]  * relZ);
        vals[13] = (float)(vals[1] * relX + vals[5] * relY + vals[9]  * relZ);
        vals[14] = (float)(vals[2] * relX + vals[6] * relY + vals[10] * relZ);
        buf.position(0);
        liveMatrix.load(buf);
    }

    /**
     * Post-translates an existing pose by a world-space delta whose components are kept
     * in double until the rotation has been applied. Unlike setCameraRelativeTranslation,
     * any translation already present in the pose (for example a camera-roll pivot) is kept.
     */
    public static void addCameraRelativeTranslation(Matrix4f liveMatrix, double relX, double relY, double relZ) {
        float[] vals = new float[16];
        FloatBuffer buf = FloatBuffer.wrap(vals);
        liveMatrix.store(buf);
        vals[12] += (float)(vals[0] * relX + vals[4] * relY + vals[8]  * relZ);
        vals[13] += (float)(vals[1] * relX + vals[5] * relY + vals[9]  * relZ);
        vals[14] += (float)(vals[2] * relX + vals[6] * relY + vals[10] * relZ);
        buf.position(0);
        liveMatrix.load(buf);
    }

    public static Matrix4f chunkViewMatrix(Matrix4f viewMatrix, Vec3 chunkOrigin, Vec3 cameraPos) {
        boolean shadow = false;
        try {
            shadow = cn.zbx1425.mtrsteamloco.render.ShadersModHandler.isRenderingShadowPass();
        } catch (Throwable ignored) {
        }
        if (shadow) {
            Matrix4f m = viewMatrix.copy();
            m.translate((float) chunkOrigin.x, (float) chunkOrigin.y, (float) chunkOrigin.z);
            return m;
        }
        return cameraRelativeMatrix(viewMatrix,
                chunkOrigin.x - cameraPos.x, chunkOrigin.y - cameraPos.y, chunkOrigin.z - cameraPos.z);
    }

    public static Matrix4f withoutTranslation(Matrix4f matrix) {
        float[] vals = new float[16];
        FloatBuffer buf = FloatBuffer.wrap(vals);
        matrix.store(buf);
        vals[12] = 0; vals[13] = 0; vals[14] = 0;
        buf.position(0);
        Matrix4f result = matrix.copy();
        result.load(buf);
        return result;
    }

    public abstract void enqueue(BatchManager batchManager, ShaderProp shaderProp);

    @Override
    public void close() {
    }
}
