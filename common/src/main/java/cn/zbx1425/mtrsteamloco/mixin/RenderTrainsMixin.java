package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.compat.FangsuRailTiltCompat;
import cn.zbx1425.mtrsteamloco.MainClient;
import cn.zbx1425.mtrsteamloco.render.RailPicker;
import cn.zbx1425.mtrsteamloco.render.RenderUtil;
import cn.zbx1425.mtrsteamloco.render.ShadersModHandler;
import cn.zbx1425.mtrsteamloco.render.rail.RailRenderDispatcher;
import cn.zbx1425.mtrsteamloco.render.scripting.ScriptContextManager;
import cn.zbx1425.sowcer.util.GlStateTracker;
import cn.zbx1425.sowcerext.model.integration.BufferSourceProxy;
import com.mojang.blaze3d.vertex.PoseStack;
import cn.zbx1425.sowcer.math.Matrix4f;
import mtr.data.Rail;
import net.minecraft.client.player.LocalPlayer;
import mtr.entity.EntitySeat;
import mtr.data.IGui;
import cn.zbx1425.mtrsteamloco.render.block.BlockEntityEyeCandyRenderer;
import cn.zbx1425.mtrsteamloco.render.block.BlockEntityDirectNodeRenderer;
import mtr.render.RenderTrains;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import cn.zbx1425.mtrsteamloco.Main;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import cn.zbx1425.mtrsteamloco.gui.DirectNodeScreen;
import cn.zbx1425.mtrsteamloco.render.RailDistanceRenderer;
import cn.zbx1425.mtrsteamloco.render.RenderSpace;
import cn.zbx1425.mtrsteamloco.data.CameraInertia;
import cn.zbx1425.mtrsteamloco.data.Rolling;
import cn.zbx1425.mtrsteamloco.game.TrainVirtualDrive;
import cn.zbx1425.mtrsteamloco.util.CatenaryWorkaround;
import cn.zbx1425.mtrsteamloco.util.LiftRenderPrecisionCompat;
import cn.zbx1425.mtrsteamloco.util.QueuedRenderPrecisionCompat;
import mtr.client.IDrawing;
import mtr.data.LiftClient;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.function.BiConsumer;

// Higher than Fangsu's default-priority RenderTrains redirects; conflicting Fangsu handlers have require=0.
@Mixin(value = RenderTrains.class, priority = 1500)
public class RenderTrainsMixin implements IGui{
    @ModifyVariable(
            method = "scheduleRender(Lnet/minecraft/resources/ResourceLocation;ZLmtr/render/RenderTrains$QueuedRenderLayer;Ljava/util/function/BiConsumer;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0
    )
    private static BiConsumer<PoseStack, VertexConsumer> hante$rebaseExternalQueuedRender(
            BiConsumer<PoseStack, VertexConsumer> callback) {
        String renderer = callback.getClass().getName();
        if (renderer.startsWith("mtr.") || renderer.startsWith("cn.zbx1425.mtrsteamloco.")) return callback;
        return QueuedRenderPrecisionCompat.wrap(callback);
    }

    @Inject(at = @At("HEAD"),
            method = "render(Lmtr/entity/EntitySeat;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V")
    private static void renderHead(EntitySeat entity, float tickDelta, PoseStack matrices, MultiBufferSource vertexConsumers, CallbackInfo ci) {
        if (ClientConfig.precisionFix) {
            // Reset the pose to the parent (camera rotation only). The camera translation
            // below is then cancelled and every renderer works in double-precision camera space.
            matrices.popPose();
            matrices.pushPose();
        }
        TrainVirtualDrive.keepAlive();
        Minecraft.getInstance().level.getProfiler().popPush("MTRRailwayData");
        RenderUtil.commonVertexConsumers = vertexConsumers;
        RenderUtil.commonPoseStack = matrices;
        RenderUtil.updateElapsedTicks();
    }

