package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.data.Rolling;
import cn.zbx1425.mtrsteamloco.data.TrainHunting;
import cn.zbx1425.mtrsteamloco.data.VehicleRidingClientExtraSupplier;
import cn.zbx1425.sowcer.math.Matrix4f;
import cn.zbx1425.sowcer.math.PoseStackUtil;
import cn.zbx1425.sowcer.math.Vector3f;
import com.mojang.blaze3d.vertex.PoseStack;
import mtr.client.ClientData;
import mtr.MTRClient;
import mtr.data.VehicleRidingClient;
import mtr.mappings.Utilities;
import mtr.packet.PacketTrainDataGuiClient;
import mtr.render.RenderTrains;
import mtr.render.TrainRendererBase;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import cn.zbx1425.mtrsteamloco.ClientConfig;

/**
 * Riding placement/render ported from ANTE DEV-1307 (the fix the user verified).
 * Matrix order RY(yaw) * RX(-effectivePitch) * RZ(stockRoll) is load-bearing.
 * hANTE hunting is deliberately NOT written into physical offsets here; it is
 * layered onto camera orientation only so new sway cannot break rail inversion.
 */
@Mixin(VehicleRidingClient.class)
public abstract class VehicleRidingClientMixin implements VehicleRidingClientExtraSupplier {
    private float[] roll = new float[0];
    private Vec3[] positions;
    private boolean reversed;
    private boolean hasPitchAscending, hasPitchDescending;
    @Unique private Rolling.Rotation prevRotation = Rolling.Rotation.IDENTITY;
    @Unique private final Map<UUID, Float> prevYaw = new HashMap<>();
    @Unique private final Map<UUID, Float> prevPitch = new HashMap<>();
    @Unique private final Map<UUID, Vec3> hante$publishedRiderPositions = new HashMap<>();

    @Shadow(remap = false) private float clientPrevYaw;
    @Shadow(remap = false) private double lastSentX, lastSentY, lastSentZ;
    @Shadow(remap = false) private float lastSentTicks;
    @Shadow(remap = false) private java.util.List<Double> offset;
    @Shadow(remap = false) private Map<UUID, Float> percentagesX, percentagesZ, newPercentagesX, newPercentagesZ;
    @Shadow(remap = false) private Map<UUID, Vec3> riderPositions;
    @Shadow(remap = false) private Set<UUID> ridingEntities;
    @Shadow(remap = false) private Vec3 getViewOffset() { throw new AssertionError(); }

    @Override public float getRoll(int index) { return index >= 0 && index < roll.length ? roll[index] : 0F; }
    @Override public void setRoll(float[] rolls) { this.roll = rolls == null ? new float[0] : rolls; }
    @Override public void setPositions(Vec3[] value) { this.positions = value; }
    @Override public void setReversed(boolean value) { this.reversed = value; }
    @Override public boolean isRider(UUID uuid) { return ridingEntities != null && ridingEntities.contains(uuid); }
    @Override public void removeRider(UUID uuid) {
        hante$publishedRiderPositions.remove(uuid);
        if (ridingEntities != null) ridingEntities.remove(uuid);
        if (percentagesX != null) percentagesX.remove(uuid);
        if (percentagesZ != null) percentagesZ.remove(uuid);
        if (newPercentagesX != null) newPercentagesX.remove(uuid);
        if (newPercentagesZ != null) newPercentagesZ.remove(uuid);
    }

    private static double getValueFromPercentage(double percentage, double total) {
        return (percentage - 0.5) * total;
    }

    @Inject(method = "renderPlayerAndGetOffset", remap = false, at = @At("HEAD"), cancellable = true)
    private void onRenderPlayerAndGetOffset(CallbackInfoReturnable<Vec3> cir) {
        if (positions == null) return;
        final boolean noOffset = offset.isEmpty();
        final LocalPlayer client = Minecraft.getInstance().player;
        if (ridingEntities != null) {
            hante$publishedRiderPositions.keySet().removeIf(uuid -> !ridingEntities.contains(uuid));
        }
        if (Boolean.getBoolean("hante.debugStoppedRiders") && (hanteDebugCounter++ % 120 == 0)) {
            cn.zbx1425.mtrsteamloco.Main.LOGGER.info("[hANTE][stoppedRider] cache={} mtr={} riding={} noOffset={} detached={}",
                    hante$publishedRiderPositions.size(), riderPositions.size(),
                    ridingEntities == null ? -1 : ridingEntities.size(), noOffset,
                    Minecraft.getInstance().options.getCameraType() != net.minecraft.client.CameraType.FIRST_PERSON);
        }
        hante$publishedRiderPositions.forEach((uuid, position) -> {
            if (client != null && uuid.equals(client.getUUID())) Rolling.setRotation(prevRotation);
            if (noOffset) {
                // An empty MTR offset list means stopped/boarding. The native renderer
                // handles that camera-relative branch; our rolling path assumes the
                // non-null viewOffset used while moving and otherwise translates the
                // absolute world position a second time, putting the model off-screen.
                TrainRendererBaseAccessor.invokeRenderRidingPlayer(getViewOffset(), uuid, position);
            } else {
                renderRidingPlayerObserved(getViewOffset(), uuid,
                        position.subtract(offset.get(0), offset.get(1), offset.get(2)));
            }
        });
        cir.setReturnValue(noOffset ? Vec3.ZERO : new Vec3(offset.get(0), offset.get(1), offset.get(2)));
        cir.cancel();
    }
    @Unique private static int hanteDebugCounter;

