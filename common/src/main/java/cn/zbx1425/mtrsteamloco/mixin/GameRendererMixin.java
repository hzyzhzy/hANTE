package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.render.rail.RailRenderDispatcher;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import cn.zbx1425.mtrsteamloco.data.Rolling;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Shadow @Final Minecraft minecraft;
    @Unique private Boolean hideGuiOptionCache = null;

#if MC_VERSION >= "11903"
    @Inject(method = "getProjectionMatrix", at = @At("TAIL"), cancellable = true)
    void getProjectionMatrixTail(double fov, CallbackInfoReturnable<org.joml.Matrix4f> cir) {
        if (RailRenderDispatcher.isPreviewingModel) {
            org.joml.Matrix4f result = new org.joml.Matrix4f();
            result.translation(0.5f, 0f, 0f);
            result.scale(0.8f, 0.8f, 1f);
            result.mul(cir.getReturnValue());
#else
    @Inject(method = "getProjectionMatrix", at = @At("TAIL"), cancellable = true)
    void getProjectionMatrixTail(double fov, CallbackInfoReturnable<com.mojang.math.Matrix4f> cir) {
        if (RailRenderDispatcher.isPreviewingModel) {
            com.mojang.math.Matrix4f result = com.mojang.math.Matrix4f.createTranslateMatrix(0.5f, 0f, 0f);
            result.multiply(com.mojang.math.Matrix4f.createScaleMatrix(0.8f, 0.8f, 1f));
            result.multiply(cir.getReturnValue());
#endif

            cir.setReturnValue(result);
        }
        if (RailRenderDispatcher.isPreviewingModel && hideGuiOptionCache == null) {
            hideGuiOptionCache = minecraft.options.hideGui;
            minecraft.options.hideGui = true;
        } else if (!RailRenderDispatcher.isPreviewingModel && hideGuiOptionCache != null) {
            minecraft.options.hideGui = hideGuiOptionCache;
            hideGuiOptionCache = null;
        }
    }

    @Inject(
        method = "renderLevel",
        at = @At(
            value = "INVOKE",
#if MC_VERSION >= "11903"
            target = "Lcom/mojang/blaze3d/vertex/PoseStack$Pose;normal()Lorg/joml/Matrix3f;",
#else
            target = "Lcom/mojang/blaze3d/vertex/PoseStack$Pose;normal()Lcom/mojang/math/Matrix3f;",
#endif
            ordinal = 0,
            shift = At.Shift.AFTER
        )
    )
    private void injectCustomRotation(
        float partialTick,
        long finishNanoTime,
        PoseStack poseStack,
        CallbackInfo ci
    ) {
        Rolling.applyRolling(poseStack);

#if MC_VERSION >= "11903"
        if (cn.zbx1425.mtrsteamloco.data.Rolling.tickDiag("viewDiag")) {
            final org.joml.Vector3f t = poseStack.last().pose().getTranslation(new org.joml.Vector3f());
            final net.minecraft.world.phys.Vec3 cam = minecraft.gameRenderer.getMainCamera().getPosition();
            final float offMag = cn.zbx1425.mtrsteamloco.data.CameraInertia.currentOffset();
            cn.zbx1425.mtrsteamloco.Main.LOGGER.info("[ANTE-Diag] viewMatrix平移=("
                    + String.format("%.3f", t.x) + ", " + String.format("%.3f", t.y) + ", " + String.format("%.3f", t.z)
                    + ")  -(相机位置)=("
                    + String.format("%.3f", -cam.x) + ", " + String.format("%.3f", -cam.y) + ", " + String.format("%.3f", -cam.z)
                    + ")  差=(" + String.format("%.3f", t.x + cam.x)
                    + ", " + String.format("%.3f", t.y + cam.y)
                    + ", " + String.format("%.3f", t.z + cam.z)
                    + ")  当前惯性偏移量=" + String.format("%.3f", offMag));
        }
#endif
    }
}
