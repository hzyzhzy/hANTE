package cn.zbx1425.mtrsteamloco.util;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class CarPosition {
    private final PositionRotation car;
    private final List<PositionRotation> bogies;

    public CarPosition(PositionRotation car, List<PositionRotation> bogies) {
        this.car = car;
        this.bogies = Collections.unmodifiableList(new ArrayList<>(bogies));
    }

    public PositionRotation car() {
        return car;
    }

    public List<PositionRotation> bogies() {
        return bogies;
    }

    public List<PositionRotation> bogiesRelative() {
        List<PositionRotation> result = new ArrayList<>();
        for (PositionRotation bogie : bogies) {
            Vec3 position = bogie.position().subtract(car.position())
                    .yRot(-car.yaw())
                    .xRot(-car.pitch());
            result.add(new PositionRotation(position, bogie.yaw() - car.yaw(), bogie.pitch() - car.pitch()));
        }
        return result;
    }
}
