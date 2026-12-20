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
    @org.spongepowered.asm.mixin.Unique
    private static final ThreadLocal<Boolean> hante$connectionInRidingSpace = ThreadLocal.withInitial(() -> Boolean.FALSE);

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
        if (!ClientConfig.precisionFix) {
            poseStack.translate(x, y, z);
            return;
        }

        if (train != null && train.getViewOffset() != null) {
            poseStack.translate(x, y, z);
            return;
        }
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        poseStack.translate(x - cam.x, y - cam.y, z - cam.z);
    }

    @Redirect(method = "renderConnection",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(DDD)V", ordinal = 0),
            remap = true, require = 0)
    private void antePreciseConnTranslate(PoseStack poseStack, double x, double y, double z) {
        if (!ClientConfig.precisionFix) {
            poseStack.translate(x, y, z);
            return;
        }

        if (train != null && train.getViewOffset() != null) {
            poseStack.translate(x, y, z);
            return;
        }
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        poseStack.translate(x - cam.x, y - cam.y, z - cam.z);
    }

    @Redirect(method = "drawTexture",
            at = @At(value = "INVOKE", target = "Lmtr/client/IDrawing;drawTexture(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFFFFFFFFFFFFFLnet/minecraft/core/Direction;II)V"),
            remap = true, require = 0)
    private static void hante$drawTextureRelative(
            PoseStack matrices, com.mojang.blaze3d.vertex.VertexConsumer vertexConsumer,
            float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float x4, float y4, float z4,
            float u1, float v1, float u2, float v2, net.minecraft.core.Direction facing, int color, int light,
            PoseStack matrices2, com.mojang.blaze3d.vertex.VertexConsumer vertexConsumer2,
            Vec3 pos1, Vec3 pos2, Vec3 pos3, Vec3 pos4, int light2) {
        if (!ClientConfig.precisionFix) {
            mtr.client.IDrawing.drawTexture(matrices, vertexConsumer, x1, y1, z1, x2, y2, z2, x3, y3, z3, x4, y4, z4, u1, v1, u2, v2, facing, color, light);
            return;
        }
        // While riding inside a train, MTR has already converted these vertices to
        // camera/view-local coordinates (renderPlayerAndGetOffset -> carX - offset).
        // Subtracting the world camera position there would push the interior gangway
        // (and barriers) away from the camera. Only exterior rendering needs the shift.
        final boolean riding = Boolean.TRUE.equals(hante$connectionInRidingSpace.get());
        final Vec3 p1, p2, p3, p4;
        if (riding) {
            p1 = pos1;
            p2 = pos2;
            p3 = pos3;
            p4 = pos4;
        } else {
            final Vec3 cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            p1 = pos1.subtract(cameraPos);
            p2 = pos2.subtract(cameraPos);
            p3 = pos3.subtract(cameraPos);
            p4 = pos4.subtract(cameraPos);
        }
        mtr.client.IDrawing.drawTexture(matrices, vertexConsumer,
                (float) p1.x, (float) p1.y, (float) p1.z,
                (float) p2.x, (float) p2.y, (float) p2.z,
                (float) p3.x, (float) p3.y, (float) p3.z,
                (float) p4.x, (float) p4.y, (float) p4.z,
                u1, v1, u2, v2, facing, color, light);
    }

    @Inject(method = "renderConnection", at = @At("HEAD"), cancellable = true)
    public void renderConnection(Vec3 prevPos1, Vec3 prevPos2, Vec3 prevPos3, Vec3 prevPos4, Vec3 thisPos1, Vec3 thisPos2, Vec3 thisPos3, Vec3 thisPos4, double x, double y, double z, float yaw, float pitch, CallbackInfo ci) {
        hante$connectionInRidingSpace.set(train != null && train.getViewOffset() != null);
        if (RenderUtil.shouldSkipRenderTrain(train)) ci.cancel();
    }

    @Inject(method = "renderBarrier", at = @At("HEAD"), cancellable = true)
    public void renderBarrier(Vec3 prevPos1, Vec3 prevPos2, Vec3 prevPos3, Vec3 prevPos4, Vec3 thisPos1, Vec3 thisPos2, Vec3 thisPos3, Vec3 thisPos4, double x, double y, double z, float yaw, float pitch, CallbackInfo ci) {
        hante$connectionInRidingSpace.set(train != null && train.getViewOffset() != null);
        if (RenderUtil.shouldSkipRenderTrain(train)) ci.cancel();
    }
}
