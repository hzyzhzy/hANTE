package cn.zbx1425.mtrsteamloco.util;

import java.lang.reflect.Field;

/**
 * Reads the native generic-bogie placement from TrainClient.trainProperties across MTR/YMTR
 * builds. Some of our compile-time MTR stubs predate that public field, while the Forge and
 * Fabric runtimes both expose it, so resolve it once reflectively at runtime.
 */
public final class NativeBogieProperties {
    private static final Field TRAIN_PROPERTIES = findField("mtr.data.TrainClient", "trainProperties");
    private static final Field BOGIE_POSITION = findField("mtr.client.TrainProperties", "bogiePosition");
    private static final Field IS_JACOBS_BOGIE = findField("mtr.client.TrainProperties", "isJacobsBogie");

    private NativeBogieProperties() { }

    private static Field findField(String className, String fieldName) {
        try {
            Field field = Class.forName(className).getDeclaredField(fieldName);
            field.setAccessible(true);
            return field;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object getProperties(Object train) {
        if (TRAIN_PROPERTIES == null) return null;
        try {
            return TRAIN_PROPERTIES.get(train);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static float getBogiePosition(Object train) {
        final Object properties = getProperties(train);
        if (properties == null || BOGIE_POSITION == null) return 0.0f;
        try {
            return BOGIE_POSITION.getFloat(properties);
        } catch (Throwable ignored) {
            return 0.0f;
        }
    }

    public static boolean isJacobsBogie(Object train, float bogiePosition) {
        if (bogiePosition == 0.0f) return false;
        final Object properties = getProperties(train);
        if (properties == null || IS_JACOBS_BOGIE == null) return false;
        try {
            return IS_JACOBS_BOGIE.getBoolean(properties);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
