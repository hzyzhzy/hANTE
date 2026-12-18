package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.data.Rolling;
import cn.zbx1425.mtrsteamloco.data.Rolling.Rotation;
import cn.zbx1425.mtrsteamloco.data.VehicleRidingClientExtraSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import mtr.data.VehicleRidingClient;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VehicleRidingClient.class)
public abstract class VehicleRidingClientMixin implements VehicleRidingClientExtraSupplier {
    private float[] roll = new float[0];

    private boolean rollLogged = false;

    private Vec3[] positions;

    private boolean reversed;

    @Override
    public float getRoll(int index) {
        if (index >= roll.length || index < 0) return 0;
        return roll[index];
    }

    @Override
    public void setRoll(float[] roll) {
        if (!rollLogged) {
            rollLogged = true;
            final StringBuilder sb = new StringBuilder();
            for (float v : roll) sb.append(String.format("%.2f ", v));
            cn.zbx1425.mtrsteamloco.Main.LOGGER.info(
                    "[ANTE-Roll] setRoll 已调用，共 " + roll.length + " 节车厢的滚转角: [" + sb.toString().trim() + "]");
        }
        this.roll = roll;
    }

    @Override
    public void setPositions(Vec3[] positions) {
        this.positions = positions;
    }

    @Override
    public void setReversed(boolean reversed) {
        this.reversed = reversed;
    }

    @Shadow(remap = false) private Map<UUID, Float> percentagesZ;
    @Shadow(remap = false) private Set<UUID> ridingEntities;
    @Shadow(remap = false) private Map<UUID, Float> percentagesX;
    @Shadow(remap = false) private Map<UUID, Float> newPercentagesX;
    @Shadow(remap = false) private Map<UUID, Float> newPercentagesZ;

    @Override
    public void removeRider(UUID uuid) {
        if (ridingEntities != null) ridingEntities.remove(uuid);
        if (percentagesX != null) percentagesX.remove(uuid);
        if (percentagesZ != null) percentagesZ.remove(uuid);
        if (newPercentagesX != null) newPercentagesX.remove(uuid);
        if (newPercentagesZ != null) newPercentagesZ.remove(uuid);
    }

    @Inject(method = "setOffsets", at = @At("TAIL"), remap = false)
    public void voxy$captureRotationForCamera(
            UUID uuid, double x, double y, double z, float yaw, float pitch,
            double length, int width, boolean doorLeftOpen, boolean doorRightOpen,
            boolean hasPitchAscending, boolean hasPitchDescending,
            float riderOffset, float riderOffsetDismounting,
            boolean shouldSetOffset, boolean shouldSetYaw,
            Runnable clientPlayerCallback, CallbackInfo ci) {
        final LocalPlayer fixPlayer = Minecraft.getInstance().player;
        if (fixPlayer != null) {
            fixPlayer.xo = fixPlayer.getX();
            fixPlayer.yo = fixPlayer.getY();
            fixPlayer.zo = fixPlayer.getZ();
        }

        if (!ClientConfig.enableRolling) return;
        if (positions == null || positions.length < 2) return;
        if (percentagesZ == null) return;

        final LocalPlayer clientPlayer = Minecraft.getInstance().player;
        if (clientPlayer == null) return;
        if (!uuid.equals(clientPlayer.getUUID())) return;

        final Float pctZ = percentagesZ.get(uuid);
        if (pctZ == null) return;

        final int ridingCar = Mth.clamp((int) Math.floor(pctZ), 0, positions.length - 2);

        final float effectivePitch = (pitch < 0 ? hasPitchAscending : hasPitchDescending) ? pitch : 0.0f;

        Rolling.setRotation(new Rotation(
                x, y, z,
                yaw,
                effectivePitch,
                getRoll(ridingCar),
                reversed));
    }
}
