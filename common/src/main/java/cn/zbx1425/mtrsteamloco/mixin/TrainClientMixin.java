package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.render.train.NoopTrainRenderer;
import cn.zbx1425.mtrsteamloco.sound.NoopTrainSound;
import net.minecraft.network.FriendlyByteBuf;
import cn.zbx1425.mtrsteamloco.block.BlockEyeCandy;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.BlockPos;
import cn.zbx1425.mtrsteamloco.render.scripting.train.ScriptedTrainRenderer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.client.player.LocalPlayer;
import mtr.path.PathData;
import mtr.sound.TrainSoundBase;
import cn.zbx1425.mtrsteamloco.data.TrainExtraSupplier;
import cn.zbx1425.sowcer.math.Matrix4f;
import cn.zbx1425.sowcer.math.Matrices;
import net.minecraft.world.phys.Vec3;
import mtr.render.TrainRendererBase;
import mtr.data.TrainClient.*;
import mtr.data.*;
import mtr.client.*;
import mtr.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import cn.zbx1425.mtrsteamloco.data.VehicleRidingClientExtraSupplier;
import cn.zbx1425.mtrsteamloco.util.NativeBogieRenderContext;
import mtr.render.RenderDrivingOverlay;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.ArrayList;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TrainClient.class)
public abstract class TrainClientMixin extends Train implements IGui{
    public TrainClientMixin(
			long sidingId, float railLength,
			List<PathData> path, List<Double> distances, int repeatIndex1, int repeatIndex2,
			float accelerationConstant, boolean isManualAllowed, int maxManualSpeed, int manualToAutomaticTime,
			CompoundTag compoundTag
	) {
        super(sidingId, railLength, path, distances, repeatIndex1, repeatIndex2, accelerationConstant, isManualAllowed, maxManualSpeed, manualToAutomaticTime, compoundTag);
    }

    @Inject(method = "simulateTrain", at = @At("HEAD"), remap = false)
    private void hante$tickSway(Level world, float ticksElapsed, TrainClient.SpeedCallback speedCallback,
                               TrainClient.AnnouncementCallback announcementCallback,
                               TrainClient.AnnouncementCallback lightRailAnnouncementCallback, CallbackInfo ci) {
        cn.zbx1425.mtrsteamloco.data.TrainSway.tick((Train) (Object) this, ticksElapsed);
        cn.zbx1425.mtrsteamloco.data.TrainHunting.tick((Train) (Object) this, ticksElapsed);
    }

    @Inject(method = "simulateCar", at = @At("HEAD"), remap = false)
    private void hante$recordCurrentCarForNativeBogie(Level world, int ridingCar, float ticksElapsed,
                                                      double carX, double carY, double carZ, float carYaw, float carPitch,
                                                      double prevCarX, double prevCarY, double prevCarZ,
                                                      float prevCarYaw, float prevCarPitch,
                                                      boolean doorLeftOpen, boolean doorRightOpen, double realSpacing,
                                                      CallbackInfo ci) {
        // renderConnection is called synchronously from here, but its signature has no car
        // index. Record it so shared Jacobs bogies can sample the right coupling.
        NativeBogieRenderContext.setCurrentCar(ridingCar);
    }

    @Inject(method = "<init>", at = @At("TAIL"), remap = false)
    private void initTail(FriendlyByteBuf packet, CallbackInfo ci) {
        if (!ClientConfig.enableTrainRender) ((TrainClientAccessor) this).setTrainRenderer(NoopTrainRenderer.INSTANCE);
        if (!ClientConfig.enableTrainSound) ((TrainClientAccessor) this).setTrainSound(NoopTrainSound.INSTANCE);
    }

    @Inject(method = "copyFromTrain", at = @At("TAIL"), remap = false)
    private void copyFromTrainTail(Train other, CallbackInfo ci) {
        ((TrainExtraSupplier) (Object) this).setCustomConfigs(((TrainExtraSupplier) (Object) other).getCustomConfigs());
    }

