package cn.zbx1425.mtrsteamloco.util;

/**
 * Render-thread context for the native train renderer. TrainClient.simulateCar sets the
 * current car before calling renderConnection, which does not receive a car index itself.
 */
public final class NativeBogieRenderContext {
    private static final ThreadLocal<Integer> CURRENT_CAR = ThreadLocal.withInitial(() -> -1);

    private NativeBogieRenderContext() { }

    public static void setCurrentCar(int carIndex) {
        CURRENT_CAR.set(carIndex);
    }

    public static int getCurrentCar() {
        return CURRENT_CAR.get();
    }
}
