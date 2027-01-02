package cn.zbx1425.mtrsteamloco.data;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.sowcer.math.Matrix4f;
import cn.zbx1425.sowcer.math.PoseStackUtil;
import cn.zbx1425.sowcer.math.Vector3f;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.Vec3;
#if MC_VERSION >= "11903"
import org.joml.Quaternionf;
#endif

/**
 * DEV-1307 riding orientation/camera core, with hANTE's optional hunting tilt
 * layered onto orientation only. Physical placement is owned by the rider
 * mixin, matching DEV-1307: RY(yaw) * RX(-effectivePitch) * RZ(stockRoll).
 */
public class Rolling {
    private static Rotation rotation = Rotation.IDENTITY;
    private static Rotation tempRotation = null;
#if MC_VERSION >= "11903"
    private static final Quaternionf SCRATCH_ORIENTATION = new Quaternionf();
    private static final org.joml.Matrix4f SCRATCH_EYE = new org.joml.Matrix4f();
    private static final org.joml.Vector3f SCRATCH_VECTOR = new org.joml.Vector3f();
#endif

    public static void setRotation(Rotation value) {
        tempRotation = value;
    }

    public static void update() {
        if (tempRotation != null) {
            rotation = tempRotation;
            tempRotation = null;
        } else {
            rotation = Rotation.IDENTITY;
        }
    }

    public static void applyRolling(PoseStack poseStack) {
        if ((!ClientConfig.enableRolling || rotation.isIdentity()) && !huntingActive()) return;
#if MC_VERSION >= "11903"
        poseStack.mulPose(getRollQuaternion(true));
#else
        poseStack.mulPose(getRollQuaternion(true));
#endif
    }

    /** Legacy Vector3f entry point retained for binary/source compatibility. */
    public static Vector3f applyRolling(Vector3f pos, float eyeHeight) {
        if (rotation.isIdentity()) return pos;
        Rotation rot = rotation;
        Matrix4f mat = new Matrix4f();
        mat.rotateY(rot.yaw);
        mat.rotateX(-rot.pitch);
        mat.rotateZ(rot.reversed ? rot.roll : -rot.roll);
        pos = pos.copy();
        pos.add(0F, -eyeHeight, 0F);
        pos.add(mat.transform(new Vector3f(0F, eyeHeight, 0F)));
        return pos;
    }

    /**
     * DEV-1307 keeps the camera in the rolled carriage by rotating the eye arm
     * with RY(yaw)*RX(-pitch)*RZ(roll), regardless of enableRolling. That
     * switch only controls whether roll is composed into view orientation.
     * Double-precision world coordinates are retained while the arm itself is
     * computed with reusable scratch objects.
     */
    public static Vec3 applyRolling(Vec3 pos, float eyeHeight) {
#if MC_VERSION >= "11903"
        Rotation rot = rotation;
        if (rot.isIdentity()) return pos;
        final org.joml.Matrix4f mat = SCRATCH_EYE.identity()
                .rotateY(rot.yaw).rotateX(-rot.pitch)
                .rotateZ(rot.reversed ? rot.roll : -rot.roll);
        final org.joml.Vector3f arm = mat.transformPosition(SCRATCH_VECTOR.set(0F, eyeHeight, 0F));
        final double cosYaw = Math.cos(rot.yaw), sinYaw = Math.sin(rot.yaw);
        final double offsetX = cosYaw * rot.cameraLateral - sinYaw * rot.cameraLongitudinal;
        final double offsetZ = sinYaw * rot.cameraLateral + cosYaw * rot.cameraLongitudinal;
        return new Vec3(pos.x + offsetX + arm.x, pos.y + rot.cameraVertical - eyeHeight + arm.y,
                pos.z + offsetZ + arm.z);
#else
        return pos;
#endif
    }

#if MC_VERSION >= "11903"
    public static Quaternionf getRollQuaternion() {
        return getRollQuaternion(false);
    }

    public static Quaternionf getRollQuaternion(boolean reversed) {
        final Quaternionf q = SCRATCH_ORIENTATION.identity();
        if (rotation.isIdentity() && !huntingActive()) return q;
        final Rotation rot = rotation;
        final float roll = reversed != rot.reversed ? rot.roll : -rot.roll;
        final float pitch = reversed ? rot.pitch : -rot.pitch;
        q.rotateY(rot.yaw).rotateX(pitch);
        if (ClientConfig.enableRolling) q.rotateZ(roll);
        q.rotateY(-rot.yaw);
        if (huntingActive()) {
            q.rotateY(rot.huntYaw).rotateX(rot.huntPitch).rotateZ(rot.huntRoll);
        }
        return q;
    }

    private static boolean huntingActive() {
        return ClientConfig.enableHuntingCamera && rotation != null && rotation.hasHunting();
    }
#else
    public static com.mojang.math.Quaternion getRollQuaternion() {
        return getRollQuaternion(false);
    }

    public static com.mojang.math.Quaternion getRollQuaternion(boolean reversed) {
        if (rotation.isIdentity()) return com.mojang.math.Quaternion.ONE.copy();
        final Rotation rot = rotation;
        final com.mojang.math.Quaternion q = new com.mojang.math.Quaternion(0F, 0F, 0F, 1F);
        q.mul(com.mojang.math.Quaternion.fromXYZW(0F, (float) Math.sin(rot.yaw / 2), 0F, (float) Math.cos(rot.yaw / 2)));
        return q;
    }
#endif

    public static class Rotation {
        public final Vector3f pos;
        public final float yaw;
        public final float pitch;
        public final float roll;
        public final boolean reversed;
        public final float huntYaw, huntPitch, huntRoll;
        public final float cameraLateral, cameraVertical, cameraLongitudinal;
        public static final Rotation IDENTITY = new Rotation(0, 0, 0, 0F, 0F, 0F, false);

        public Rotation(double x, double y, double z, float yaw, float pitch, float roll, boolean reversed) {
            this(x, y, z, yaw, pitch, roll, reversed, 0F, 0F, 0F, 0F, 0F, 0F);
        }

        public Rotation(double x, double y, double z, float yaw, float pitch, float roll, boolean reversed,
                        float huntYaw, float huntPitch, float huntRoll) {
            this(x, y, z, yaw, pitch, roll, reversed, huntYaw, huntPitch, huntRoll, 0F, 0F, 0F);
        }

        public Rotation(double x, double y, double z, float yaw, float pitch, float roll, boolean reversed,
                        float huntYaw, float huntPitch, float huntRoll,
                        float cameraLateral, float cameraVertical, float cameraLongitudinal) {
            this.pos = new Vector3f(x, y, z);
            this.yaw = yaw; this.pitch = pitch; this.roll = roll; this.reversed = reversed;
            this.huntYaw = huntYaw; this.huntPitch = huntPitch; this.huntRoll = huntRoll;
            this.cameraLateral = cameraLateral;
            this.cameraVertical = cameraVertical;
            this.cameraLongitudinal = cameraLongitudinal;
        }

        public boolean hasHunting() {
            return huntYaw != 0 || huntPitch != 0 || huntRoll != 0;
        }

        public boolean isIdentity() {
            return yaw == 0 && pitch == 0 && roll == 0;
        }

        public Rotation copy() {
            return new Rotation(pos.x(), pos.y(), pos.z(), yaw, pitch, roll, reversed,
                    huntYaw, huntPitch, huntRoll, cameraLateral, cameraVertical, cameraLongitudinal);
        }
    }
}