	@Shadow(remap = false) boolean isRemoved = false;
	@Shadow(remap = false) boolean justMounted;
	@Shadow(remap = false) float oldSpeed;
	@Shadow(remap = false) double oldRailProgress;
	@Shadow(remap = false) float oldDoorValue;
	@Shadow(remap = false) boolean doorOpening;
	@Shadow(remap = false) boolean isSitting;
	@Shadow(remap = false) boolean previousShifting;

    @Shadow(remap = false) static float CONNECTION_HEIGHT;
    @Shadow(remap = false) static float CONNECTION_Z_OFFSET;
    @Shadow(remap = false) static float CONNECTION_X_OFFSET;
    @Shadow(remap = false) TrainSoundBase trainSound;
    @Shadow(remap = false) VehicleRidingClient vehicleRidingClient;
    @Shadow(remap = false) TrainRendererBase trainRenderer;
    @Shadow(remap = false) Set<Runnable> trainTranslucentRenders;
	@Shadow(remap = false) SpeedCallback speedCallback;
	@Shadow(remap = false) AnnouncementCallback announcementCallback;
	@Shadow(remap = false) AnnouncementCallback lightRailAnnouncementCallback;
	@Shadow(remap = false) Depot depot;
	@Shadow(remap = false) List<Long> routeIds;
	@Shadow(remap = false) int currentStationIndex;
	@Shadow(remap = false) Route thisRoute;
	@Shadow(remap = false) Route nextRoute;
	@Shadow(remap = false) Station thisStation;
	@Shadow(remap = false) Station nextStation;
	@Shadow(remap = false) Station lastStation;

	@Shadow(remap = false) abstract int getPreviousStoppingIndex(int headIndex);
	@Shadow(remap = false) abstract boolean justOpening();

	@Inject(method = "handlePositions", at = @At("HEAD"), remap = false)
	private void anteHandlePositionsHead(Level world, Vec3[] positions, float ticksElapsed, CallbackInfoReturnable<Boolean> cir) {
		if (vehicleRidingClient == null || positions == null || positions.length < 2) return;
		final LocalPlayer ridingPlayer = Minecraft.getInstance().player;
		if (ridingPlayer != null && ((VehicleRidingClientExtraSupplier) vehicleRidingClient).isRider(ridingPlayer.getUUID())) {
			final int ridingCar = Mth.clamp((int) Math.floor(vehicleRidingClient.getPercentageZ(ridingPlayer.getUUID())),
					0, Math.max(0, positions.length - 2));
			cn.zbx1425.mtrsteamloco.data.TrainHunting.captureRider((Train) (Object) this, ridingCar);
		}

		// Same data hand-off as upstream ANTE 1.1.1's handlePositions: rail roll
		// is physical car geometry and is always supplied; enableRolling only
		// controls whether it is composed into the viewer's camera.
		final float[] rolls = new float[trainCars];
		for (int i = 0; i < trainCars; i++) {
			rolls[i] = TrainExtraSupplier.getRollAngleAt((Train) (Object) this, i);
		}
		final VehicleRidingClientExtraSupplier supplier = (VehicleRidingClientExtraSupplier) (Object) vehicleRidingClient;
		supplier.setReversed(reversed);
		supplier.setRoll(rolls);
		supplier.setPositions(positions);
		if (ticksElapsed <= 0.0F) {
			hante$publishRiderPositionsWhileStationary(world, positions, ticksElapsed);
		}
	}

