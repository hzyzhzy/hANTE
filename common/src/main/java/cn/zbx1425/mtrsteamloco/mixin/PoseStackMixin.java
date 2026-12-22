package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.render.rail.RailChunkBase;
import cn.zbx1425.mtrsteamloco.util.LiftRenderPrecisionCompat;
import cn.zbx1425.mtrsteamloco.util.QueuedRenderPrecisionCompat;
import cn.zbx1425.sowcer.math.Matrix4f;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PoseStack.class)
public class PoseStackMixin {
    @Inject(method = "translate(DDD)V", at = @At("HEAD"), cancellable = true)
    private void hante$preciseQueuedTranslate(double x, double y, double z, CallbackInfo ci) {
        if (!QueuedRenderPrecisionCompat.consumeWorldTranslate()
                && !LiftRenderPrecisionCompat.consumeWorldTranslate()) return;
        try {
            Vec3 cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            PoseStack self = (PoseStack) (Object) this;
            RailChunkBase.addCameraRelativeTranslation(
                    new Matrix4f(self.last().pose()),
                    x - cameraPos.x(), y - cameraPos.y(), z - cameraPos.z());
            ci.cancel();
        } catch (Throwable ignored) {
            // Leave the original translation in place if camera space is unavailable.
        }
    }
}
