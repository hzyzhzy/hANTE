package cn.zbx1425.mtrsteamloco.util;

import net.minecraft.world.phys.Vec3;

public final class PositionRotation {
    private final Vec3 position;
    private final float yaw;
    private final float pitch;
    private final float roll;

    public PositionRotation(Vec3 position, float yaw, float pitch) {
        this(position, yaw, pitch, 0.0f);
    }

    public PositionRotation(Vec3 position, float yaw, float pitch, float roll) {
        this.position = position;
        this.yaw = yaw;
        this.pitch = pitch;
        this.roll = roll;
    }

    public Vec3 position() {
        return position;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    /** Rail-frame roll around the forward axis, in radians. Zero for legacy callers. */
    public float roll() {
        return roll;
    }

    public ScriptPositionRotation toScript() {
        return new ScriptPositionRotation(position, yaw, pitch);
    }
}