    @Inject(method = "setOffsets", remap = false, at = @At("HEAD"), cancellable = true)
    public void setOffsets(UUID uuid, double x, double y, double z, float yaw, float pitch,
                           double length, int width, boolean doorLeftOpen, boolean doorRightOpen,
                           boolean pitchAscending, boolean pitchDescending,
                           float riderOffset, float riderOffsetDismounting,
                           boolean shouldSetOffset, boolean shouldSetYaw,
                           Runnable clientPlayerCallback, CallbackInfo ci) {
        if (positions == null) return;
        prevYaw.put(uuid, yaw); prevPitch.put(uuid, pitch);
        hasPitchAscending = pitchAscending; hasPitchDescending = pitchDescending;
        final LocalPlayer client = Minecraft.getInstance().player;
        if (client == null) return;
        final boolean self = uuid.equals(client.getUUID());
        final double percentageX = getValueFromPercentage(percentagesX.get(uuid), width);
        final float riderY = doorLeftOpen && percentageX < 0 || doorRightOpen && percentageX > 1
                ? riderOffsetDismounting : riderOffset;
        final int car = Mth.clamp((int) Math.floor(percentagesZ.get(uuid)), 0, positions.length - 2);
        // DEV-1307 exact order/signs. Do not reorder these transforms.
        Matrix4f mat = new Matrix4f();
        mat.rotateY(yaw);
        mat.rotateX((pitch < 0 ? pitchAscending : pitchDescending) ? -pitch : 0F);
        mat.translate(0F, -1F, 0F);
        mat.rotateZ((reversed ? 1 : -1) * getRoll(car));
        mat.translate(0F, 1F, 0F);
        Vector3f playerOff = new Vector3f((float) percentageX, riderY,
                (float) getValueFromPercentage(Mth.frac(percentagesZ.get(uuid)), length));
        Vector3f vect = mat.transform(playerOff);
        Vec3 playerOffset = vect.toVec3();
        ClientData.updatePlayerRidingOffset(uuid);
        final Vec3 publishedPosition = playerOffset.add(x, y, z);
        riderPositions.put(uuid, publishedPosition);
        hante$publishedRiderPositions.put(uuid, publishedPosition);
        if (self) {
            final TrainHunting.Visual cameraSway = TrainHunting.getRiderView();
            final boolean followSway = ClientConfig.enableHuntingCamera && !cameraSway.isZero();
            final float cameraDirection = reversed ? -1F : 1F;
            prevRotation = new Rolling.Rotation(x, y, z, yaw,
                    (pitch < 0 ? pitchAscending : pitchDescending) ? pitch : 0F,
                    getRoll(car), reversed,
                    followSway ? (float) cameraSway.cameraYaw : 0F,
                    followSway ? (float) cameraSway.cameraPitch * cameraDirection : 0F,
                    followSway ? (float) cameraSway.cameraRoll * cameraDirection : 0F,
                    followSway ? (float) cameraSway.cameraLateral * cameraDirection : 0F,
                    followSway ? (float) cameraSway.cameraVertical : 0F,
                    followSway ? (float) cameraSway.cameraLongitudinal * cameraDirection : 0F);
            final double moveX = x + playerOffset.x, moveY = y + playerOffset.y, moveZ = z + playerOffset.z;
            final boolean movePlayer;
            if (MTRClient.isVivecraft()) {
                final Entity vehicle = client.getVehicle();
                if (vehicle instanceof mtr.entity.EntitySeat) {
                    ((mtr.entity.EntitySeat) vehicle).setPosByTrain(moveX, moveY, moveZ);
                    movePlayer = false;
                } else movePlayer = true;
                final float tempX = percentagesX.get(uuid);
                final boolean doorOpen = doorLeftOpen && tempX < 0 || doorRightOpen && tempX > 1;
                final boolean far = Math.abs(lastSentX - moveX) > 2 || Math.abs(lastSentY - moveY) > 2
                        || Math.abs(lastSentZ - moveZ) > 2;
                if (doorOpen || MTRClient.getGameTick() - lastSentTicks > 60 && far) {
                    PacketTrainDataGuiClient.sendUpdateEntitySeatPassengerPosition(moveX, moveY, moveZ);
                    lastSentX = moveX; lastSentY = moveY; lastSentZ = moveZ; lastSentTicks = MTRClient.getGameTick();
                }
            } else movePlayer = true;
            if (movePlayer) {
                client.fallDistance = 0F;
                client.setDeltaMovement(0, 0, 0);
                client.setSpeed(0F);
                if (MTRClient.getGameTick() > 40F) client.absMoveTo(moveX, moveY, moveZ);
            }
            clientPlayerCallback.run();
            if (shouldSetOffset) {
                if (shouldSetYaw) {
                    float diff = (float) Math.toDegrees(clientPrevYaw - yaw);
                    if (diff > 180) diff -= 360; else if (diff < -180) diff += 360;
                    Utilities.incrementYaw(client, diff);
                }
                offset.add(x); offset.add(y); offset.add(z);
                if (MTRClient.isVivecraft()) {
                    offset.add(playerOffset.x); offset.add(playerOffset.y); offset.add(playerOffset.z);
                } else {
                    final float eyeHeight = client.getEyeHeight();
                    final Vec3 eyeOffset;
                    if (Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
                        Vector3f eyeLocal = new Vector3f(playerOff.x(), playerOff.y(), playerOff.z());
                        eyeLocal.add(0F, eyeHeight, 0F);
                        eyeOffset = mat.transform(eyeLocal).toVec3();
                    } else eyeOffset = playerOffset.add(0, eyeHeight, 0);
                    offset.add(eyeOffset.x); offset.add(eyeOffset.y); offset.add(eyeOffset.z);
                }
            }
            clientPrevYaw = yaw;
        }
        // Only the local rider is teleported by this path. setOffsets is also called for
        // remote passengers; resetting the local walker's previous-position anchors for
        // those calls destroys its frame interpolation and makes walking advance only at
        // the entity update/tick rate while mouse look remains smooth.
        if (self) {
            client.xo = client.getX(); client.yo = client.getY(); client.zo = client.getZ();
        }
        ci.cancel();
    }

