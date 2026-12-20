package cn.zbx1425.mtrsteamloco.compat;

import cn.zbx1425.mtrsteamloco.Main;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.Direction;

import java.lang.reflect.Method;
import java.util.Arrays;

/**
 * Optional bridge to Fangsu MTR Addon's rolled/tilted rail rendering.
 *
 * Fangsu also redirects IDrawing.drawTexture inside RenderTrains' standard-rail lambdas.
 * hANTE's precision edits target the same call sites, so hANTE runs with a higher mixin
 * priority and forwards the final (camera-relative or legacy) float quad to Fangsu's public
 * RailTiltRenderHelper when that addon is installed. No compile-time Fangsu dependency.
 */
public final class FangsuRailTiltCompat {
    private static final Method NORMALIZE_QUAD;
    private static final Method NORMALIZE_ARROW_QUAD;
    private static final Method DRAW_TILTED_QUAD;
    private static volatile boolean available;
    private static final java.util.concurrent.atomic.AtomicBoolean FIRST_CALL_LOGGED = new java.util.concurrent.atomic.AtomicBoolean();

    static {
        Method quad = null, arrow = null, draw = null;
        try {
            Class<?> helper = Class.forName("com.fangsu.mtr.rail.RailTiltRenderHelper");
            Class<?>[] normalizeParams = new Class<?>[17];
            normalizeParams[0] = boolean.class;
            Arrays.fill(normalizeParams, 1, normalizeParams.length, float.class);
            quad = helper.getMethod("normalizeQuad", normalizeParams);
            arrow = helper.getMethod("normalizeArrowQuad", normalizeParams);
            draw = helper.getMethod("drawTiltedQuad", PoseStack.class, VertexConsumer.class,
                    float[].class, Direction.class, int.class, int.class);
            available = true;
            Main.LOGGER.info("Fangsu rolled-rail renderer detected; hANTE precision pipeline will forward tilted rail quads to it");
        } catch (ClassNotFoundException ignored) {
            // Fangsu is optional.
            if (Boolean.getBoolean("hante.debugFangsu")) {
                Main.LOGGER.info("Fangsu RailTiltRenderHelper is not visible from hANTE's class loader");
            }
        } catch (Throwable t) {
            Main.LOGGER.warn("Fangsu is present but its RailTiltRenderHelper API is not compatible; standard rail textures will use hANTE fallback", t);
        }
        NORMALIZE_QUAD = quad;
        NORMALIZE_ARROW_QUAD = arrow;
        DRAW_TILTED_QUAD = draw;
    }

    private FangsuRailTiltCompat() { }

    public static boolean isAvailable() {
        return available;
    }

    /**
     * @param arrow true for the arrow-decal lambda, false for rail quads
     * @param v x1,y1,z1,x2,y2,z2,x3,y3,z3,x4,y4,z4,u1,v1,u2,v2
     * @return true when Fangsu rendered the quad; false when the caller should draw it normally
     */
    public static boolean drawTiltedQuad(PoseStack matrices, VertexConsumer vertexConsumer, boolean arrow,
                                         float[] v, Direction facing, int color, int light) {
        if (Boolean.getBoolean("hante.debugFangsu") && FIRST_CALL_LOGGED.compareAndSet(false, true)) {
            Main.LOGGER.info("hANTE standard-rail quad handler reached; Fangsu tilted-rail delegation available={}", available);
        }
        if (!available) return false;
        try {
            Object[] args = new Object[17];
            args[0] = Boolean.FALSE;
            for (int i = 0; i < 16; i++) args[i + 1] = v[i];
            Method normalize = arrow ? NORMALIZE_ARROW_QUAD : NORMALIZE_QUAD;
            float[] normalized = (float[]) normalize.invoke(null, args);
            if (normalized == null) return false;
            DRAW_TILTED_QUAD.invoke(null, matrices, vertexConsumer, normalized, facing, color, light);
            return true;
        } catch (Throwable t) {
            available = false;
            Main.LOGGER.warn("Fangsu tilted rail delegation failed once; falling back to hANTE's plain rail quad drawing", t);
            return false;
        }
    }
}
