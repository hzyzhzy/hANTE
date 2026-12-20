package cn.zbx1425.mtrsteamloco.render;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.Main;
import cn.zbx1425.mtrsteamloco.render.rail.RailChunkBase;
import cn.zbx1425.sowcer.math.Matrix4f;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

public final class RenderSpace {
    private static boolean hostCameraBakedIn = true;

    private RenderSpace() { }

    public static void update(Matrix4f viewMatrix, Vec3 cameraPos) {
        if (!ClientConfig.precisionFix) {
            setHostCameraBakedIn(true);
            return;
        }
        // RenderTrainsMixin cancels the host's baked camera translation and the stock MTR
        // renderers are patched to subtract the camera in double precision. ANTE renderers
        // therefore always work against a world-origin pose stack in this mode.
        setHostCameraBakedIn(false);
    }

    private static void setHostCameraBakedIn(boolean value) {
        if (hostCameraBakedIn != value) {
            Main.LOGGER.info("ANTE render space: {}",
                    value ? "legacy host-baked camera translation" : "MTR34 camera-relative pipeline active");
        }
        hostCameraBakedIn = value;
    }

    public static boolean isHostCameraBakedIn() {
        return hostCameraBakedIn;
    }

    public static Matrix4f normalizeView(Matrix4f viewPose) {
        if (!ClientConfig.precisionFix || hostCameraBakedIn) return viewPose;
        try {
            Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            Matrix4f result = viewPose.copy();
            RailChunkBase.addCameraRelativeTranslation(result, -cam.x, -cam.y, -cam.z);
            return result;
        } catch (Throwable t) {
            Main.LOGGER.error("ANTE render space: normalizeView failed, falling back", t);
            return viewPose;
        }
    }

    public static Vec3 worldShift() {
        if (!ClientConfig.precisionFix || hostCameraBakedIn) return Vec3.ZERO;
        try {
            return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().scale(-1.0);
        } catch (Throwable t) {
            return Vec3.ZERO;
        }
    }
}
