package cn.zbx1425.mtrsteamloco.render;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.Main;
import cn.zbx1425.mtrsteamloco.render.rail.RailChunkBase;
import cn.zbx1425.sowcer.math.Matrix4f;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

public final class RenderSpace {
    private static boolean hostCameraBakedIn = true;

    static {
        try {
            Class.forName("mtr.render.RenderTrains").getDeclaredField("renderCameraPos");
            Main.LOGGER.info("ANTE render space: host RenderTrains has renderCameraPos -> YMTR with distance-fix");
        } catch (Throwable t) {
            Main.LOGGER.info("ANTE render space: host RenderTrains has NO renderCameraPos -> stock-style MTR");
        }
    }

    private RenderSpace() { }

    public static void update(Matrix4f viewMatrix, Vec3 cameraPos) {
        if (cameraPos.lengthSqr() < 256.0 * 256.0) {
            setHostCameraBakedIn(true);
            return;
        }
        setHostCameraBakedIn(RailChunkBase.isCameraBakedIn(viewMatrix, cameraPos));
    }

    private static void setHostCameraBakedIn(boolean value) {
        if (hostCameraBakedIn != value) {
            Main.LOGGER.info("ANTE render space: host pose stack {} camera translation",
                    value ? "includes" : "does NOT include");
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
            return RailChunkBase.cameraRelativeMatrix(viewPose, -cam.x, -cam.y, -cam.z);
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
