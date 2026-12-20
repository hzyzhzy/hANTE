package cn.zbx1425.mtrsteamloco.data;

import net.minecraft.client.Minecraft;
import cn.zbx1425.sowcer.math.PoseStackUtil;
import cn.zbx1425.sowcer.math.Vector3f;
import cn.zbx1425.sowcer.math.Matrix4f;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.vertex.PoseStack;
import cn.zbx1425.mtrsteamloco.ClientConfig;
#if MC_VERSION >= "11903"
import org.joml.Quaternionf;
import org.joml.AxisAngle4d;
#else
import com.mojang.math.Quaternion;
#endif

public class Rolling {
    private static Rotation rotation = Rotation.IDENTITY;

    private static long lastRotationNanos = 0L;

    private static final long ROTATION_TIMEOUT_NANOS = 1_000_000_000L;

    private static final long RIDING_TIMEOUT_NANOS = 8_000_000_000L;

    private static final boolean DEBUG = !System.getProperty("ante.rollDebug", "true").equalsIgnoreCase("false");

    private static boolean lastRidingLogged = false;

    private static boolean loggedFirst = false;

    private static boolean riding = false;

    private static float smoothRoll = 0.0f;
    private static long lastRollSmoothNanos = 0L;

    private static final float ROLL_TAU = 0.15f;

    public static float diagSetupCamX, diagSetupCamY, diagSetupCamZ;
    public static long diagSetupNanos = 0L;

    private static double smoothCarX, smoothCarY, smoothCarZ;
    private static boolean hasSmoothCar = false;

    private static final float CAR_POS_TAU = 0.10f;

    public static void setRotation(Rotation newRotation) {
        if (!loggedFirst) {
            loggedFirst = true;
            cn.zbx1425.mtrsteamloco.Main.LOGGER.info(String.format(
                    "[ANTE-Roll] 首次收到车厢姿态：roll=%.2f yaw=%.2f pitch=%.2f reversed=%s carPos=(%.1f, %.1f, %.1f)",
                    newRotation.roll, newRotation.yaw, newRotation.pitch, newRotation.reversed,
                    newRotation.posX, newRotation.posY, newRotation.posZ));
        }

        final long nowNanos = System.nanoTime();
        final float smoothDt = lastRollSmoothNanos == 0L ? 0.016f
                : Math.min(0.1f, (nowNanos - lastRollSmoothNanos) / 1.0e9f);
        lastRollSmoothNanos = nowNanos;
        final float aRoll = 1.0f - (float) Math.exp(-smoothDt / ROLL_TAU);
        smoothRoll += aRoll * (newRotation.roll - smoothRoll);

        if (!hasSmoothCar) {
            smoothCarX = newRotation.posX;
            smoothCarY = newRotation.posY;
            smoothCarZ = newRotation.posZ;
            hasSmoothCar = true;
        } else {
            final double aCar = 1.0 - Math.exp(-smoothDt / CAR_POS_TAU);
            smoothCarX += aCar * (newRotation.posX - smoothCarX);
            smoothCarY += aCar * (newRotation.posY - smoothCarY);
            smoothCarZ += aCar * (newRotation.posZ - smoothCarZ);
        }

        rotation = smoothRoll == newRotation.roll ? newRotation
                : new Rotation(newRotation.posX, newRotation.posY, newRotation.posZ,
                        newRotation.yaw, newRotation.pitch, smoothRoll, newRotation.reversed);
        riding = true;
        lastRotationNanos = nowNanos;
    }

    public static void update() {
        final long nowNanos = System.nanoTime();
        final long sinceLast = nowNanos - lastRotationNanos;
        if (sinceLast > ROTATION_TIMEOUT_NANOS) {
            if (riding) {
                final float dt = lastRollSmoothNanos == 0L ? 0.016f
                        : Math.min(0.1f, (nowNanos - lastRollSmoothNanos) / 1.0e9f);
                lastRollSmoothNanos = nowNanos;
                smoothRoll *= (float) Math.exp(-dt / ROLL_TAU);
                if (Math.abs(smoothRoll) < 1.0e-4f) {
                    smoothRoll = 0.0f;
                    lastRollSmoothNanos = 0L;

                    if (sinceLast > RIDING_TIMEOUT_NANOS) {
                        rotation = Rotation.IDENTITY;
                        riding = false;
                    } else {
                        rotation = new Rotation(rotation.posX, rotation.posY, rotation.posZ,
                                rotation.yaw, rotation.pitch, 0.0f, rotation.reversed);
                    }
                } else {
                    rotation = new Rotation(rotation.posX, rotation.posY, rotation.posZ,
                            rotation.yaw, rotation.pitch, smoothRoll, rotation.reversed);
                }
            } else {
                rotation = Rotation.IDENTITY;
            }
        }

        if (DEBUG && riding != lastRidingLogged) {
            lastRidingLogged = riding;
            cn.zbx1425.mtrsteamloco.Main.LOGGER.info(String.format(
                    "[ANTE-Roll] 乘座状态变化：riding=%s roll=%.3f yaw=%.1f pitch=%.1f carPos=(%.1f, %.1f, %.1f)",
                    riding, rotation.roll, rotation.yaw, rotation.pitch,
                    rotation.posX, rotation.posY, rotation.posZ));
        }
    }

    private static long lastRollDiagNanos = 0L;
    private static long lastHandleDiagNanos = 0L;

    private static final long DIAG_INTERVAL_NANOS = 500_000_000L;

