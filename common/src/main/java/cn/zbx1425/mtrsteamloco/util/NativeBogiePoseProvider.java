package cn.zbx1425.mtrsteamloco.util;

/**
 * Implemented by Train through TrainMixin. Lets the native YMTR train renderer ask for the
 * rail-following pose of the separate generic bogie meshes it draws for built-in trains.
 */
public interface NativeBogiePoseProvider {
    /**
     * @param carIndex zero-based car index in the train
     * @param bogiePosition bogie offset from the car centre in blocks, MTR convention
     *                      (negative = front / larger rail progress; positive = rear)
     * @return world pose on the rail at that bogie position, or null when unavailable
     */
    PositionRotation hante$getNativeBogiePose(int carIndex, double bogiePosition);
}
