package cn.zbx1425.mtrsteamloco.data;

import net.minecraft.world.phys.Vec3;

/**
 * A free shaping point strictly inside a rail. position is the normalized
 * distance from raw position 0; offset is an additional displacement in the
 * rail's local (pre-rotation) frame. It is applied with a C2 cardinal bump.
 */
public record RailMoveControlPoint(double position, Vec3 offset, Vec3 rotation) {
    public RailMoveControlPoint(double position, Vec3 offset) {
        this(position, offset, Vec3.ZERO);
    }

    public RailMoveControlPoint withOffset(Vec3 newOffset) {
        return new RailMoveControlPoint(position, newOffset, rotation);
    }

    public RailMoveControlPoint withRotation(Vec3 newRotation) {
        return new RailMoveControlPoint(position, offset, newRotation);
    }
}
