package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.Main;
import cn.zbx1425.mtrsteamloco.ClientConfig;
import mtr.block.BlockPSDAPGBase;
import mtr.block.BlockPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import cn.zbx1425.mtrsteamloco.block.BlockEyeCandy;
import net.minecraft.world.phys.Vec3;
import mtr.render.TrainRendererBase;
import net.minecraft.util.Mth;
import mtr.path.PathData;
import cn.zbx1425.sowcer.math.Vector3f;
import cn.zbx1425.mtrsteamloco.data.TrainExtraSupplier;
import cn.zbx1425.mtrsteamloco.data.RailExtraSupplier;
import org.msgpack.core.MessagePacker;
import cn.zbx1425.mtrsteamloco.network.util.StringMapSerializer;
import org.msgpack.value.Value;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import cn.zbx1425.mtrsteamloco.Main;
import cn.zbx1425.mtrsteamloco.data.ConfigResponder;
import cn.zbx1425.mtrsteamloco.util.CarPosition;
import cn.zbx1425.mtrsteamloco.util.CustomTrainType;
import cn.zbx1425.mtrsteamloco.util.PositionRotation;
import cn.zbx1425.mtrsteamloco.util.NativeBogiePoseProvider;
import mtr.data.*;

import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.Map;
import java.util.HashMap;
import java.io.IOException;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Train.class)
public abstract class TrainMixin implements TrainExtraSupplier, NativeBogiePoseProvider {
	protected List<Double> distances;
	protected List<PathData> path;

    private Map<String, String> customConfigs = new HashMap<>();
	private Map<String, ConfigResponder> configResponders = new HashMap<>();
	private boolean isConfigsChanged = false;
    private final cn.zbx1425.mtrsteamloco.data.TrainSway.State hante$swayState =
			new cn.zbx1425.mtrsteamloco.data.TrainSway.State();

	private volatile CustomTrainType hante$customTrainType;
	private CarPosition[] hante$carPositions;
	private int hante$lastPoseIndex = -1;
	private double hante$lastPoseProgress = Double.NaN;
	private boolean hante$lastPoseReversed = false;
	private Vec3[] hante$lastPosePositions = null;
	private CarPosition hante$lastPose = null;

	@Override
	public cn.zbx1425.mtrsteamloco.data.TrainSway.State getSwayState() {
		return hante$swayState;
	}

	@Override
	public Map<String, String> getCustomConfigs() {
		return customConfigs;
	}

	@Override
	public void setCustomConfigs(Map<String, String> customConfigs) {
		this.customConfigs = customConfigs;
	}

	@Override
	public boolean isConfigsChanged() {
		return isConfigsChanged;
	}

	@Override
	public void isConfigsChanged(boolean isConfigsChanged) {
		this.isConfigsChanged = isConfigsChanged;
	}

	@Override
	public void setConfigResponders(Map<String, ConfigResponder> configResponders) {
		this.configResponders = configResponders;
	}

	@Override
	public Map<String, ConfigResponder> getConfigResponders() {
		return configResponders;
	}

	@Shadow(remap = false)
    public abstract int getIndex(double tempRailProgress, boolean roundDown);

	@Shadow(remap = false) public TransportMode transportMode;
	@Shadow(remap = false) protected double railProgress;
	@Shadow(remap = false) public int spacing;
	@Shadow(remap = false) protected boolean reversed;
	@Shadow(remap = false) public int trainCars;
	@Shadow(remap = false) public String baseTrainType;
	@Shadow(remap = false) public static double getAverage(double a, double b) { throw new AssertionError(); }
	@Shadow(remap = false) protected abstract double asin(double value);

	@Override
	public float getRollAngleAt(double value) {
		int i = getIndex(value, true);
		if (i != 0) value -= distances.get(i - 1);
        Rail r = path.get(i).rail;
        float rot = RailExtraSupplier.getRollAngle(r, value);
		return rot;
	}