	/**
	 * MTR wraps its entire rider publication loop in {@code if (ticksElapsed > 0)}.
	 * Stopped trains enter with zero and therefore never populate rider positions.
	 * Run the same publication with the real zero step (so walking percentages do
	 * not advance) before MTR's own skipped pass returns.
	 */
	private void hante$publishRiderPositionsWhileStationary(Level world, Vec3[] positions, float ticksElapsed) {
		final LocalPlayer clientPlayer = Minecraft.getInstance().player;
		if (clientPlayer == null) return;
		if (Boolean.getBoolean("hante.debugStoppedRiders") && (hanteDebugPublicationCounter++ % 120 == 0)) {
			cn.zbx1425.mtrsteamloco.Main.LOGGER.info("[hANTE][stoppedRider] publish ticksElapsed={} positions={} train={}",
					ticksElapsed, positions.length, vehicleRidingClient == null ? -1 : ((cn.zbx1425.mtrsteamloco.data.VehicleRidingClientExtraSupplier) vehicleRidingClient).hashCode());
		}
		final TrainProperties properties = TrainClientRegistry.getTrainProperties(trainId);
		vehicleRidingClient.movePlayer(uuid -> {
			final Runnable playerCallback = () -> {
				final boolean shifting = clientPlayer.isShiftKeyDown();
				if (Config.shiftToToggleSitting() && !MTRClient.isVivecraft()) {
					if (shifting && !previousShifting) isSitting = !isSitting;
					clientPlayer.setPose(isSitting && !Minecraft.getInstance().options.getCameraType().isFirstPerson()
							? Pose.CROUCHING : Pose.STANDING);
				}
				previousShifting = shifting;
			};
			final Train.CalculateCarCallback setRider = (x, y, z, yaw, pitch, realSpacingRender,
					doorLeftOpenRender, doorRightOpenRender) -> vehicleRidingClient.setOffsets(uuid, x, y, z, yaw, pitch,
					transportMode.maxLength == 1 ? (double) spacing : realSpacingRender, width,
					doorLeftOpenRender, doorRightOpenRender, transportMode.hasPitchAscending, transportMode.hasPitchDescending,
					properties.riderOffset, properties.riderOffsetDismounting, speed > 0.0F, doorValue == 0.0F, playerCallback);
			final int ridingCar = Mth.clamp((int) Math.floor(vehicleRidingClient.getPercentageZ(uuid)), 0, positions.length - 2);
			calculateCar(world, positions, ridingCar, 0, (x, y, z, yaw, pitch, realSpacingRender, doorLeftOpenRender, doorRightOpenRender) -> {
				vehicleRidingClient.moveSelf(id, uuid, realSpacingRender, width, yaw, ridingCar, trainCars,
						doorLeftOpenRender, doorRightOpenRender, !properties.hasGangwayConnection, ticksElapsed);
				final int newRidingCar = Mth.clamp((int) Math.floor(vehicleRidingClient.getPercentageZ(uuid)), 0, positions.length - 2);
				if (ridingCar == newRidingCar) {
					setRider.calculateCarCallback(x, y, z, yaw, pitch, realSpacingRender, doorLeftOpenRender, doorRightOpenRender);
				} else {
					calculateCar(world, positions, newRidingCar, 0, setRider);
				}
			});
		});
	}
	@org.spongepowered.asm.mixin.Unique private static int hanteDebugPublicationCounter;

