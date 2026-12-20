package cn.zbx1425.mtrsteamloco.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.util.Mth;
import cn.zbx1425.sowcer.math.Vector3f;
import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.data.CameraInertia;
import cn.zbx1425.mtrsteamloco.render.ShadersModHandler;
import cn.zbx1425.mtrsteamloco.data.Rolling;
#if MC_VERSION >= "11903"
import org.joml.Quaternionf;
#endif

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow public abstract void setPosition(Vec3 p_90582_);
    @Shadow protected abstract Vec3 getPosition();
    @Shadow private float eyeHeight;
    @Shadow private float eyeHeightOld;
#if MC_VERSION >= "11903"
    @Shadow @Final private Quaternionf rotation;

    @Shadow public abstract org.joml.Vector3f getUpVector();
    @Shadow public abstract org.joml.Vector3f getLeftVector();
#endif

    @Inject(method = "setRotation(FF)V", at = @At("RETURN"))
    private void anteApplyRollToCamera(float yaw, float pitch, CallbackInfo ci) {
    }

    private static final float WORLD_OFFSET_SCALE = 2.0f;

    @Inject(
        method = "setup",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;setPosition(DDD)V",
            ordinal = 0,
            shift = At.Shift.AFTER
        )
    )
    private void injectSetup(BlockGetter p_90576_, Entity p_90577_, boolean p_90578_, boolean p_90579_, float p_90580_, CallbackInfo ci) {
        if (!ClientConfig.enableRolling) return;

        final float eyeHeight = (float) Mth.lerp(p_90580_, this.eyeHeightOld, this.eyeHeight);

        Rolling.update();

        final Vec3 rawPos = getPosition();
        Rolling.diagSetupCamX = (float) rawPos.x;
        Rolling.diagSetupCamY = (float) rawPos.y;
        Rolling.diagSetupCamZ = (float) rawPos.z;
        Rolling.diagSetupNanos = System.nanoTime();

        Vec3 pos = Rolling.applyRolling(rawPos, eyeHeight);
        CameraInertia.apply();

        if (ClientConfig.enableCameraInertia) {
            final float ox = CameraInertia.getSmoothOffX() * WORLD_OFFSET_SCALE;
            final float oy = CameraInertia.getSmoothOffY() * WORLD_OFFSET_SCALE;
            final float oz = CameraInertia.getSmoothOffZ() * WORLD_OFFSET_SCALE;
            if (ox != 0.0f || oy != 0.0f || oz != 0.0f) {
                pos = new Vec3(pos.x + ox, pos.y + oy, pos.z + oz);
            }
        }
        // Keep vanilla's double-precision camera position when no offset is active.
        if (pos.x != rawPos.x || pos.y != rawPos.y || pos.z != rawPos.z) {
            setPosition(pos);
        }
    }
}