	@Inject(method = "<init>(JFLjava/util/List;Ljava/util/List;IIFZIILjava/util/Map;)V", at = @At("TAIL"), remap = false)
	private void fromMassagePack(
			long sidingId, float railLength,
			List<PathData> path, List<Double> distances, int repeatIndex1, int repeatIndex2,
			float accelerationConstant, boolean isManualAllowed, int maxManualSpeed, int manualToAutomaticTime,
			Map<String, Value> map, CallbackInfo ci
	) {
		MessagePackHelper messagePackHelper = new MessagePackHelper(map);
		try {
			customConfigs = StringMapSerializer.deserialize(messagePackHelper.getString("custom_configs"));
		} catch (IOException e) {
			customConfigs = new HashMap<>();
		}
	}

	@Inject(method = "<init>(JFLjava/util/List;Ljava/util/List;IIFZIILnet/minecraft/nbt/CompoundTag;)V", at = @At("TAIL"))
	private void fromCompoundTag(
			long sidingId, float railLength,
			List<PathData> path, List<Double> distances, int repeatIndex1, int repeatIndex2,
			float accelerationConstant, boolean isManualAllowed, int maxManualSpeed, int manualToAutomaticTime,
			CompoundTag compoundTag, CallbackInfo ci
	) {
		try {
			customConfigs = StringMapSerializer.deserialize(compoundTag.getString("custom_configs"));
		} catch (IOException e) {
			customConfigs = new HashMap<>();
		}
	}

	@Inject(method = "<init>(Lnet/minecraft/network/FriendlyByteBuf;)V", at = @At("TAIL"))
	private void fromFriendlyByteBuf(FriendlyByteBuf buffer, CallbackInfo ci) {
		try {
			customConfigs = StringMapSerializer.deserialize(buffer.readUtf());
		} catch (IOException e) {
			customConfigs = new HashMap<>();
		}
	}

	@Inject(method = "toMessagePack", at = @At("TAIL"), remap = false)
    private void toMessagePack(MessagePacker messagePacker, CallbackInfo ci) throws IOException {
		String res;
		try {
			res = StringMapSerializer.serializeToString(customConfigs);
		} catch (IOException e) {
			res = "";
		}
		messagePacker.packString("custom_configs").packString(res);
	}

    @Inject(method = "messagePackLength", at = @At("TAIL"), cancellable = true, remap = false)
    private void messagePackLength(CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(cir.getReturnValue() + 1);
    }

	@Inject(method = "writePacket", at = @At("TAIL"))
    private void toPacket(FriendlyByteBuf packet, CallbackInfo ci) {
		String res;
		try {
			res = StringMapSerializer.serializeToString(customConfigs);
		} catch (IOException e) {
			res = "";
		}
		packet.writeUtf(res);
	}

	protected abstract boolean skipScanBlocks(Level world, double trainX, double trainY, double trainZ);

    protected abstract boolean openDoors(Level world, Block block, BlockPos checkPos, int dwellTicks);

	protected float doorValue;

	protected boolean doorTarget;

	private static Class<?> IBlockPlatformClass = Void.class;

	static {
		try {
			IBlockPlatformClass = Class.forName("team.dovecotmc.metropolis.block.interfaces.IBlockPlatform");
			Main.LOGGER.info("Loaded metropolis IBlockPlatformClass");
		} catch (ClassNotFoundException e) {
			Main.LOGGER.error("Failed to load metropolis IBlockPlatformClass");
		}
	}