    @Redirect(
            method = "render(Lmtr/entity/EntitySeat;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(DDD)V", ordinal = 0)
    )
    private static void hante$cancelWorldCameraTranslation(PoseStack instance, double x, double y, double z) {
        if (!ClientConfig.precisionFix) {
            instance.translate(x, y, z);
        }
    }

    @Redirect(
        method = "render(Lmtr/entity/EntitySeat;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getPosition()Lnet/minecraft/world/phys/Vec3;")
    )
    private static Vec3 anteCarUsesRawCameraPos(Camera camera) {
        final Vec3 pos = ((CameraAccessor) camera).anete$getPosition();

        if (!ClientConfig.enableRolling || !ClientConfig.enableCameraInertia) return pos;
        return pos.subtract(
                CameraInertia.getSmoothOffX(),
                CameraInertia.getSmoothOffY(),
                CameraInertia.getSmoothOffZ());
    }

    @Inject(at = @At("TAIL"),
            method = "render(Lmtr/entity/EntitySeat;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V")
    private static void renderTail(EntitySeat entity, float tickDelta, PoseStack matrices, MultiBufferSource vertexConsumers, CallbackInfo ci) {
        if (!ShadersModHandler.isRenderingShadowPass()) {
            Rolling.update();
        }

        cn.zbx1425.mtrsteamloco.render.ViewBobbingGuard.tick();

        Minecraft.getInstance().level.getProfiler().popPush("NTERailwayData");
        Matrix4f viewMatrix = new Matrix4f(matrices.last().pose());

        if (!ShadersModHandler.isRenderingShadowPass()) {
            RenderSpace.update(viewMatrix, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        }
        MainClient.railRenderDispatcher.prepareDraw();
        if (ClientConfig.getRailRenderLevel() >= 2) {
            GlStateTracker.capture();
            MainClient.railRenderDispatcher.drawRails(Minecraft.getInstance().level, MainClient.drawScheduler, viewMatrix);
            MainClient.drawScheduler.commitRaw(MainClient.drawContext);

            GlStateTracker.restore();
            if (Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes() && !Minecraft.getInstance().showOnlyReducedInfo()) {
                MainClient.railRenderDispatcher.drawBoundingBoxes(matrices, vertexConsumers.getBuffer(RenderType.lines()));
            }

            MainClient.railRenderDispatcher.drawRailNodes(Minecraft.getInstance().level, MainClient.drawScheduler, viewMatrix);
        }

        BlockEntityEyeCandyRenderer.commit(matrices, vertexConsumers);
        BlockEntityDirectNodeRenderer.commit(matrices, vertexConsumers);

        MainClient.drawContext.drawWithBlaze = !ClientConfig.useRenderOptimization();
        MainClient.drawContext.sortTranslucentFaces = ClientConfig.translucentSort;
        BufferSourceProxy vertexConsumersProxy = new BufferSourceProxy(vertexConsumers);
        MainClient.drawScheduler.commit(vertexConsumersProxy, MainClient.drawContext);
        vertexConsumersProxy.commit();

        if (Minecraft.getInstance().player != null && RailRenderDispatcher.isHoldingBrush) {
            RailPicker.pick();
            RailPicker.render(matrices, vertexConsumers);
            RailDistanceRenderer.render(matrices, vertexConsumers);
        } else {
            RailPicker.pickedRail = null;
        }

        ScriptContextManager.disposeDeadContexts();
    }

    @Shadow(remap = false)
    private static void renderRailStandard(Level world, Rail rail, float yOffset, boolean renderColors, float railWidth) {
        throw new IllegalStateException("Mixin failed to apply");
    }

    @Inject(at = @At("HEAD"), cancellable = true,
            method = "renderRailStandard(Lnet/minecraft/world/level/Level;Lmtr/data/Rail;FZFLjava/lang/String;FFFF)V")
    private static void onRenderRailStandard(Level world, Rail rail, float yOffset, boolean renderColors, float railWidth, String texture, float u1, float v1, float u2, float v2, CallbackInfo ci) {
        if (ClientConfig.getRailRenderLevel() == 0) {
            ci.cancel();
            return;
        }
        if (ClientConfig.getRailRenderLevel() >= 2) {
            boolean railAccepted = MainClient.railRenderDispatcher.registerRail(rail);
            if (railAccepted) ci.cancel();
        }
    }

    // Camera relative patches
    @Redirect(method = "lambda$render$5", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(DDD)V", ordinal = 0))
    private static void renderLiftTranslate(PoseStack instance, double x, double y, double z, LiftClient lift) {
        if (!ClientConfig.precisionFix) {
            instance.translate(x, y, z);
            return;
        }
        if (lift.getViewOffset() != null) {
            instance.translate(x, y, z);
            return;
        }

        var cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        instance.translate(x - cameraPos.x(), y - cameraPos.y(), z - cameraPos.z());
        LiftRenderPrecisionCompat.markHandled();
    }

    private static void hante$drawRailQuad(PoseStack matrices, VertexConsumer vertexConsumer, boolean arrow,
                                           float[] v, Direction facing, int color, int light) {
        if (FangsuRailTiltCompat.drawTiltedQuad(matrices, vertexConsumer, arrow, v, facing, color, light)) return;
        IDrawing.drawTexture(matrices, vertexConsumer,
                v[0], v[1], v[2], v[3], v[4], v[5],
                v[6], v[7], v[8], v[9], v[10], v[11],
                v[12], v[13], v[14], v[15], facing, color, light);
    }

    @Redirect(method = "lambda$renderRailStandard$16", at = @At(value = "INVOKE", target = "Lmtr/client/IDrawing;drawTexture(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFFFFFFFFFFFFFLnet/minecraft/core/Direction;II)V", ordinal = 0))
    private static void renderRailStandardDrawTextureLambda16A(
            PoseStack matrices, VertexConsumer vertexConsumer,
            float x1o, float y1o, float z1o, float x2o, float y2o, float z2o, float x3o, float y3o, float z3o, float x4o, float y4o, float z4o, float u1, float v1, float u2, float v2, Direction facing, int color, int light,
            double x1, double y1, float yOffset, double z1, double x2, double z2, double x3, double y2, double z3, double x4, double z4
    ) {
        if (!ClientConfig.precisionFix) {
            hante$drawRailQuad(matrices, vertexConsumer, false,
                    new float[] { x1o, y1o, z1o, x2o, y2o, z2o, x3o, y3o, z3o, x4o, y4o, z4o, u1, v1, u2, v2 }, facing, color, light);
            return;
        }
        var cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        hante$drawRailQuad(matrices, vertexConsumer, false, new float[] {
                (float) (x1 - cameraPos.x()),
                (float) (y1 + yOffset - cameraPos.y()),
                (float) (z1 - cameraPos.z()),
                (float) (x2 - cameraPos.x()),
                (float) (y1 + yOffset + 0.003125F - cameraPos.y()),
                (float) (z2 - cameraPos.z()),
                (float) (x3 - cameraPos.x()),
                (float) (y2 + yOffset - cameraPos.y()),
                (float) (z3 - cameraPos.z()),
                (float) (x4 - cameraPos.x()),
                (float) (y2 + yOffset + 0.003125F - cameraPos.y()),
                (float) (z4 - cameraPos.z()),
                u1, v1, u2, v2
        }, facing, color, light);
    }

    @Redirect(method = "lambda$renderRailStandard$16", at = @At(value = "INVOKE", target = "Lmtr/client/IDrawing;drawTexture(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFFFFFFFFFFFFFLnet/minecraft/core/Direction;II)V", ordinal = 1))
    private static void renderRailStandardDrawTextureLambda16B(
            PoseStack matrices, VertexConsumer vertexConsumer,
            float x1o, float y1o, float z1o, float x2o, float y2o, float z2o, float x3o, float y3o, float z3o, float x4o, float y4o, float z4o, float u1, float v1, float u2, float v2, Direction facing, int color, int light,
            double x1, double y1, float yOffset, double z1, double x2, double z2, double x3, double y2, double z3, double x4, double z4
    ) {
        if (!ClientConfig.precisionFix) {
            hante$drawRailQuad(matrices, vertexConsumer, false,
                    new float[] { x1o, y1o, z1o, x2o, y2o, z2o, x3o, y3o, z3o, x4o, y4o, z4o, u1, v1, u2, v2 }, facing, color, light);
            return;
        }
        var cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        hante$drawRailQuad(matrices, vertexConsumer, false, new float[] {
                (float) (x2 - cameraPos.x()),
                (float) (y1 + yOffset + 0.003125F - cameraPos.y()),
                (float) (z2 - cameraPos.z()),
                (float) (x1 - cameraPos.x()),
                (float) (y1 + yOffset - cameraPos.y()),
                (float) (z1 - cameraPos.z()),
                (float) (x4 - cameraPos.x()),
                (float) (y2 + yOffset + 0.003125F - cameraPos.y()),
                (float) (z4 - cameraPos.z()),
                (float) (x3 - cameraPos.x()),
                (float) (y2 + yOffset - cameraPos.y()),
                (float) (z3 - cameraPos.z()),
                u1, v1, u2, v2
        }, facing, color, light);
    }

    @Redirect(method = "lambda$renderRailStandard$15", at = @At(value = "INVOKE", target = "Lmtr/client/IDrawing;drawTexture(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFFFFFFFFFFFFFLnet/minecraft/core/Direction;II)V", ordinal = 0))
    private static void renderRailStandardDrawTextureLambda15A(
            PoseStack matrices, VertexConsumer vertexConsumer,
            float x1o, float y1o, float z1o, float x2o, float y2o, float z2o, float x3o, float y3o, float z3o, float x4o, float y4o, float z4o, float u1, float v1, float u2, float v2, Direction facing, int color, int light,
            double x1, double y1, float yOffset, double z1, double x2, double z2, double x3, double y2, double z3, double x4, double z4
    ) {
        if (!ClientConfig.precisionFix) {
            hante$drawRailQuad(matrices, vertexConsumer, true,
                    new float[] { x1o, y1o, z1o, x2o, y2o, z2o, x3o, y3o, z3o, x4o, y4o, z4o, u1, v1, u2, v2 }, facing, color, light);
            return;
        }
        var cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        hante$drawRailQuad(matrices, vertexConsumer, true, new float[] {
                (float) (x1 - cameraPos.x()),
                (float) (y1 + yOffset - cameraPos.y()),
                (float) (z1 - cameraPos.z()),
                (float) (x2 - cameraPos.x()),
                (float) (y1 + yOffset + 0.003125F - cameraPos.y()),
                (float) (z2 - cameraPos.z()),
                (float) (x3 - cameraPos.x()),
                (float) (y2 + yOffset - cameraPos.y()),
                (float) (z3 - cameraPos.z()),
                (float) (x4 - cameraPos.x()),
                (float) (y2 + yOffset + 0.003125F - cameraPos.y()),
                (float) (z4 - cameraPos.z()),
                u1, v1, u2, v2
        }, facing, color, light);
    }

    @Redirect(method = "lambda$renderRailStandard$15", at = @At(value = "INVOKE", target = "Lmtr/client/IDrawing;drawTexture(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFFFFFFFFFFFFFLnet/minecraft/core/Direction;II)V", ordinal = 1))
    private static void renderRailStandardDrawTextureLambda15B(
            PoseStack matrices, VertexConsumer vertexConsumer,
            float x1o, float y1o, float z1o, float x2o, float y2o, float z2o, float x3o, float y3o, float z3o, float x4o, float y4o, float z4o, float u1, float v1, float u2, float v2, Direction facing, int color, int light,
            double x1, double y1, float yOffset, double z1, double x2, double z2, double x3, double y2, double z3, double x4, double z4
    ) {
        if (!ClientConfig.precisionFix) {
            hante$drawRailQuad(matrices, vertexConsumer, true,
                    new float[] { x1o, y1o, z1o, x2o, y2o, z2o, x3o, y3o, z3o, x4o, y4o, z4o, u1, v1, u2, v2 }, facing, color, light);
            return;
        }
        var cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        hante$drawRailQuad(matrices, vertexConsumer, true, new float[] {
                (float) (x2 - cameraPos.x()),
                (float) (y1 + yOffset + 0.003125F - cameraPos.y()),
                (float) (z2 - cameraPos.z()),
                (float) (x1 - cameraPos.x()),
                (float) (y1 + yOffset - cameraPos.y()),
                (float) (z1 - cameraPos.z()),
                (float) (x4 - cameraPos.x()),
                (float) (y2 + yOffset + 0.003125F - cameraPos.y()),
                (float) (z4 - cameraPos.z()),
                (float) (x3 - cameraPos.x()),
                (float) (y2 + yOffset - cameraPos.y()),
                (float) (z3 - cameraPos.z()),
                u1, v1, u2, v2
        }, facing, color, light);
    }

    @Redirect(method = "lambda$renderSignalsStandard$18", at = @At(value = "INVOKE", target = "Lmtr/client/IDrawing;drawTexture(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFFFFFFFFFFFFFLnet/minecraft/core/Direction;II)V", ordinal = 0))
    private static void renderSignalsStandard0(
            PoseStack matrices, VertexConsumer vertexConsumer, float x1o, float y1o, float z1o, float x2o, float y2o, float z2o, float x3o, float y3o, float z3o, float x4o, float y4o, float z4o, float u1, float v1, float u2, float v2, Direction facing, int color, int light,
            int maxRailDistance, boolean shouldGlow, Level world, PoseStack matrices2, VertexConsumer vertexConsumer2, float u1b, float u2b, int color2,
            double x1, double z1, double x2, double z2, double x3, double z3, double x4, double z4, double y1, double y2
    ) {
        if (!ClientConfig.precisionFix) {
            IDrawing.drawTexture(matrices, vertexConsumer, x1o, y1o, z1o, x2o, y2o, z2o, x3o, y3o, z3o, x4o, y4o, z4o, u1, v1, u2, v2, facing, color, light);
            return;
        }
        var cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();

        IDrawing.drawTexture(
                matrices,
                vertexConsumer,
                (float) (x1 - cameraPos.x()),
                (float) (y1 - cameraPos.y()),
                (float) (z1 - cameraPos.z()),
                (float) (x2 - cameraPos.x()),
                (float) (y1 + 0.003125F - cameraPos.y()),
                (float) (z2 - cameraPos.z()),
                (float) (x3 - cameraPos.x()),
                (float) (y2 - cameraPos.y()),
                (float) (z3 - cameraPos.z()),
                (float) (x4 - cameraPos.x()),
                (float) (y2 + 0.003125F - cameraPos.y()),
                (float) (z4 - cameraPos.z()),
                u1,
                v1,
                u2,
                v2,
                facing,
                color,
                light
        );
    }

    @Redirect(method = "lambda$renderSignalsStandard$18", at = @At(value = "INVOKE", target = "Lmtr/client/IDrawing;drawTexture(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFFFFFFFFFFFFFLnet/minecraft/core/Direction;II)V", ordinal = 1))
    private static void renderSignalsStandard1(
            PoseStack matrices, VertexConsumer vertexConsumer, float x1o, float y1o, float z1o, float x2o, float y2o, float z2o, float x3o, float y3o, float z3o, float x4o, float y4o, float z4o, float u1, float v1, float u2, float v2, Direction facing, int color, int light,
            int maxRailDistance, boolean shouldGlow, Level world, PoseStack matrices2, VertexConsumer vertexConsumer2, float u1b, float u2b, int color2,
            double x1, double z1, double x2, double z2, double x3, double z3, double x4, double z4, double y1, double y2
    ) {
        if (!ClientConfig.precisionFix) {
            IDrawing.drawTexture(matrices, vertexConsumer, x1o, y1o, z1o, x2o, y2o, z2o, x3o, y3o, z3o, x4o, y4o, z4o, u1, v1, u2, v2, facing, color, light);
            return;
        }
        var cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();

        IDrawing.drawTexture(
                matrices,
                vertexConsumer,
                (float) (x4 - cameraPos.x()),
                (float) (y2 + 0.003125F - cameraPos.y()),
                (float) (z4 - cameraPos.z()),
                (float) (x3 - cameraPos.x()),
                (float) (y2 - cameraPos.y()),
                (float) (z3 - cameraPos.z()),
                (float) (x2 - cameraPos.x()),
                (float) (y1 + 0.003125F - cameraPos.y()),
                (float) (z2 - cameraPos.z()),
                (float) (x1 - cameraPos.x()),
                (float) (y1 - cameraPos.y()),
                (float) (z1 - cameraPos.z()),
                u1,
                v1,
                u2,
                v2,
                facing,
                color,
                light
        );
    }

    @Inject(method = "shouldNotRender(Lnet/minecraft/core/BlockPos;ILnet/minecraft/core/Direction;)Z", at = @At("HEAD"), cancellable = true)
    private static void shouldNotRender(BlockPos pos, int maxDistance, Direction facing, CallbackInfoReturnable<Boolean> cir) {
        if (CatenaryWorkaround.isRender()) {
            cir.setReturnValue(false);
        }
    }
}
