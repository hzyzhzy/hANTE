package cn.zbx1425.mtrsteamloco.util;

import net.minecraft.world.phys.Vec3;

/**
 * Script-facing bogie pose. Exposes both MTR34-style accessor methods and JavaBean getters
 * so scripts work with Rhino as well as GraalJS.
 */
public final class ScriptPositionRotation {
    private final Vec3 position;
    private final float yaw;
    private final float pitch;

    public ScriptPositionRotation(Vec3 position, float yaw, float pitch) {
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

    public net.minecraft.world.phys.Vec3 getPosition() {
        return position;
    }

    public double getX() {
        return position.x;
    }

    public double getY() {
        return position.y;
    }

    public double getZ() {
        return position.z;
    }

    public float getYaw() {
        return yaw;
    }

    public float getPitch() {
        return pitch;
    }
}
