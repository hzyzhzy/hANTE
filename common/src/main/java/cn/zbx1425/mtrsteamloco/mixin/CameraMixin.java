package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.data.Rolling;
import cn.zbx1425.mtrsteamloco.gui.RailMoveToolScreen;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
#if MC_VERSION >= "11903"
import org.joml.Quaternionf;
#else
import com.mojang.math.Quaternion;
#endif

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Upstream ANTE 1.1.1 rolling: rotate the camera's eye arm around the rider
 * reference and compose the roll quaternion into the camera rotation.
 *
 * The world position stays in double precision when rolling is inactive so
 * hANTE's far-coordinate precision is not lost to a Vector3f round trip.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow public abstract void setPosition(Vec3 p_90582_);
    @Shadow public abstract void setRotation(float pYaw, float pPitch);
    @Shadow protected abstract Vec3 getPosition();
    @Shadow private float eyeHeight;
    @Shadow private float eyeHeightOld;
#if MC_VERSION >= "11903"
    @Shadow @Final private Quaternionf rotation;
    @Unique private Quaternionf roll = new Quaternionf(0.0F, 0.0F, 0.0F, 1.0F);
#else
    @Shadow private Quaternion rotation;
    @Unique private Quaternion roll = new Quaternion(0.0F, 0.0F, 0.0F, 1.0F);
#endif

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
        if (RailMoveToolScreen.isCameraActive()) {
            #if MC_VERSION >= "11903"
            roll = new Quaternionf(0.0F, 0.0F, 0.0F, 1.0F);
            #else
            roll = new Quaternion(0.0F, 0.0F, 0.0F, 1.0F);
            #endif
            return;
        }
        // Re-anchor only the eye arm along the carbody's tilted normal. MTR
        // already placed the rider's feet around the carbody pivot; leaving
        // vanilla world-up eyeHeight here makes the head sit on a horizontal
        // slab and poke through the roof/floor at the car ends on grades.
        final float eyeHeight = (float) Mth.lerp(p_90580_, this.eyeHeightOld, this.eyeHeight);
        final Vec3 rawPos = getPosition();
        final Vec3 anchored = Rolling.applyRolling(rawPos, eyeHeight);
        if (anchored.x != rawPos.x || anchored.y != rawPos.y || anchored.z != rawPos.z) {
            setPosition(anchored);
        }
        // Orientation is a separate reusable quaternion copied into our field.
        roll = Rolling.getRollQuaternion();
    }

    @Inject(method = "setup", at = @At("RETURN"))
    private void hante$applyRailMoveCamera(BlockGetter level, Entity entity, boolean detached, boolean thirdPersonReverse,
                                           float partialTick, CallbackInfo ci) {
        if (!RailMoveToolScreen.isCameraActive()) return;
        setPosition(RailMoveToolScreen.cameraPosition());
        #if MC_VERSION >= "11903"
        roll = new Quaternionf(0.0F, 0.0F, 0.0F, 1.0F);
        #else
        roll = new Quaternion(0.0F, 0.0F, 0.0F, 1.0F);
        #endif
        setRotation(RailMoveToolScreen.cameraYaw(), RailMoveToolScreen.cameraPitch());
    }

#if MC_VERSION >= "11903"
    @Inject(
        method = "setRotation",
        at = @At(
            value = "INVOKE",
            target = "Lorg/joml/Quaternionf;rotationYXZ(FFF)Lorg/joml/Quaternionf;",
            ordinal = 0,
            shift = At.Shift.AFTER,
            remap = false
        )
    )
    private void injectSetRotation(float p_90573_, float p_90574_, CallbackInfo ci) {
        rotation.mul(roll);
    }
#else
    @Inject(
        method = "setRotation",
        at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/math/Quaternion;set(FFFF)V",
            ordinal = 0,
            shift = At.Shift.AFTER
        )
    )
    private void injectSetRotation(float p_90573_, float p_90574_, CallbackInfo ci) {
        rotation.mul(roll);
    }
#endif
}