    @Inject(method = "scanDoors", at = @At("HEAD"), cancellable = true)
    private void onScanDoors(Level world, double trainX, double trainY, double trainZ, float checkYaw, float pitch, double halfSpacing, int dwellTicks, CallbackInfoReturnable<Boolean> ci) {
        if (skipScanBlocks(world, trainX, trainY, trainZ)) {
            ci.setReturnValue(false);
			return;
		}

		boolean hasPlatform = false;
		boolean isClientSide = world.isClientSide();
		final Vec3 offsetVec = new Vec3(1, 0, 0).yRot(checkYaw).xRot(pitch);
		final Vec3 traverseVec = new Vec3(0, 0, 1).yRot(checkYaw).xRot(pitch);
		Set<BlockPos> OKPos = new HashSet<>();
		for (int checkX = 1; checkX <= 3; checkX++) {
			for (int checkY = -2; checkY <= 3; checkY++) {
				for (double checkZ = -halfSpacing; checkZ <= halfSpacing; checkZ++) {
					final BlockPos checkPos = RailwayData.newBlockPos(trainX + offsetVec.x * checkX + traverseVec.x * checkZ, trainY + checkY, trainZ + offsetVec.z * checkX + traverseVec.z * checkZ);
					final Block block = world.getBlockState(checkPos).getBlock();

					if (block instanceof BlockPlatform || block instanceof BlockPSDAPGBase || IBlockPlatformClass.isInstance(block)) {
						openDoors(world, block, checkPos, dwellTicks);
						hasPlatform = true;
					}else if (block instanceof BlockEyeCandy) {
						if (OKPos.contains(checkPos)) continue;
						int[] dir = new int[]{1, -1};
						int[] f = new int[]{1, 0, 0, 1, 0, 0};
						if (checkEyeCandy(world, checkPos, isClientSide)) hasPlatform = true;
						for (int i = 0; i < 3; i++) {
							for (int j = 0; j < 2; j++) {
								for (int k = 1; k <= 40; k++) {
									int v = dir[j] * k;
									BlockPos pos = checkPos.offset(f[i] * v, f[i + 1] * v, f[i + 2] * v);
									if (OKPos.contains(pos)) break;
									OKPos.add(pos);
									if (checkEyeCandy(world, pos, isClientSide)) hasPlatform = true;
									else break;
								}
							}
						}
					}
				}
			}
		}
        ci.setReturnValue(hasPlatform);
		return;
    }

	private boolean checkEyeCandy(Level world, BlockPos pos, boolean isClientSide) {
		final BlockEntity entity = world.getBlockEntity(pos);
		if (entity instanceof BlockEyeCandy.BlockEntityEyeCandy) {
			BlockEyeCandy.BlockEntityEyeCandy e = (BlockEyeCandy.BlockEntityEyeCandy) entity;
			if (e.isPlatform()) {
				if (isClientSide) {
					e.setDoorTarget(doorTarget);
					e.setDoorValue(doorValue);
				}
				return true;
			} else return false;
		} else {
			return false;
		}
	}

	private static interface Void {
	}

	@Inject(method = "convertMaxManualSpeed", at = @At("HEAD"), cancellable = true, remap = false)
	private static void convertMaxManualSpeed(int maxManualSpeed, CallbackInfoReturnable<RailType> ci) {
		maxManualSpeed = Math.min(maxManualSpeed, RailType.values().length - 1);
		ci.setReturnValue(RailType.values()[maxManualSpeed]);
		ci.cancel();
		return;
	}

	private CustomTrainType hante$getTrainType() {
		CustomTrainType result = hante$customTrainType;
		if (result == null) {
			result = CustomTrainType.parse(this.baseTrainType);
			this.hante$customTrainType = result;
		}
		return result;
	}

	/**
	 * Built-in YMTR/MTR trains rendered by JonModelTrainRenderer draw generic MODEL_BOGIE meshes
	 * at TrainProperties.bogiePosition (pixels = blocks * 16). Treat those native bogie centres
	 * as the car's two virtual bogies so the body pose is the chord through the same points the
	 * visible meshes occupy. Ordinary trains have bogies at +/-b on every car. Jacobs trains
	 * share bogies at the joints: car 0 has its outer bogie and the first joint, middle cars have
	 * the two joints, and the last car has the last joint and its outer bogie. Positions are in
	 * MTR34's car-local convention (negative = front/higher progress, positive = rear).
	 */
	private boolean hante$hasNativeAutoBogies() {
		if (!ClientConfig.enableBogieRotation) return false;
		if (!((Object) this instanceof TrainClient)) return false;
		final float nativePosition = cn.zbx1425.mtrsteamloco.util.NativeBogieProperties.getBogiePosition(this);
		if (nativePosition == 0.0f) return false;
		return !cn.zbx1425.mtrsteamloco.util.NativeBogieProperties.isJacobsBogie(this, nativePosition) || trainCars >= 2;
	}