    public static final boolean DIAG_ENABLED = System.getProperty("ante.rollDiag", "false").equalsIgnoreCase("true");

    public static boolean tickRollDiag() {
        if (!DIAG_ENABLED) return false;
        final long now = System.nanoTime();
        if (now - lastRollDiagNanos < DIAG_INTERVAL_NANOS) return false;
        lastRollDiagNanos = now;
        return true;
    }

    public static boolean tickHandleDiag() {
        if (!DIAG_ENABLED) return false;
        final long now = System.nanoTime();
        if (now - lastHandleDiagNanos < DIAG_INTERVAL_NANOS) return false;
        lastHandleDiagNanos = now;
        return true;
    }

    private static long lastCamDiagNanos = 0L;

    public static boolean tickCamDiag() {
        if (!DIAG_ENABLED) return false;
        final long now = System.nanoTime();
        if (now - lastCamDiagNanos < DIAG_INTERVAL_NANOS) return false;
        lastCamDiagNanos = now;
        return true;
    }

    private static final java.util.Map<String, Long> DIAG_LAST = new java.util.HashMap<>();

    public static boolean tickDiag(String key) {
        if (!DIAG_ENABLED) return false;
        final long now = System.nanoTime();
        final Long last = DIAG_LAST.get(key);
        if (last != null && now - last < DIAG_INTERVAL_NANOS) return false;
        DIAG_LAST.put(key, now);
        return true;
    }

    public static boolean isRiding() {
        return riding;
    }

    public static double getRidingCarPosX() {
        return rotation.posX;
    }

    public static double getRidingCarPosY() {
        return rotation.posY;
    }

    public static double getRidingCarPosZ() {
        return rotation.posZ;
    }

    public static float getRidingCarYaw() {
        return rotation.yaw;
    }

    public static float getRidingCarRoll() {
        return rotation.roll;
    }

    public static void applyRolling(PoseStack poseStack) {
        if (!ClientConfig.enableRolling) return;
        if (rotation.isIdentity()) return;
        if (smoothRoll == 0.0f && rotation.roll == 0.0f) return;

        final Vec3 camPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        final float px = (float) (smoothCarX - camPos.x);
        final float py = (float) ((smoothCarY - 1.0) - camPos.y);
        final float pz = (float) (smoothCarZ - camPos.z);

        poseStack.translate(px, py, pz);
        poseStack.mulPose(getRollQuaternion(true));
        poseStack.translate(-px, -py, -pz);
    }

    public static Vec3 applyRolling(Vec3 pos, float eyeHeight) {
        if (!ClientConfig.enableRolling) return pos;
        if (rotation.isIdentity()) return pos;

        final Rotation rot = rotation;

        if (rot.roll == 0.0f) return pos;

        final double dx = pos.x - smoothCarX;
        final double dy = pos.y - (smoothCarY - 1.0);
        final double dz = pos.z - smoothCarZ;

        final Matrix4f mat = new Matrix4f();
        mat.rotateY(-rot.yaw);

        mat.rotateZ(rot.reversed ? -rot.roll : rot.roll);
        mat.rotateY(rot.yaw);

        final Vector3f relative = mat.transform(new Vector3f((float) dx, (float) dy, (float) dz));
        final double deltaX = relative.x() - dx;
        final double deltaZ = relative.z() - dz;

        return new Vec3(pos.x + deltaX, pos.y, pos.z + deltaZ);
    }

#if MC_VERSION >= "11903"
    public static Quaternionf getRollQuaternion() {
        return getRollQuaternion(false);
    }

    public static Quaternionf getRollQuaternion(boolean reversed) {
        if (rotation.isIdentity()) return new Quaternionf();

        Rotation rot = rotation;

        Matrix4f mat = new Matrix4f();
        mat.rotateX(rot.pitch);
        mat.rotateY(rot.yaw);
        Vector3f fp = mat.transform(new Vector3f(0, 0, 1));
        Quaternionf q = new Quaternionf(new AxisAngle4d(reversed != rot.reversed ? rot.roll : -rot.roll, fp.x(), fp.y(), fp.z()));

        return q;
    }
#else

    public static Quaternion getRollQuaternion() {
        return getRollQuaternion(false);
    }

    public static Quaternion getRollQuaternion(boolean reversed) {
        if (rotation.isIdentity()) return Quaternion.ONE.copy();
        Rotation rot = rotation;

        Matrix4f mat = new Matrix4f();
        mat.rotateX(rot.pitch);
        mat.rotateY(rot.yaw);
        Vector3f fp = mat.transform(new Vector3f(0, 0, 1));
        Quaternion q = new Quaternion(fp.asMoj(), reversed != rot.reversed ? rot.roll : -rot.roll, false);

        return q;
    }
#endif

    public static class Rotation {
        public final double posX, posY, posZ;
        public final float yaw;
        public final float pitch;
        public final float roll;
        public final boolean reversed;

        public static final Rotation IDENTITY = new Rotation(0, 0, 0, 0, 0, 0, false);

        public Rotation(double x, double y, double z, float yaw, float pitch, float roll, boolean reversed) {
            this.posX = x;
            this.posY = y;
            this.posZ = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.roll = roll;
            this.reversed = reversed;
        }

        public boolean isIdentity() {
            return yaw == 0 && pitch == 0 && roll == 0;
        }

        public Rotation copy() {
            return new Rotation(posX, posY, posZ, yaw, pitch, roll, reversed);
        }
    }
}
