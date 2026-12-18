package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.render.RenderUtil;
import cn.zbx1425.mtrsteamloco.render.rail.RailChunkBase;
import cn.zbx1425.sowcer.math.Matrix4f;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import cn.zbx1425.mtrsteamloco.data.TrainExtraSupplier;
import mtr.data.TrainClient;
import mtr.render.TrainRendererBase;
import mtr.render.JonModelTrainRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import cn.zbx1425.sowcer.math.PoseStackUtil;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = JonModelTrainRenderer.class, remap = false)
public abstract class JonModelTrainRendererMixin extends TrainRendererBase{
    @Shadow @Final private TrainClient train;

    @Inject(method = "renderCar", at = @At("HEAD"), remap = false, cancellable = true)
    public void renderCar(int carIndex, double x, double y, double z, float yaw, float pitch, boolean doorLeftOpen, boolean doorRightOpen, CallbackInfo ci) {
        if (RenderUtil.shouldSkipRenderTrain(train)) ci.cancel();
    }

    @org.spongepowered.asm.mixin.Unique
    private static final ThreadLocal<org.joml.Matrix4f> hante$noSwayPose = new ThreadLocal<>();
    @org.spongepowered.asm.mixin.Unique
    private static final ThreadLocal<org.joml.Matrix4f> hante$savedGripPose = new ThreadLocal<>();

    @Inject(method = "renderCar", at = @At(value = "INVOKE", target = "Lmtr/mappings/UtilitiesClient;rotateX(Lcom/mojang/blaze3d/vertex/PoseStack;F)V", ordinal = 0, shift = At.Shift.AFTER), remap = true)
    private void injectRenderCar(int carIndex, double x, double y, double z, float yaw, float pitch, boolean doorLeftOpen, boolean doorRightOpen, CallbackInfo ci) {
        float railRoll = TrainExtraSupplier.getRollAngleAt(train, carIndex);
        boolean isReversed = train.isReversed();
        matrices.translate(0D, 1D, 0D);
        PoseStackUtil.rotZ(matrices, isReversed ? railRoll : -railRoll);
        matrices.translate(0D, -1D, 0D);

        float sway = cn.zbx1425.mtrsteamloco.data.TrainSway.getSwayRadians(train, carIndex);
        boolean cableCar = train.transportMode == mtr.data.TransportMode.CABLE_CAR;
        if (cableCar) {
            hante$noSwayPose.set(new org.joml.Matrix4f(matrices.last().pose()));
        }
        if (sway != 0F) {
            // Must match ScriptedTrainRenderer's roll sign or JS LCDs sway opposite to the body.
            float swayAngle = isReversed ? sway : -sway;
            if (cableCar) {
                float pivot = train.transportMode.railOffset + 0.5F;
                matrices.translate(0D, pivot, 0D);
                PoseStackUtil.rotZ(matrices, swayAngle);
                matrices.translate(0D, -pivot, 0D);
            } else {
                matrices.translate(0D, 1D, 0D);
                PoseStackUtil.rotZ(matrices, swayAngle);
                matrices.translate(0D, -1D, 0D);
            }
        }
    }

    @Inject(method = "renderCar",
            at = @At(value = "INVOKE", target = "Lmtr/model/ModelCableCarGrip;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", shift = At.Shift.BEFORE),
            remap = false, require = 0)
    private void hante$beforeCableGrip(int carIndex, double x, double y, double z, float yaw, float pitch, boolean doorLeftOpen, boolean doorRightOpen, CallbackInfo ci) {
        // The grip shares this pose stack with the swaying body; draw it from the no-sway pose so it stays on the cable.
        if (train == null || train.transportMode != mtr.data.TransportMode.CABLE_CAR) return;
        org.joml.Matrix4f noSway = hante$noSwayPose.get();
        if (noSway == null) return;
        hante$savedGripPose.set(new org.joml.Matrix4f(matrices.last().pose()));
        boolean hasPitch = pitch < 0 ? train.transportMode.hasPitchAscending : train.transportMode.hasPitchDescending;
        org.joml.Matrix4f gripPose = new org.joml.Matrix4f(noSway);
        gripPose.translate(0.0F, train.transportMode.railOffset + 0.5F, 0.0F);
        if (!hasPitch) gripPose.rotateX(pitch);
        if (train.trainId != null && train.trainId.endsWith("_rht")) {
            gripPose.rotateY((float) Math.PI);
        }
        matrices.last().pose().set(gripPose);
    }