	private double[] hante$getCarBogiePositions(int car) {
		final CustomTrainType type = hante$getTrainType();
		if (type.hasExplicitBogieConfig()) {
			return new double[] { type.getBogiePosition1(), type.getBogiePosition2() };
		}
		final double halfLength = spacing / 2.0;
		if (((Object) this instanceof TrainClient)) {
			final float nativePosition = cn.zbx1425.mtrsteamloco.util.NativeBogieProperties.getBogiePosition(this);
			final int nativePixels = (int) (nativePosition * 16.0f);
			final boolean jacobs = cn.zbx1425.mtrsteamloco.util.NativeBogieProperties.isJacobsBogie(this, nativePosition);
			if (nativePixels != 0 && (!jacobs || trainCars >= 2)) {
				// Native renderer truncates the block position to whole model pixels.
				final double b = Math.abs(nativePixels) / 16.0;
				if (!jacobs) return new double[] { -b, b };
				if (car == 0) return new double[] { -b, halfLength };
				if (car == trainCars - 1) return new double[] { -halfLength, b };
				return new double[] { -halfLength, halfLength };
			}
		}
		return new double[] { -halfLength, halfLength };
	}

	private PositionRotation hante$getBogiePose(double carRailProgress, double halfLength,
			double bogiePosition) {
		final double bogieProgress = carRailProgress + (reversed ? 1 : -1) * (halfLength + bogiePosition);
		if (path == null || path.isEmpty() || distances == null || distances.isEmpty()) return null;

		// MTR34 clamps bogie samples to the occupied train interval [railProgress - length, railProgress].
		// The outermost bogies of the first/last cars sit exactly on those bounds (or beyond them for an
		// overhanging ante:bp). That pins them to the train end and lets them sample only the inward side,
		// so they visibly stay aligned with the end of the train instead of steering with the rail.
		// A bogie follows the rail below its own axle: use the available rail path as the sampling range
		// and keep the sample centred on the bogie, including ahead of the train head / behind its tail.
		final double pathLength = distances.get(distances.size() - 1);
		final double upperBound = Math.max(0.0, pathLength - 0.001);
		final double clampedValue = Math.min(Math.max(bogieProgress, 0.0), upperBound);
		final double clamp = Math.min(Math.max(
				Math.min(clampedValue, upperBound - clampedValue), 0.1), 1.0);
		final double value1 = Math.min(Math.max(clampedValue + (reversed ? -clamp : clamp), 0.0), upperBound);
		final double value2 = Math.min(Math.max(clampedValue - (reversed ? -clamp : clamp), 0.0), upperBound);

		final Vec3 p1 = hante$getRailPoint(value1);
		final Vec3 p2 = hante$getRailPoint(value2);
		final Vec3 center = hante$getRailPoint(clampedValue);
		if (p1 == null || p2 == null || center == null) return null;
		final double yOffset = transportMode.railOffset;
		final Vec3 a = p1.add(0.0, yOffset, 0.0);
		final Vec3 b = p2.add(0.0, yOffset, 0.0);
		final Vec3 delta = b.subtract(a);
		final double length = delta.length();
		final float yaw = (float) Mth.atan2(delta.x, delta.z);
		final float pitch = length > 1.0E-9 ? (float) asin(delta.y / length) : 0.0f;
		// Roll is a separate degree of freedom from the centreline tangent. It is
		// essential when a rail banks or turns fully upside down: yaw/pitch alone
		// cannot distinguish upright from inverted cross-sections.
		final float roll = getRollAngleAt(clampedValue);
		// The bogie centre is its own position on the rail, not the midpoint of the two tangent samples.
		return new PositionRotation(center.add(0.0, yOffset + 1.0, 0.0), yaw, pitch, roll);
	}