	protected void simulateCar(
			Level world, int ridingCar, float ticksElapsed,
			double carX, double carY, double carZ, float carYaw, float carPitch,
			double prevCarX, double prevCarY, double prevCarZ, float prevCarYaw, float prevCarPitch,
			boolean doorLeftOpen, boolean doorRightOpen, double realSpacing
	) {
        final LocalPlayer clientPlayer = Minecraft.getInstance().player;
		if (clientPlayer == null) {
			return;
		}

		final BlockPos soundPos = RailwayData.newBlockPos(carX, carY, carZ);
		trainSound.playAllCars(world, soundPos, ridingCar);
		if (doorLeftOpen || doorRightOpen) {
			trainSound.playAllCarsDoorOpening(world, soundPos, ridingCar);
		}

		final Vec3 offset = vehicleRidingClient.renderPlayerAndGetOffset();
		final double newX = carX - offset.x;
		final double newY = carY - offset.y;
		final double newZ = carZ - offset.z;

		doorOpening = doorValue > oldDoorValue;
		trainRenderer.renderCar(ridingCar, newX, newY, newZ, carYaw, carPitch, doorLeftOpen, doorRightOpen);
		trainTranslucentRenders.add(() -> trainRenderer.renderCar(ridingCar, newX, newY, newZ, carYaw, carPitch, doorLeftOpen, doorRightOpen));

		if (ridingCar > 0) {
			float roll = TrainExtraSupplier.getRenderRollAngleAt((Train) (Object) this, ridingCar);
            float preRoll = TrainExtraSupplier.getRenderRollAngleAt((Train) (Object) this, ridingCar - 1);

            Matrices pre = new Matrices();
            pre.translate(prevCarX - offset.x, prevCarY - offset.y, prevCarZ - offset.z);
            pre.rotateY(prevCarYaw);
            pre.rotateX(- prevCarPitch);
            pre.translate(0, -1, 0);
            pre.rotateZ(- preRoll);
            pre.translate(0, 1, 0);

            Matrices thi = new Matrices();
            thi.translate(newX, newY, newZ);
            thi.rotateY(carYaw);
            thi.rotateX(- carPitch);
            thi.translate(0, -1, 0);
            thi.rotateZ(- roll);
            thi.translate(0, 1, 0);

            pre.pushPose();
            pre.translate(0, 0, spacing / 2D - 1);
            Vec3 prevPos0 = now(pre);
            pre.popPose();

            thi.pushPose();
            thi.translate(0, 0, -(spacing / 2D - 1));
            Vec3 thisPos0 = now(thi);
            thi.popPose();

            final Vec3 connectPos = prevPos0.add(thisPos0).scale(0.5);
			final float connectYaw = (float) Mth.atan2(thisPos0.x - prevPos0.x, thisPos0.z - prevPos0.z);
			final float connectPitch = realSpacing == 0 ? 0 : (float) Math.asin((thisPos0.y - prevPos0.y) / realSpacing);

			for (int i = 0; i < 2; i++) {
				final double xStart = width / 2D + (i == 0 ? -1 : 0.5) * CONNECTION_X_OFFSET;
				final double zStart = spacing / 2D - (i == 0 ? 1 : 2) * CONNECTION_Z_OFFSET;

                pre.pushPose();
                pre.translate(xStart, SMALL_OFFSET, zStart);
                Vec3 prevPos1 = now(pre);
                pre.translate(0, CONNECTION_HEIGHT, 0);
                Vec3 prevPos2 = now(pre);
                pre.popPushPose();
                pre.translate(-xStart, CONNECTION_HEIGHT + SMALL_OFFSET, zStart);
                Vec3 prevPos3 = now(pre);
                pre.translate(0, - CONNECTION_HEIGHT, 0);
                Vec3 prevPos4 = now(pre);
                pre.popPose();

                thi.pushPose();
                thi.translate(-xStart, SMALL_OFFSET, -zStart);
                Vec3 thisPos1 = now(thi);
                thi.translate(0, CONNECTION_HEIGHT, 0);
                Vec3 thisPos2 = now(thi);
                thi.popPushPose();
                thi.translate(xStart, CONNECTION_HEIGHT + SMALL_OFFSET, -zStart);
                Vec3 thisPos3 = now(thi);
                thi.translate(0, - CONNECTION_HEIGHT, 0);
                Vec3 thisPos4 = now(thi);
                thi.popPose();

				if (i == 0) {
					trainRenderer.renderConnection(prevPos1, prevPos2, prevPos3, prevPos4, thisPos1, thisPos2, thisPos3, thisPos4, connectPos.x, connectPos.y, connectPos.z, connectYaw, connectPitch);
				} else {
					trainRenderer.renderBarrier(prevPos1, prevPos2, prevPos3, prevPos4, thisPos1, thisPos2, thisPos3, thisPos4, connectPos.x, connectPos.y, connectPos.z, connectYaw, connectPitch);
				}
			}
		}
    }

    private static Vec3 now(Matrices matrices) {
        return matrices.last().getTranslationPart().toVec3();
    }
}
