package cn.zbx1425.mtrsteamloco.util;

/**
 * Implemented by Train through TrainMixin. Lets the native YMTR train renderer ask for the
 * rail-following pose of the separate generic bogie meshes it draws for built-in trains.
 */
public interface NativeBogiePoseProvider {
    /**
     * @param carIndex zero-based car index in the train
     * @param bogiePosition bogie offset from the car centre in blocks, MTR34/hANTE convention
     *                      (negative = side mapped to native local -Z; positive = +Z)
     * @return world pose on the rail at that bogie position, or null when unavailable
     */
    PositionRotation hante$getNativeBogiePose(int carIndex, double bogiePosition);

    /**
     * World rail pose of the shared Jacobs bogie between car {@code currentCar - 1} and
     * {@code currentCar}. Matches the connection frame that YMTR passes to renderConnection.
     */
    PositionRotation hante$getNativeSharedBogiePose(int currentCar);
}