	/**
	 * Body roll from the two bogies that actually support this car. With bogie
	 * rotation enabled this replaces the legacy nominal car-end sampling, which
	 * can disagree with asymmetric ante:bp positions and non-Jacobs bogie spacing.
	 * Both visual rail roll and the rider camera consume this same value.
	 */
	@Override
	public float getBogieGuidedRollAngleAt(int car) {
		if (!ClientConfig.enableBogieRotation) return 0.0f;
		if (car < 0 || car >= trainCars || path == null || path.isEmpty() || distances == null || distances.isEmpty()) {
			return 0.0f;
		}
		final double totalVehicleLength = trainCars * (double) spacing;
		final double carRailProgress = (railProgress - (reversed ? totalVehicleLength : 0.0))
				+ ((reversed ? 1.0 : -1.0) * car * spacing);
		final double halfLength = spacing / 2.0;
		final double[] positions = hante$getCarBogiePositions(car);
		final double pathLength = distances.get(distances.size() - 1);
		final double upperBound = Math.max(0.0, pathLength - 0.001);
		float sum = 0.0f;
		for (double bogiePosition : positions) {
			final double bogieProgress = carRailProgress + (reversed ? 1.0 : -1.0) * (halfLength + bogiePosition);
			final double clamped = Math.min(Math.max(bogieProgress, 0.0), upperBound);
			sum += getRollAngleAt(clamped);
		}
		return sum * 0.5f;
	}

	private Vec3 hante$getRailPoint(double progress) {
		if (path == null || path.isEmpty() || distances == null) return null;
		final int index = this.getIndex(progress, false);
		if (index < 0 || index >= path.size()) return null;
		final double local = progress - (index == 0 ? 0.0 : distances.get(index - 1));
		return path.get(index).rail.getPosition(local);
	}

	private CarPosition hante$computeCarPose(int car) {
		if (car < 0 || car >= trainCars || path == null || path.isEmpty() || distances == null) return null;
		final CustomTrainType type = hante$getTrainType();
		final double totalVehicleLength = trainCars * (double) spacing;
		final double carRailProgress = (railProgress - (reversed ? totalVehicleLength : 0))
				+ ((reversed ? 1 : -1) * car * spacing);
		final double halfLength = spacing / 2.0;
		// Explicit ante:bp wins; otherwise native trains use the same centres as their visible
		// generic MODEL_BOGIE meshes, and plain/script trains keep the historical defaults.
		final double[] positions = hante$getCarBogiePositions(car);
		final double bogiePosition1 = positions[0];
		final double bogiePosition2 = positions[1];
		final PositionRotation bogie1 = hante$getBogiePose(carRailProgress, halfLength, bogiePosition1);
		final PositionRotation bogie2 = hante$getBogiePose(carRailProgress, halfLength, bogiePosition2);
		if (bogie1 == null || bogie2 == null) return null;
		final Vec3 chord = bogie2.position().subtract(bogie1.position());
		final double chordLength = chord.length();
		final double pivotOffset = (bogiePosition1 + bogiePosition2) / 2.0;
		Vec3 center = bogie1.position().add(bogie2.position()).scale(0.5);
		if (chordLength > 1.0E-9) {
			// Follow the chord back toward the car's origin. The factor is a distance along
			// the chord, not a raw multiplier on the unnormalised vector.
			center = center.subtract(chord.scale(pivotOffset / chordLength));
		}
		final float yaw = (float) Mth.atan2(chord.x, chord.z);
		final float pitch = chordLength > 1.0E-9 ? (float) asin(chord.y / chordLength) : 0.0f;
		if (Boolean.getBoolean("hante.debugNativeBogie") && hante$debugComputedPoseCount.getAndIncrement() < 12) {
			cn.zbx1425.mtrsteamloco.Main.LOGGER.info(String.format(
					"[hANTE][nativeComputed] car=%d bp=[%.3f,%.3f] center=(%.3f,%.3f,%.3f) yaw=%.4f pitch=%.4f b1=(%.3f,%.3f,%.3f)yaw%.3f b2=(%.3f,%.3f,%.3f)yaw%.3f",
					car, bogiePosition1, bogiePosition2, center.x, center.y, center.z, yaw, pitch,
					bogie1.position().x, bogie1.position().y, bogie1.position().z, bogie1.yaw(),
					bogie2.position().x, bogie2.position().y, bogie2.position().z, bogie2.yaw()));
		}
		return new CarPosition(new PositionRotation(center, yaw, pitch), java.util.Arrays.asList(bogie1, bogie2));
	}