    private void renderRidingPlayerObserved(Vec3 viewOffset, UUID playerId, Vec3 position) {
        if (positions == null) return;
        final BlockPos posAverage = TrainRendererBaseAccessor.invokeApplyAverageTransform(
                viewOffset, position.x, position.y, position.z);
        if (posAverage == null) return;
        final PoseStack matrices = TrainRendererBaseAccessor.getMatrices();
        final Camera camera = TrainRendererBaseAccessor.getCamera();
        final Level world = TrainRendererBaseAccessor.getWorld();
        matrices.translate(0F, RenderTrains.PLAYER_RENDER_OFFSET, 0F);
        final Player renderPlayer = world.getPlayerByUUID(playerId);
        if (renderPlayer != null && (!playerId.equals(TrainRendererBaseAccessor.getPlayer().getUUID()) || camera.isDetached())) {
            EntityRenderer<? super Entity> renderer =
                    TrainRendererBaseAccessor.getEntityRenderDispatcher().getRenderer(renderPlayer);
            Vec3 anchor = renderer.getRenderOffset(renderPlayer, 1F).add(position);
            matrices.pushPose();
            matrices.translate(anchor.x, anchor.y, anchor.z);
            final Float yaw = prevYaw.get(playerId), pitch = prevPitch.get(playerId);
            if (yaw != null && pitch != null) {
                final int car = Mth.clamp((int) Math.floor(percentagesZ.get(playerId)), 0, positions.length - 2);
                final float p = (pitch < 0 ? hasPitchAscending : hasPitchDescending) ? -pitch : 0F;
                PoseStackUtil.rotY(matrices, yaw);
                PoseStackUtil.rotX(matrices, p);
                PoseStackUtil.rotZ(matrices, (reversed ? 1 : -1) * getRoll(car));
                PoseStackUtil.rotY(matrices, -yaw);
            }
            matrices.translate(-anchor.x, -anchor.y, -anchor.z);
            matrices.translate(position.x, position.y, position.z);
            TrainRendererBaseAccessor.getEntityRenderDispatcher().render(renderPlayer,
                    0, 0, 0, 0F, 1F, matrices,
                    TrainRendererBaseAccessor.getVertexConsumers(), 0xF000F0);
            matrices.popPose();
        }
        matrices.popPose();
    }
}
