package cn.zbx1425.mtrsteamloco.util;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import java.util.function.BiConsumer;

/**
 * External MTR addons queue render callbacks from their own block-entity renderers.
 * Stock MTR invokes those callbacks under a root pose translated by -camera, so they
 * position themselves with world coordinates. hANTE cancels that root translation to
 * keep precision. Rebase the first world-space translation of such callbacks into
 * camera-relative space in double precision instead of patching every addon class.
 */
public final class QueuedRenderPrecisionCompat {
    private static final ThreadLocal<Boolean> ACTIVE = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<Boolean> CONSUMED = ThreadLocal.withInitial(() -> false);

    private QueuedRenderPrecisionCompat() { }

    public static BiConsumer<PoseStack, VertexConsumer> wrap(BiConsumer<PoseStack, VertexConsumer> callback) {
        if (!ClientConfig.precisionFix) return callback;
        return (matrices, vertexConsumers) -> {
            boolean previousActive = ACTIVE.get();
            boolean previousConsumed = CONSUMED.get();
            ACTIVE.set(true);
            CONSUMED.set(false);
            try {
                callback.accept(matrices, vertexConsumers);
            } finally {
                ACTIVE.set(previousActive);
                CONSUMED.set(previousConsumed);
            }
        };
    }

    public static boolean consumeWorldTranslate() {
        if (!ClientConfig.precisionFix || !ACTIVE.get() || CONSUMED.get()) return false;
        CONSUMED.set(true);
        return true;
    }
}