	@Override
	public CarPosition[] getCarPositions() {
		final CarPosition[] result = new CarPosition[Math.max(0, trainCars)];
		synchronized (this) {
			for (int i = 0; i < result.length; i++) {
				CarPosition position;
				try {
					position = hante$computeCarPose(i);
				} catch (Throwable t) {
					position = null;
				}
				result[i] = position;
				CarPosition[] cache = hante$carPositions;
				if (cache == null || cache.length != result.length) {
					cache = new CarPosition[result.length];
					hante$carPositions = cache;
				}
				cache[i] = position;
			}
		}
		return result;
	}

	/**
	 * Pose for a native YMTR generic bogie (JonModelTrainRenderer's MODEL_BOGIE).
	 * Unlike hante$computeCarPose this is available even for built-in trains without ante:bp
	 * tokens: it only feeds the visual steering of the separate bogie mesh and never changes
	 * the stock train's car body or door pose. The native renderer's signed local Z offset maps
	 * to the MTR34 bogie-position convention with a negated sign.
	 */
	@Override
	public PositionRotation hante$getNativeBogiePose(int carIndex, double bogiePosition) {
		if (!ClientConfig.enableBogieRotation) return null;
		if (carIndex < 0 || carIndex >= trainCars || path == null || path.isEmpty() || distances == null) return null;
		if (Boolean.getBoolean("hante.debugNativeBogie") && hante$debugNativePoseCount.getAndIncrement() < 4) {
			final float rawPos = cn.zbx1425.mtrsteamloco.util.NativeBogieProperties.getBogiePosition(this);
			final double[] eff = hante$getCarBogiePositions(carIndex);
			cn.zbx1425.mtrsteamloco.Main.LOGGER.info(String.format(
					"[hANTE][nativeAuto] class=%s auto=%s rawPos=%.4f jacobs=%s spacing=%d cars=%d car=%d eff=[%.3f,%.3f] requestedBp=%.3f reversed=%s railProgress=%.3f",
					this.getClass().getName(), hante$hasNativeAutoBogies(), rawPos,
					cn.zbx1425.mtrsteamloco.util.NativeBogieProperties.isJacobsBogie(this, rawPos),
					spacing, trainCars, carIndex, eff[0], eff[1], bogiePosition, reversed, railProgress));
		}
		final double totalVehicleLength = trainCars * (double) spacing;
		final double carRailProgress = (railProgress - (reversed ? totalVehicleLength : 0))
				+ ((reversed ? 1 : -1) * carIndex * spacing);
		try {
			return hante$getBogiePose(carRailProgress, spacing / 2.0, bogiePosition);
		} catch (Throwable t) {
			return null;
		}
	}

	@org.spongepowered.asm.mixin.Unique private static final java.util.concurrent.atomic.AtomicInteger hante$debugNativePoseCount = new java.util.concurrent.atomic.AtomicInteger();
	@org.spongepowered.asm.mixin.Unique private static final java.util.concurrent.atomic.AtomicInteger hante$debugComputedPoseCount = new java.util.concurrent.atomic.AtomicInteger();

	@Override
	public PositionRotation hante$getNativeSharedBogiePose(int currentCar) {
		// The coupling between car currentCar-1 and currentCar is the current car's front(-)
		// extreme. Both adjacent cars meet there; sampling from the current car keeps the same
		// convention for normal and reversed consists.
		if (currentCar <= 0 || currentCar >= trainCars) return null;
		return hante$getNativeBogiePose(currentCar, -spacing / 2.0);
	}

	private CarPosition hante$poseForModifier(int index, Vec3[] positions) {
		if (!ClientConfig.enableBogieRotation) return null;
		if (!hante$getTrainType().hasExplicitBogieConfig() && !hante$hasNativeAutoBogies()) return null;
		if (hante$lastPose != null && hante$lastPoseIndex == index && hante$lastPosePositions == positions
				&& hante$lastPoseProgress == railProgress && hante$lastPoseReversed == reversed) {
			return hante$lastPose;
		}
		final CarPosition pose;
		try {
			pose = hante$computeCarPose(index);
		} catch (Throwable t) {
			return null;
		}
		hante$lastPoseIndex = index;
		hante$lastPoseProgress = railProgress;
		hante$lastPoseReversed = reversed;
		hante$lastPosePositions = positions;
		hante$lastPose = pose;
		if (pose != null) {
			CarPosition[] cache = hante$carPositions;
			if (cache == null || cache.length != trainCars) {
				cache = new CarPosition[trainCars];
				hante$carPositions = cache;
			}
			cache[index] = pose;
		}
		return pose;
	}

