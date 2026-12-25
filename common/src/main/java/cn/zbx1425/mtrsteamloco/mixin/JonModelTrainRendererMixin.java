package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.render.RenderUtil;
import cn.zbx1425.mtrsteamloco.render.rail.RailChunkBase;
import cn.zbx1425.sowcer.math.Matrix4f;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import cn.zbx1425.mtrsteamloco.data.TrainExtraSupplier;
import cn.zbx1425.mtrsteamloco.util.NativeBogiePoseProvider;
import cn.zbx1425.mtrsteamloco.util.NativeBogieRenderContext;
import cn.zbx1425.mtrsteamloco.util.PositionRotation;
import mtr.data.TrainClient;
import mtr.model.ModelBogie;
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

    @org.spongepowered.asm.mixin.Unique private int hante$nativeCarIndex;
    @org.spongepowered.asm.mixin.Unique private float hante$nativeAppliedRoll;
    @org.spongepowered.asm.mixin.Unique private float hante$nativeYaw;
    @org.spongepowered.asm.mixin.Unique private float hante$nativePitch;
    @org.spongepowered.asm.mixin.Unique private boolean hante$nativeHasPitch;
    @org.spongepowered.asm.mixin.Unique private double hante$nativeX, hante$nativeY, hante$nativeZ;
    @org.spongepowered.asm.mixin.Unique private static final java.util.concurrent.atomic.AtomicInteger hante$debugNativeBogieCount = new java.util.concurrent.atomic.AtomicInteger();
    @org.spongepowered.asm.mixin.Unique private float hante$connYaw;
    @org.spongepowered.asm.mixin.Unique private float hante$connAppliedPitch;
    @org.spongepowered.asm.mixin.Unique private double hante$connX, hante$connY, hante$connZ;
    @org.spongepowered.asm.mixin.Unique private static final java.util.concurrent.atomic.AtomicInteger hante$debugSharedBogieCount = new java.util.concurrent.atomic.AtomicInteger();
    @org.spongepowered.asm.mixin.Unique private static float hante$debugNativeMax;
    @org.spongepowered.asm.mixin.Unique private static float hante$debugSharedMax;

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
        hante$nativeCarIndex = carIndex;
        hante$nativeYaw = yaw;
        hante$nativePitch = pitch;
        hante$nativeX = x;
        hante$nativeY = y;
        hante$nativeZ = z;
        hante$nativeHasPitch = train != null && (pitch < 0.0f
                ? train.transportMode.hasPitchAscending : train.transportMode.hasPitchDescending);
        float railRoll = TrainExtraSupplier.getRollAngleAt(train, carIndex);
        boolean isReversed = train.isReversed();
        matrices.translate(0D, 1D, 0D);
        final float signedRailRoll = isReversed ? railRoll : -railRoll;
        PoseStackUtil.rotZ(matrices, signedRailRoll);
        matrices.translate(0D, -1D, 0D);
        float appliedRoll = signedRailRoll;

        float sway = cn.zbx1425.mtrsteamloco.data.TrainSway.getSwayRadians(train, carIndex);
        boolean cableCar = train.transportMode == mtr.data.TransportMode.CABLE_CAR;
        if (cableCar) {
            hante$noSwayPose.set(new org.joml.Matrix4f(matrices.last().pose()));
        }
        if (sway != 0F) {
            // Must match ScriptedTrainRenderer's roll sign or JS LCDs sway opposite to the body.
            float swayAngle = isReversed ? sway : -sway;
            appliedRoll += swayAngle;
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
        hante$nativeAppliedRoll = appliedRoll;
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
        hante$connYaw = yaw;
        hante$connX = x;
        hante$connY = y;
        hante$connZ = z;
        final boolean hasPitch = train != null && (pitch < 0.0f
                ? train.transportMode.hasPitchAscending : train.transportMode.hasPitchDescending);
        hante$connAppliedPitch = hasPitch ? pitch : 0.0f;
        if (RenderUtil.shouldSkipRenderTrain(train)) ci.cancel();
    }

    @Inject(method = "renderBarrier", at = @At("HEAD"), cancellable = true)
    public void renderBarrier(Vec3 prevPos1, Vec3 prevPos2, Vec3 prevPos3, Vec3 prevPos4, Vec3 thisPos1, Vec3 thisPos2, Vec3 thisPos3, Vec3 thisPos4, double x, double y, double z, float yaw, float pitch, CallbackInfo ci) {
        hante$connectionInRidingSpace.set(train != null && train.getViewOffset() != null);
        if (RenderUtil.shouldSkipRenderTrain(train)) ci.cancel();
    }

    /*
     * Built-in MTR trains (SP1900 etc.) are drawn by JonModelTrainRenderer. Its generic
     * MODEL_BOGIE meshes were positioned at fixed local Z offsets and rotated with the whole
     * car, so they could never steer relative to the body. TrainMixin exposes the real
     * rail-following pose for each native bogie offset; here we rotate just this separate
     * mesh about its own centre, leaving the body, doors and (for unconfigured trains) the
     * original MTR car pose untouched.
     *
     * Four call sites exist in renderCar: Jacobs-bogie outer bogies (0, 1) and ordinary
     * car bogies (2, 3). Redirect them individually so Fabric/Forge need exact call counts.
     */
    @Redirect(method = "renderCar", at = @At(value = "INVOKE", target = "Lmtr/model/ModelBogie;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V", ordinal = 0), remap = true)
    private void hante$steerNativeBogie0(ModelBogie model, PoseStack poseStack, MultiBufferSource vertexConsumers, int light, int zOffset) {
        hante$renderSteeredNativeBogie(model, poseStack, vertexConsumers, light, zOffset);
    }

    @Redirect(method = "renderCar", at = @At(value = "INVOKE", target = "Lmtr/model/ModelBogie;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V", ordinal = 1), remap = true)
    private void hante$steerNativeBogie1(ModelBogie model, PoseStack poseStack, MultiBufferSource vertexConsumers, int light, int zOffset) {
        hante$renderSteeredNativeBogie(model, poseStack, vertexConsumers, light, zOffset);
    }

    @Redirect(method = "renderCar", at = @At(value = "INVOKE", target = "Lmtr/model/ModelBogie;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V", ordinal = 2), remap = true)
    private void hante$steerNativeBogie2(ModelBogie model, PoseStack poseStack, MultiBufferSource vertexConsumers, int light, int zOffset) {
        hante$renderSteeredNativeBogie(model, poseStack, vertexConsumers, light, zOffset);
    }

    @Redirect(method = "renderCar", at = @At(value = "INVOKE", target = "Lmtr/model/ModelBogie;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V", ordinal = 3), remap = true)
    private void hante$steerNativeBogie3(ModelBogie model, PoseStack poseStack, MultiBufferSource vertexConsumers, int light, int zOffset) {
        hante$renderSteeredNativeBogie(model, poseStack, vertexConsumers, light, zOffset);
    }

    @org.spongepowered.asm.mixin.Unique
    private void hante$renderSteeredNativeBogie(ModelBogie model, PoseStack poseStack, MultiBufferSource vertexConsumers, int light, int zOffset) {
        if (train instanceof NativeBogiePoseProvider) {
            final NativeBogiePoseProvider provider = (NativeBogiePoseProvider) train;
            // Native MODEL_BOGIE z offset is in model pixels along local +Z. After the native
            // RY(pi+yaw)*RX(pi+pitch) frame this maps directly (same sign) to MTR34's car-local
            // bogiePosition convention used by hante$getNativeBogiePose.
            final double bogiePosition = zOffset / 16.0;
            final PositionRotation bogie = provider.hante$getNativeBogiePose(hante$nativeCarIndex, bogiePosition);
            if (bogie != null) {
                final float appliedPitch = hante$nativeHasPitch ? hante$nativePitch : 0.0f;
                final float rawYaw = bogie.yaw() - hante$nativeYaw;
                final float deltaYaw = (float) Math.atan2(Math.sin(rawYaw), Math.cos(rawYaw));
                final float deltaPitch = bogie.pitch() - appliedPitch;
                final float targetRoll = train.isReversed() ? bogie.roll() : -bogie.roll();
                final float deltaRoll = hante$wrapAngle(targetRoll - hante$nativeAppliedRoll);
                final float debugMagnitude = Math.max(Math.abs(deltaYaw),
                        Math.max(Math.abs(deltaPitch), Math.abs(deltaRoll)));
                if (Boolean.getBoolean("hante.debugNativeBogie") && debugMagnitude > hante$debugNativeMax + 0.02f) {
                    hante$debugNativeMax = debugMagnitude;
                    cn.zbx1425.mtrsteamloco.Main.LOGGER.info(String.format(
                            "[hANTE][nativeBogie] maxDelta=%.4f car=%d zPx=%d bp=%.3f carYaw=%.3f carPitch=%.3f appliedPitch=%.3f bogieYaw=%.3f bogiePitch=%.3f appliedRoll=%.4f bogieRoll=%.4f dYaw=%.4f dPitch=%.4f dRoll=%.4f bogieOffset=(%.3f,%.3f,%.3f)",
                            debugMagnitude,
                            hante$nativeCarIndex, zOffset, bogiePosition, hante$nativeYaw, hante$nativePitch, appliedPitch,
                            bogie.yaw(), bogie.pitch(), hante$nativeAppliedRoll, targetRoll, deltaYaw, deltaPitch, deltaRoll,
                            bogie.position().x - hante$nativeX, bogie.position().y - hante$nativeY, bogie.position().z - hante$nativeZ));
                }
                if (Math.abs(deltaYaw) > 1.0E-4f || Math.abs(deltaPitch) > 1.0E-4f || Math.abs(deltaRoll) > 1.0E-4f) {
                    // Current native orientation includes the body's rail roll and suspension sway:
                    //   RY(pi + yaw) * RX(pi + appliedPitch) * RZ(appliedRoll)
                    // Desired rail-following bogie orientation:
                    //   RY(pi + bogieYaw) * RX(pi + bogiePitch) * RZ(targetRoll)
                    // Cancel the complete body frame before applying the bogie delta. A yaw/pitch-only
                    // delta cannot distinguish upright rails from an upside-down cross-section.
                    final float phi = (float) Math.PI + appliedPitch;
                    final org.joml.Quaternionf delta = new org.joml.Quaternionf().rotationZ(-hante$nativeAppliedRoll);
                    delta.mul(new org.joml.Quaternionf().rotationX(-phi));
                    delta.mul(new org.joml.Quaternionf().rotationY(deltaYaw));
                    delta.mul(new org.joml.Quaternionf().rotationX(phi + deltaPitch));
                    delta.mul(new org.joml.Quaternionf().rotationZ(targetRoll));
                    // MODEL_BOGIE pivots at (0, 0, zOffset pixels) = (0, 0, zOffset / 16 blocks).
                    final float pivotZ = zOffset / 16.0f;
                    // Keep the native car-attached pivot (0, 0, pivotZ). The car pose for built-in
                    // trains is now the chord through these same native bogie centres, so the
                    // pivot is already on the rail; rotating here steers it without detaching it.
                    poseStack.pushPose();
                    poseStack.translate(0.0, 0.0, pivotZ);
                    poseStack.mulPose(delta);
                    poseStack.translate(0.0, 0.0, -pivotZ);
                    model.render(poseStack, vertexConsumers, light, zOffset);
                    poseStack.popPose();
                    return;
                }
            }
        }
        model.render(poseStack, vertexConsumers, light, zOffset);
    }

    /**
     * Shared Jacobs bogies are rendered by renderConnection under a separate connection frame
     * (offset 0). The current car index is recorded by TrainClientMixin.simulateCar; the joint
     * lies at the current car's front extreme. Rotate this generic mesh to the rail tangent at
     * that joint, around the connection frame origin where MODEL_BOGIE is drawn.
     */
    @Redirect(method = "renderConnection", at = @At(value = "INVOKE", target = "Lmtr/model/ModelBogie;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V"), remap = true)
    private void hante$steerSharedJacobsBogie(ModelBogie model, PoseStack poseStack, MultiBufferSource vertexConsumers, int light, int zOffset) {
        if (train instanceof NativeBogiePoseProvider) {
            final NativeBogiePoseProvider provider = (NativeBogiePoseProvider) train;
            final int currentCar = NativeBogieRenderContext.getCurrentCar();
            final PositionRotation bogie = provider.hante$getNativeSharedBogiePose(currentCar);
            if (bogie != null) {
                final float rawYaw = bogie.yaw() - hante$connYaw;
                final float deltaYaw = (float) Math.atan2(Math.sin(rawYaw), Math.cos(rawYaw));
                final float deltaPitch = bogie.pitch() - hante$connAppliedPitch;
                // renderConnection's native frame is RY * RX with no local rail roll.
                final float targetRoll = train.isReversed() ? bogie.roll() : -bogie.roll();
                final float deltaRoll = hante$wrapAngle(targetRoll);
                final float debugMagnitude = Math.max(Math.abs(deltaYaw),
                        Math.max(Math.abs(deltaPitch), Math.abs(deltaRoll)));
                if (Boolean.getBoolean("hante.debugNativeBogie") && debugMagnitude > hante$debugSharedMax + 0.02f) {
                    hante$debugSharedMax = debugMagnitude;
                    cn.zbx1425.mtrsteamloco.Main.LOGGER.info(String.format(
                            "[hANTE][nativeSharedBogie] maxDelta=%.4f boundaryCar=%d connYaw=%.3f appliedPitch=%.3f bogieYaw=%.3f bogiePitch=%.3f bogieRoll=%.4f dYaw=%.4f dPitch=%.4f dRoll=%.4f",
                            debugMagnitude,
                            currentCar, hante$connYaw, hante$connAppliedPitch, bogie.yaw(), bogie.pitch(), targetRoll, deltaYaw, deltaPitch, deltaRoll));
                }
                if (Math.abs(deltaYaw) > 1.0E-4f || Math.abs(deltaPitch) > 1.0E-4f || Math.abs(deltaRoll) > 1.0E-4f) {
                    final float phi = (float) Math.PI + hante$connAppliedPitch;
                    final org.joml.Quaternionf delta = new org.joml.Quaternionf().rotationX(-phi);
                    delta.mul(new org.joml.Quaternionf().rotationY(deltaYaw));
                    delta.mul(new org.joml.Quaternionf().rotationX(phi + deltaPitch));
                    delta.mul(new org.joml.Quaternionf().rotationZ(targetRoll));
                    poseStack.pushPose();
                    poseStack.mulPose(delta);
                    model.render(poseStack, vertexConsumers, light, zOffset);
                    poseStack.popPose();
                    return;
                }
            }
        }
        model.render(poseStack, vertexConsumers, light, zOffset);
    }

    @org.spongepowered.asm.mixin.Unique
    private static float hante$wrapAngle(float angle) {
        return (float) Math.atan2(Math.sin(angle), Math.cos(angle));
    }
}
