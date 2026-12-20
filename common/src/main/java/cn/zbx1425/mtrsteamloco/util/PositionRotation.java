package cn.zbx1425.mtrsteamloco.util;

import net.minecraft.world.phys.Vec3;

public final class PositionRotation {
    private final Vec3 position;
    private final float yaw;
    private final float pitch;

    public PositionRotation(Vec3 position, float yaw, float pitch) {
        this.position = position;
        this.yaw = yaw;
        this.pitch = pitch;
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

    public ScriptPositionRotation toScript() {
        return new ScriptPositionRotation(position, yaw, pitch);
    }
}