    @Inject(method = "renderCar",
            at = @At(value = "INVOKE", target = "Lmtr/model/ModelCableCarGrip;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", shift = At.Shift.AFTER),
            remap = false, require = 0)
    private void hante$afterCableGrip(int carIndex, double x, double y, double z, float yaw, float pitch, boolean doorLeftOpen, boolean doorRightOpen, CallbackInfo ci) {
        if (train == null || train.transportMode != mtr.data.TransportMode.CABLE_CAR) return;
        org.joml.Matrix4f saved = hante$savedGripPose.get();
        if (saved == null) return;
        matrices.last().pose().set(saved);
        hante$savedGripPose.remove();
    }

    @Redirect(method = "renderCar",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(DDD)V", ordinal = 0),
            remap = true, require = 0)
    private void antePreciseCarTranslate(PoseStack poseStack, double x, double y, double z) {
        if (!ClientConfig.precisionFix || !ClientConfig.mixinMtrPrecision) {
            poseStack.translate(x, y, z);
            return;
        }

        if (train != null && train.getViewOffset() != null) {
            poseStack.translate(x, y, z);
            return;
        }
        try {
            try {
                if (cn.zbx1425.mtrsteamloco.render.ShadersModHandler.isRenderingShadowPass()) {
                    poseStack.translate(x, y, z);
                    return;
                }
            } catch (Throwable ignored) {
                poseStack.translate(x, y, z);
                return;
            }
            Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            RailChunkBase.setCameraRelativeTranslation(new Matrix4f(poseStack.last().pose()),
                    x - cam.x, y - cam.y, z - cam.z);
        } catch (Throwable t) {
            poseStack.translate(x, y, z);
        }
    }

    @Redirect(method = "renderConnection",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(DDD)V", ordinal = 0),
            remap = true, require = 0)
    private void antePreciseConnTranslate(PoseStack poseStack, double x, double y, double z) {
        if (!ClientConfig.precisionFix || !ClientConfig.mixinMtrPrecision) {
            poseStack.translate(x, y, z);
            return;
        }

        if (train != null && train.getViewOffset() != null) {
            poseStack.translate(x, y, z);
            return;
        }
        try {
            try {
                if (cn.zbx1425.mtrsteamloco.render.ShadersModHandler.isRenderingShadowPass()) {
                    poseStack.translate(x, y, z);
                    return;
                }
            } catch (Throwable ignored) {
                poseStack.translate(x, y, z);
                return;
            }
            Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            RailChunkBase.setCameraRelativeTranslation(new Matrix4f(poseStack.last().pose()),
                    x - cam.x, y - cam.y, z - cam.z);
        } catch (Throwable t) {
            poseStack.translate(x, y, z);
        }
    }

    @Inject(method = "renderConnection", at = @At("HEAD"), cancellable = true)
    public void renderConnection(Vec3 prevPos1, Vec3 prevPos2, Vec3 prevPos3, Vec3 prevPos4, Vec3 thisPos1, Vec3 thisPos2, Vec3 thisPos3, Vec3 thisPos4, double x, double y, double z, float yaw, float pitch, CallbackInfo ci) {
        if (RenderUtil.shouldSkipRenderTrain(train)) ci.cancel();
    }

    @Inject(method = "renderBarrier", at = @At("HEAD"), cancellable = true)
    public void renderBarrier(Vec3 prevPos1, Vec3 prevPos2, Vec3 prevPos3, Vec3 prevPos4, Vec3 thisPos1, Vec3 thisPos2, Vec3 thisPos3, Vec3 thisPos4, double x, double y, double z, float yaw, float pitch, CallbackInfo ci) {
        if (RenderUtil.shouldSkipRenderTrain(train)) ci.cancel();
    }
}