	@ModifyVariable(method = "calculateCar", remap = true, name = "x", ordinal = 0,
			at = @At(value = "INVOKE", target = "Lmtr/data/Train;scanDoors(Lnet/minecraft/world/level/Level;DDDFFDI)Z", ordinal = 0, shift = At.Shift.BEFORE))
	private double hante$modifyCarX(double value, Level world, Vec3[] positions, int index, int dwellTicks) {
		final CarPosition pose = hante$poseForModifier(index, positions);
		return pose == null ? value : pose.car().position().x;
	}

	@ModifyVariable(method = "calculateCar", remap = true, name = "y", ordinal = 1,
			at = @At(value = "INVOKE", target = "Lmtr/data/Train;scanDoors(Lnet/minecraft/world/level/Level;DDDFFDI)Z", ordinal = 0, shift = At.Shift.BEFORE))
	private double hante$modifyCarY(double value, Level world, Vec3[] positions, int index, int dwellTicks) {
		final CarPosition pose = hante$poseForModifier(index, positions);
		return pose == null ? value : pose.car().position().y;
	}

	@ModifyVariable(method = "calculateCar", remap = true, name = "z", ordinal = 2,
			at = @At(value = "INVOKE", target = "Lmtr/data/Train;scanDoors(Lnet/minecraft/world/level/Level;DDDFFDI)Z", ordinal = 0, shift = At.Shift.BEFORE))
	private double hante$modifyCarZ(double value, Level world, Vec3[] positions, int index, int dwellTicks) {
		final CarPosition pose = hante$poseForModifier(index, positions);
		return pose == null ? value : pose.car().position().z;
	}

	@ModifyVariable(method = "calculateCar", remap = true, name = "realSpacing", ordinal = 3,
			at = @At(value = "INVOKE", target = "Lmtr/data/Train;scanDoors(Lnet/minecraft/world/level/Level;DDDFFDI)Z", ordinal = 0, shift = At.Shift.BEFORE))
	private double hante$modifyCarRealSpacing(double value, Level world, Vec3[] positions, int index, int dwellTicks) {
		final CarPosition pose = hante$poseForModifier(index, positions);
		if (pose == null) return value;
		final double[] bogiePositions = hante$getCarBogiePositions(index);
		final Vec3 b1 = pose.bogies().get(0).position();
		final Vec3 b2 = pose.bogies().get(1).position();
		return b1.distanceTo(b2)
				+ (spacing / 2.0 - Math.abs(bogiePositions[0]))
				+ (spacing / 2.0 - Math.abs(bogiePositions[1]));
	}

	@ModifyVariable(method = "calculateCar", remap = true, name = "yaw", ordinal = 0,
			at = @At(value = "INVOKE", target = "Lmtr/data/Train;scanDoors(Lnet/minecraft/world/level/Level;DDDFFDI)Z", ordinal = 0, shift = At.Shift.BEFORE))
	private float hante$modifyCarYaw(float value, Level world, Vec3[] positions, int index, int dwellTicks) {
		final CarPosition pose = hante$poseForModifier(index, positions);
		return pose == null ? value : pose.car().yaw();
	}

	@ModifyVariable(method = "calculateCar", remap = true, name = "pitch", ordinal = 1,
			at = @At(value = "INVOKE", target = "Lmtr/data/Train;scanDoors(Lnet/minecraft/world/level/Level;DDDFFDI)Z", ordinal = 0, shift = At.Shift.BEFORE))
	private float hante$modifyCarPitch(float value, Level world, Vec3[] positions, int index, int dwellTicks) {
		final CarPosition pose = hante$poseForModifier(index, positions);
		return pose == null ? value : pose.car().pitch();
	}
}
