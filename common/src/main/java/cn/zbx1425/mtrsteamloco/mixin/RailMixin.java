package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.Main;
import cn.zbx1425.mtrsteamloco.data.BezierCurve;
import cn.zbx1425.mtrsteamloco.data.RailExtraSupplier;
import cn.zbx1425.mtrsteamloco.data.RailMoveControlPoint;
import cn.zbx1425.mtrsteamloco.data.RailModelRegistry;
import cn.zbx1425.mtrsteamloco.render.rail.BakedRail;
import cn.zbx1425.sowcer.math.Matrix4f;
import cn.zbx1425.sowcer.math.Vector3f;
import net.minecraft.core.BlockPos;
import cn.zbx1425.mtrsteamloco.render.rail.RailRenderDispatcher;
import io.netty.buffer.Unpooled;
import mtr.data.MessagePackHelper;
import mtr.data.Rail;
import mtr.data.Rail.RenderRail;
import cn.zbx1425.mtrsteamloco.data.ConfigResponder;
import cn.zbx1425.mtrsteamloco.network.util.StringMapSerializer;
import cn.zbx1425.mtrsteamloco.network.util.DoubleFloatMapSerializer;
import net.minecraft.world.phys.Vec3;
import cn.zbx1425.mtrsteamloco.data.RailCalculator.Vec2;
import mtr.data.RailType;
import net.minecraft.network.FriendlyByteBuf;
import cn.zbx1425.mtrsteamloco.data.RailCalculator;
import net.minecraft.util.Mth;
import mtr.data.RailAngle;
import mtr.data.TransportMode;
import cn.zbx1425.mtrsteamloco.block.BlockDirectNode.BlockEntityDirectNode;
import cn.zbx1425.mtrsteamloco.data.RailAngleExtra;

import org.msgpack.core.MessagePacker;
import org.msgpack.value.Value;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Mixin(value = Rail.class, priority = 1425)
public abstract class RailMixin implements RailExtraSupplier {
    private static final double ACCEPT_THRESHOLD = 1E-4;
    @Shadow(remap = false) @Final @Mutable private RailType railType;
	@Shadow(remap = false) @Final @Mutable private TransportMode transportMode;
	@Shadow(remap = false) @Final @Mutable private RailAngle facingStart;
	@Shadow(remap = false) @Final @Mutable private RailAngle facingEnd;
	@Shadow(remap = false) @Final @Mutable private double h1, k1, r1, tStart1, tEnd1;
	@Shadow(remap = false) @Final @Mutable private double h2, k2, r2, tStart2, tEnd2;
	@Shadow(remap = false) @Final @Mutable private int yStart, yEnd;
	@Shadow(remap = false) @Final @Mutable private boolean reverseT1, isStraight1, reverseT2, isStraight2;

	private static double getTBounds(double x, double h, double z, double k, double r) {
		return Mth.atan2(z - k, x - h) * r;
	}

	private static double getTBounds(double x, double h, double z, double k, double r, double tStart, boolean reverse) {
		final double t = getTBounds(x, h, z, k, r);
		if (t < tStart && !reverse) {
			return t + 2 * Math.PI * r;
		} else if (t > tStart && reverse) {
			return t - 2 * Math.PI * r;
		} else {
			return t;
		}
	}

    private String modelKey = "";
    private boolean isSecondaryDir = false;
    private float verticalCurveRadius = 0f;
    private Map<String, String> customConfigs = new HashMap<>();
    private Map<String, ConfigResponder> customResponders = new HashMap<>();
    private Map<Double, Float> rollAngleMap = new HashMap<>();
    private Map<Double, Float> heightOffsetMap = new HashMap<>();
    private Vec3 moveStart = Vec3.ZERO;
    private Vec3 moveEnd = Vec3.ZERO;
    private List<RailMoveControlPoint> moveControls = new ArrayList<>();
    private Vec3 endpointRotationStart = Vec3.ZERO;
    private Vec3 endpointRotationEnd = Vec3.ZERO;
    private Vec3 railRotation = Vec3.ZERO;
    private Vec3 railRotationTranslation = null;
    private Vec3 railRotationPivotCache = null;
    private boolean computingRailRotationPivot = false;
    private int openingDirection = 0;
    private float rollingOffset = 1.435F / 2F;
    private int pathMode = 0;
    private BezierCurve bezier = null;
    private BlockPos nodePosStart;
    private BlockPos nodePosEnd;
    private RailAngle nodeFacingStart;
    private RailAngle nodeFacingEnd;

    @Override
    public String getModelKey() {
        return modelKey;
    }

    @Override
    public void setModelKey(String key) {
        this.modelKey = key;
    }

    @Override
    public boolean getRenderReversed() {
        return isSecondaryDir;
    }

    @Override
    public void setRenderReversed(boolean value) {
        this.isSecondaryDir = value;
    }

    @Override
    public float getVerticalCurveRadius() {
        return verticalCurveRadius;
    }

    @Override
    public void setVerticalCurveRadius(float value) {
        this.verticalCurveRadius = value;
    }

    @Override
    public int getHeight() {
        return yEnd - yStart;
    }

    @Override
    public Map<Double, Float> getRollAngleMap() {
        return rollAngleMap;
    }

    @Override
    public void setRollAngleMap(Map<Double, Float> rollAngleMap) {
        this.rollAngleMap = rollAngleMap;
    }

    @Override
    public Map<Double, Float> getHeightOffsetMap() {
        return heightOffsetMap;
    }

    @Override
    public void setHeightOffsetMap(Map<Double, Float> heightOffsetMap) {
        this.heightOffsetMap = heightOffsetMap;
    }

    @Override
    public Vec3 getMoveStart() {
        return moveStart == null ? Vec3.ZERO : moveStart;
    }

    @Override
    public void setMoveStart(Vec3 offset) {
        this.moveStart = offset == null ? Vec3.ZERO : offset;
    }

    @Override
    public Vec3 getMoveEnd() {
        return moveEnd == null ? Vec3.ZERO : moveEnd;
    }

    @Override
    public void setMoveEnd(Vec3 offset) {
        this.moveEnd = offset == null ? Vec3.ZERO : offset;
    }

    @Override
    public List<RailMoveControlPoint> getMoveControls() {
        return moveControls;
    }

    @Override
    public Vec3 getEndpointRotationStart() {
        return endpointRotationStart == null ? Vec3.ZERO : endpointRotationStart;
    }

    @Override
    public void setEndpointRotationStart(Vec3 radians) {
        if (radians != null && Double.isFinite(radians.x) && Double.isFinite(radians.y) && Double.isFinite(radians.z)) {
            endpointRotationStart = radians;
        }
    }

    @Override
    public Vec3 getEndpointRotationEnd() {
        return endpointRotationEnd == null ? Vec3.ZERO : endpointRotationEnd;
    }

    @Override
    public void setEndpointRotationEnd(Vec3 radians) {
        if (radians != null && Double.isFinite(radians.x) && Double.isFinite(radians.y) && Double.isFinite(radians.z)) {
            endpointRotationEnd = radians;
        }
    }

    @Override
    public void setMoveControls(List<RailMoveControlPoint> controls) {
        moveControls = new ArrayList<>();
        if (controls == null) return;
        controls.stream()
                .filter(c -> c != null && c.offset() != null && Double.isFinite(c.position())
                        && c.position() > 1.0E-4 && c.position() < 1.0 - 1.0E-4
                        && Double.isFinite(c.offset().x) && Double.isFinite(c.offset().y) && Double.isFinite(c.offset().z))
                .sorted(Comparator.comparingDouble(RailMoveControlPoint::position))
                .limit(64)
                .forEach(c -> moveControls.add(new RailMoveControlPoint(c.position(), c.offset(),
                        c.rotation() == null ? Vec3.ZERO : c.rotation())));
    }

    @Override
    public Vec3 getRotation() {
        return railRotation == null ? Vec3.ZERO : railRotation;
    }

    @Override
    public void setRotation(Vec3 rotationRadians) {
        if (rotationRadians == null || !Double.isFinite(rotationRadians.x)
                || !Double.isFinite(rotationRadians.y) || !Double.isFinite(rotationRadians.z)) return;
        railRotation = rotationRadians;
    }

    @Override
    public Vec3 getRotationTranslation() {
        return railRotationTranslation;
    }

    @Override
    public void setRigidTransform(Vec3 rotationRadians, Vec3 translation) {
        if (rotationRadians == null || !Double.isFinite(rotationRadians.x)
                || !Double.isFinite(rotationRadians.y) || !Double.isFinite(rotationRadians.z)) return;
        if (translation != null && (!Double.isFinite(translation.x) || !Double.isFinite(translation.y)
                || !Double.isFinite(translation.z))) return;
        railRotation = rotationRadians;
        railRotationTranslation = translation;
    }

    @Override
    public Vec3 getUnrotatedPositionAt(double rawValue) {
        final boolean previous = computingRailRotationPivot;
        computingRailRotationPivot = true;
        try {
            return ((Rail) (Object) this).getPosition(rawValue);
        } finally {
            computingRailRotationPivot = previous;
        }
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
    public Map<String, ConfigResponder> getCustomResponders() {
        return customResponders;
    }

    @Override
    public void setCustomResponders(Map<String, ConfigResponder> customResponders) {
        this.customResponders = customResponders;
    }

    public void setOpeningDirectionRaw(int direction) {
        this.openingDirection = direction;
    }

    @Override
    public void setOpeningDirection(int direction) {
        if (getRenderReversed()) {
            if (direction == 1) direction = 2;
            else if (direction == 2) direction = 1;
        }
        this.openingDirection = direction;
    }

    @Override
    public int getOpeningDirection() {
        int direction = openingDirection;
        if (getRenderReversed()) {
            if (direction == 1) direction = 2;
            else if (direction == 2) direction = 1;
        }
        return direction;
    }

    @Override
    public int getOpeningDirectionRaw() {
        return openingDirection;
    }

    @Override
    public void setRailType(RailType railType) {
        this.railType = railType;
    }

    @Override
    public void partialCopyFrom(Rail other) {
        RailExtraSupplier oth = (RailExtraSupplier) other;
        setModelKey(oth.getModelKey());

        setVerticalCurveRadius(oth.getVerticalCurveRadius());
        setCustomConfigs(oth.getCustomConfigs());
        double length0 = other.getLength();
        double length1 = ((Rail) (Object) this).getLength();
        double k = length1 / length0;
        Map<Double, Float> src = new HashMap<>(oth.getRollAngleMap());
        Map<Double, Float> dst = new HashMap<>();
        for (Map.Entry<Double, Float> entry : src.entrySet()) {
            dst.put(entry.getKey() * k, entry.getValue());
        }
        setRollAngleMap(dst);
        Map<Double, Float> heightSrc = new HashMap<>(oth.getHeightOffsetMap());
        Map<Double, Float> heightDst = new HashMap<>();
        for (Map.Entry<Double, Float> entry : heightSrc.entrySet()) {
            heightDst.put(entry.getKey() * k, entry.getValue());
        }
        setHeightOffsetMap(heightDst);
        setMoveStart(oth.getMoveStart());
        setMoveEnd(oth.getMoveEnd());
        setMoveControls(oth.getMoveControls());
        setEndpointRotationStart(oth.getEndpointRotationStart());
        setEndpointRotationEnd(oth.getEndpointRotationEnd());
        setRigidTransform(oth.getRotation(), oth.getRotationTranslation());
        setOpeningDirection(oth.getOpeningDirection());
        setRollingOffset(oth.getRollingOffset());
        if (oth.getPathMode() == 1 && oth.getBezier() != null) {
            setBezier(oth.getBezier());
        } else if (getPathMode() != 0) {
            changePathMode(0);
        }
    }

    @Override
    public void setRollingOffset(float rollingOffset) {
        this.rollingOffset = rollingOffset;
    }

    @Override
    public float getRollingOffset() {
        return rollingOffset;
    }

    @Override
    public boolean isStraightOnly() {
        return (isStraight1 || (h1 == 0 && k1 == 0 && r1 == 0 && tStart1 == 0 && tEnd1 == 0)) && (isStraight2 || (h2 == 0 && k2 == 0 && r2 == 0 && tStart2 == 0 && tEnd2 == 0));
    }

    @Override
    public int getPathMode() {
        return pathMode;
    }

    @Override
    public BlockPos getPosStart() {
        return nodePosStart != null ? nodePosStart : roundPos(((Rail) (Object) this).getPosition(0));
    }

    @Override
    public BlockPos getPosEnd() {
        return nodePosEnd != null ? nodePosEnd : roundPos(((Rail) (Object) this).getPosition(((Rail) (Object) this).getLength()));
    }

    @Override
    public void changePathMode(int mode) {
        if (pathMode == mode) return;
        switch (mode) {
            case 0: genForSegmentsAndArcs(); break;
            case 1: genForBezier(); break;
        }
    }

    @Override
    public void setBezier(BezierCurve bezier) {
        this.bezier = bezier == null ? null : new BezierCurve(bezier);
        if (bezier != null) pathMode = 1;
    }

    @Override
    public BezierCurve getBezier() {
        return bezier == null ? null : new BezierCurve(bezier);
    }

    @Inject(method = "<init>(Lnet/minecraft/core/BlockPos;Lmtr/data/RailAngle;Lnet/minecraft/core/BlockPos;Lmtr/data/RailAngle;Lmtr/data/RailType;Lmtr/data/TransportMode;)V", at = @At("TAIL"))
    private void onCreate(BlockPos posStart, RailAngle facingStart, BlockPos posEnd, RailAngle facingEnd, RailType railType, TransportMode transportMode, CallbackInfo ci) {
        this.nodePosStart = posStart;
        this.nodePosEnd = posEnd;
        this.nodeFacingStart = facingStart;
        this.nodeFacingEnd = facingEnd;
        this.facingStart = facingStart;
        this.facingEnd = facingEnd;
        if (transportMode == TransportMode.TRAIN) {
            genForSegmentsAndArcs();
        } else {
            refreshRailAngle();
        }
    }

    private static BlockPos roundPos(Vec3 pos) {
        return new BlockPos((int) Math.floor(pos.x), (int) Math.floor(pos.y), (int) Math.floor(pos.z));
    }

    private void genForSegmentsAndArcs() {
        BlockPos start = nodePosStart;
        BlockPos end = nodePosEnd;
        RailAngle facingS = nodeFacingStart;
        RailAngle facingE = nodeFacingEnd;
        if (start == null || end == null) {
            start = roundPos(getPosition(0));
            end = roundPos(getPosition(getLength()));
        }
        if (facingS == null) facingS = facingStart;
        if (facingE == null) facingE = facingEnd;

        pathMode = 0;
        bezier = null;
        final int xStart = start.getX();
        final int zStart = start.getZ();
        final int xEnd = end.getX();
        final int zEnd = end.getZ();

        RailCalculator.Group group = RailCalculator.calculate(xStart, zStart, xEnd, zEnd, facingS.angleRadians, facingE.angleRadians);
        if (group != null) {
            h1 = group.first.h;
            k1 = group.first.k;
            r1 = group.first.r;
            tStart1 = group.first.tStart;
            tEnd1 = group.first.tEnd;
            reverseT1 = group.first.reverseT;
            isStraight1 = group.first.isStraight;

            h2 = group.second.h;
            k2 = group.second.k;
            r2 = group.second.r;
            tStart2 = group.second.tStart;
            tEnd2 = group.second.tEnd;
            reverseT2 = group.second.reverseT;
            isStraight2 = group.second.isStraight;
        }
        refreshRailAngle();
    }

    private void genForBezier() {
        BlockPos startPos = nodePosStart;
        BlockPos endPos = nodePosEnd;
        RailAngle facingS = nodeFacingStart;
        RailAngle facingE = nodeFacingEnd;
        if (startPos == null || endPos == null) {
            startPos = roundPos(getPosition(0));
            endPos = roundPos(getPosition(getLength()));
        }
        if (facingS == null) facingS = facingStart;
        if (facingE == null) facingE = facingEnd;

        Vec3 start = Vec3.atLowerCornerOf(startPos);
        Vec3 end = Vec3.atLowerCornerOf(endPos);
        double distance = Math.sqrt((start.x - end.x) * (start.x - end.x) + (start.z - end.z) * (start.z - end.z));
        Vec3 p1 = getCtrlPoint(facingS.angleRadians, start, distance / 2, 0);
        Vec3 p2 = getCtrlPoint(facingE.angleRadians, end, distance / 2, 0);
        bezier = new BezierCurve(0.1, start, p1, p2, end);
        pathMode = 1;
        refreshRailAngle();
    }

    private Vec3 getCtrlPoint(double rad, Vec3 base, double distance, float elevationAngle) {
        return new Vec3(0, 0, distance).yRot((float) (Math.PI / 2 - rad)).xRot(elevationAngle).add(base);
    }

    private void refreshRailAngle() {
        this.facingStart = getRailAngle(false);
        this.facingEnd = getRailAngle(true);
    }

    @Inject(method = "getLength", at = @At("HEAD"), cancellable = true, remap = false)
    private void getLength(CallbackInfoReturnable<Double> cir) {
        if (pathMode == 1 && bezier != null) {
            cir.setReturnValue(bezier.getLength());
            cir.cancel();
        }
    }

    @Shadow(remap = false) public abstract double getLength();
    @Shadow(remap = false) public abstract Vec3 getPosition(double distance);
    @Shadow(remap = false) public abstract RailAngle getRailAngle(boolean getEnd);

    @Inject(method = "getRailAngle", at = @At("HEAD"), cancellable = true, remap = false)
    private void getRailAngle(boolean getEnd, CallbackInfoReturnable<RailAngle> cir) {
        final double start;
		final double end;
		if (getEnd) {
			start = getLength();
			end = start - ACCEPT_THRESHOLD;
		} else {
			start = 0;
			end = ACCEPT_THRESHOLD;
		}
		final Vec3 pos1 = getPosition(start);
		final Vec3 pos2 = getPosition(end);
		RailAngle result =  RailAngleExtra.fromRadians(Math.atan2(pos2.z - pos1.z, pos2.x - pos1.x));
        cir.setReturnValue(result);
        cir.cancel();
        return;
    }

    @Inject(method = "isValid", at = @At("HEAD"), cancellable = true, remap = false)
    private void isValid(CallbackInfoReturnable<Boolean> cir) {
        boolean b1 = (h1 != 0 || k1 != 0 || h2 != 0 || k2 != 0 || r1 != 0 || r2 != 0 || tStart1 != 0 || tStart2 != 0 || tEnd1 != 0 || tEnd2 != 0 || (pathMode == 1 && bezier != null));
        RailAngle f1 = getRailAngle(false);
        RailAngle f2 = getRailAngle(true);
        boolean b2 = false;
        boolean b3 = false;
        float f3 = f1.angleDegrees - facingStart.angleDegrees;
        float f4 = f2.angleDegrees - facingEnd.angleDegrees;
        f3 = Math.abs(f3) % 180;
        f4 = Math.abs(f4) % 180;
        if (f3 < 0.3 || f3 > 179.7) b2 = true;
        if (f4 < 0.3 || f4 > 179.7) b3 = true;
        b2 = b2 && b3;

        cir.setReturnValue(b1 && b2);
        cir.cancel();
        return;
    }

    @Inject(method = "<init>(Ljava/util/Map;)V", at = @At("TAIL"), remap = false)
    private void fromMessagePack(Map<String, Value> map, CallbackInfo ci) {
        MessagePackHelper messagePackHelper = new MessagePackHelper(map);
        modelKey = messagePackHelper.getString("model_key", "");
        isSecondaryDir = messagePackHelper.getBoolean("is_secondary_dir", false);
        verticalCurveRadius = messagePackHelper.getFloat("vertical_curve_radius", 0);
        try {
			customConfigs = StringMapSerializer.deserialize(messagePackHelper.getString("custom_configs"));
		} catch (IOException e) {
			customConfigs = new HashMap<>();
		}
        try {
            rollAngleMap = DoubleFloatMapSerializer.deserialize(messagePackHelper.getString("roll_angle_map"));
        } catch (Exception e) {
            rollAngleMap = new HashMap<>();
        }
        try {
            heightOffsetMap = DoubleFloatMapSerializer.deserialize(messagePackHelper.getString("height_offset_map"));
        } catch (Exception e) {
            heightOffsetMap = new HashMap<>();
        }
        // Older verification builds stored one rigid translation as move_offset_*.
        // Migrate it to both endpoints so existing saved rails keep their position.
        final double legacyMoveX = messagePackHelper.getDouble("move_offset_x", 0.0);
        final double legacyMoveY = messagePackHelper.getDouble("move_offset_y", 0.0);
        final double legacyMoveZ = messagePackHelper.getDouble("move_offset_z", 0.0);
        moveStart = new Vec3(
                messagePackHelper.getDouble("move_start_x", legacyMoveX),
                messagePackHelper.getDouble("move_start_y", legacyMoveY),
                messagePackHelper.getDouble("move_start_z", legacyMoveZ));
        moveEnd = new Vec3(
                messagePackHelper.getDouble("move_end_x", legacyMoveX),
                messagePackHelper.getDouble("move_end_y", legacyMoveY),
                messagePackHelper.getDouble("move_end_z", legacyMoveZ));
        setMoveControls(deserializeMoveControls(messagePackHelper.getString("move_controls", "")));
        endpointRotationStart = new Vec3(
                messagePackHelper.getDouble("endpoint_rot_start_x", 0.0),
                messagePackHelper.getDouble("endpoint_rot_start_y", 0.0),
                messagePackHelper.getDouble("endpoint_rot_start_z", 0.0));
        endpointRotationEnd = new Vec3(
                messagePackHelper.getDouble("endpoint_rot_end_x", 0.0),
                messagePackHelper.getDouble("endpoint_rot_end_y", 0.0),
                messagePackHelper.getDouble("endpoint_rot_end_z", 0.0));
        railRotation = new Vec3(
                messagePackHelper.getDouble("rotation_x", 0.0),
                messagePackHelper.getDouble("rotation_y", 0.0),
                messagePackHelper.getDouble("rotation_z", 0.0));
        final double rotationTx = messagePackHelper.getDouble("rotation_t_x", Double.NaN);
        final double rotationTy = messagePackHelper.getDouble("rotation_t_y", Double.NaN);
        final double rotationTz = messagePackHelper.getDouble("rotation_t_z", Double.NaN);
        railRotationTranslation = Double.isFinite(rotationTx) && Double.isFinite(rotationTy) && Double.isFinite(rotationTz)
                ? new Vec3(rotationTx, rotationTy, rotationTz) : null;
        openingDirection = messagePackHelper.getInt("opening_direction", 0);
        rollingOffset = messagePackHelper.getFloat("rolling_offset", 1.435F / 2F);
        pathMode = messagePackHelper.getInt("path_mode", 0);
        if (pathMode == 1) {
            bezier = new BezierCurve(map);
            refreshRailAngle();
        }
    }

    @Inject(method = "toMessagePack", at = @At("TAIL"), remap = false)
    private void toMessagePack(MessagePacker messagePacker, CallbackInfo ci) throws IOException {
        messagePacker.packString("model_key").packString(modelKey);
        messagePacker.packString("is_secondary_dir").packBoolean(isSecondaryDir);
        messagePacker.packString("vertical_curve_radius").packFloat(verticalCurveRadius);
        String res;
		try {
			res = StringMapSerializer.serializeToString(customConfigs);
		} catch (IOException e) {
			res = "";
		}
		messagePacker.packString("custom_configs").packString(res);
        String res2;
        try {
			res2 = DoubleFloatMapSerializer.serializeToString(rollAngleMap);
		} catch (Exception e) {
			res2 = "";
		}
        messagePacker.packString("roll_angle_map").packString(res2);
        String resHeight;
        try {
            resHeight = DoubleFloatMapSerializer.serializeToString(heightOffsetMap);
        } catch (Exception e) {
            resHeight = "";
        }
        messagePacker.packString("height_offset_map").packString(resHeight);
        messagePacker.packString("move_start_x").packDouble(moveStart.x);
        messagePacker.packString("move_start_y").packDouble(moveStart.y);
        messagePacker.packString("move_start_z").packDouble(moveStart.z);
        messagePacker.packString("move_end_x").packDouble(moveEnd.x);
        messagePacker.packString("move_end_y").packDouble(moveEnd.y);
        messagePacker.packString("move_end_z").packDouble(moveEnd.z);
        messagePacker.packString("rotation_x").packDouble(getRotation().x);
        messagePacker.packString("rotation_y").packDouble(getRotation().y);
        messagePacker.packString("rotation_z").packDouble(getRotation().z);
        messagePacker.packString("rotation_t_x").packDouble(railRotationTranslation == null ? Double.NaN : railRotationTranslation.x);
        messagePacker.packString("rotation_t_y").packDouble(railRotationTranslation == null ? Double.NaN : railRotationTranslation.y);
        messagePacker.packString("rotation_t_z").packDouble(railRotationTranslation == null ? Double.NaN : railRotationTranslation.z);
        messagePacker.packString("move_controls").packString(serializeMoveControls(moveControls));
        messagePacker.packString("endpoint_rot_start_x").packDouble(getEndpointRotationStart().x);
        messagePacker.packString("endpoint_rot_start_y").packDouble(getEndpointRotationStart().y);
        messagePacker.packString("endpoint_rot_start_z").packDouble(getEndpointRotationStart().z);
        messagePacker.packString("endpoint_rot_end_x").packDouble(getEndpointRotationEnd().x);
        messagePacker.packString("endpoint_rot_end_y").packDouble(getEndpointRotationEnd().y);
        messagePacker.packString("endpoint_rot_end_z").packDouble(getEndpointRotationEnd().z);
        messagePacker.packString("opening_direction").packInt(openingDirection);
        messagePacker.packString("rolling_offset").packFloat(rollingOffset);
        messagePacker.packString("path_mode").packInt(pathMode);
        if (pathMode == 1 && bezier != null) {
            bezier.save(messagePacker);
        }
    }

    @Inject(method = "messagePackLength", at = @At("TAIL"), cancellable = true, remap = false)
    private void messagePackLength(CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(cir.getReturnValue() + 28 + (pathMode == 1 && bezier != null ? 1 : 0));
    }

    private final int NTE_PACKET_EXTRA_MAGIC = 0x25141425;
    private static final int NTE_HEIGHT_PACKET_MAGIC = 0x48454947; // "HEIG"
    private static final int NTE_MOVE_PACKET_MAGIC = 0x4D4F5645; // "MOVE"
    private static final int NTE_MOVE2_PACKET_MAGIC = 0x4D564532; // "MVE2": start xyz + end xyz
    private static final int NTE_ROT_PACKET_MAGIC = 0x524F5433; // "ROT3": Euler radians xyz
    private static final int NTE_ROT4_PACKET_MAGIC = 0x524F5434; // "ROT4": Euler radians xyz + world T xyz
    private static final int NTE_CTRL_PACKET_MAGIC = 0x4354524C; // "CTRL": interior shaping points
    private static final int NTE_CTL2_PACKET_MAGIC = 0x43544C32; // "CTL2": points with rotation
    private static final int NTE_EROT_PACKET_MAGIC = 0x45524F54; // "EROT": endpoint accumulators

    private static String serializeMoveControls(List<RailMoveControlPoint> controls) {
        StringBuilder sb = new StringBuilder();
        for (RailMoveControlPoint c : controls) {
            if (sb.length() > 0) sb.append(';');
            sb.append(c.position()).append(':').append(c.offset().x).append(':')
                    .append(c.offset().y).append(':').append(c.offset().z).append(':')
                    .append(c.rotation().x).append(':').append(c.rotation().y).append(':').append(c.rotation().z);
        }
        return sb.toString();
    }

    private static List<RailMoveControlPoint> deserializeMoveControls(String encoded) {
        List<RailMoveControlPoint> result = new ArrayList<>();
        if (encoded == null || encoded.isEmpty()) return result;
        for (String item : encoded.split(";")) {
            String[] p = item.split(":");
            if (p.length != 4 && p.length != 7) continue;
            try {
                double t = Double.parseDouble(p[0]);
                double x = Double.parseDouble(p[1]), y = Double.parseDouble(p[2]), z = Double.parseDouble(p[3]);
                Vec3 rotation = p.length == 7
                        ? new Vec3(Double.parseDouble(p[4]), Double.parseDouble(p[5]), Double.parseDouble(p[6]))
                        : Vec3.ZERO;
                if (Double.isFinite(t) && Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
                        && Double.isFinite(rotation.x) && Double.isFinite(rotation.y) && Double.isFinite(rotation.z)
                        && t > 1.0E-4 && t < 1.0 - 1.0E-4 && result.size() < 64) {
                    result.add(new RailMoveControlPoint(t, new Vec3(x, y, z), rotation));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        result.sort(Comparator.comparingDouble(RailMoveControlPoint::position));
        return result;
    }

    @Inject(method = "<init>(Lnet/minecraft/network/FriendlyByteBuf;)V", at = @At("TAIL"))
    private void fromPacket(FriendlyByteBuf packet, CallbackInfo ci) {
        if (!Main.enableRegistry) return;
        if (packet.readableBytes() <= 4) return;
        if (packet.readInt() != NTE_PACKET_EXTRA_MAGIC) {
            packet.readerIndex(packet.readerIndex() - 4);
            return;
        }
        modelKey = packet.readUtf();
        isSecondaryDir = packet.readBoolean();
        verticalCurveRadius = packet.readFloat();
        try {
			customConfigs = StringMapSerializer.deserialize(packet.readUtf());
		} catch (IOException e) {
			customConfigs = new HashMap<>();
		}
        try {
            rollAngleMap = DoubleFloatMapSerializer.deserialize(packet.readUtf());
        } catch (Exception e) {
            rollAngleMap = new HashMap<>();
        }
        openingDirection = packet.readInt();
        rollingOffset = packet.readFloat();
        pathMode = packet.readInt();
        if (pathMode == 1) {
            bezier = new BezierCurve(packet);
            refreshRailAngle();
        }
        // Optional trailing extension. Rail packets can share a buffer with
        // other data, so never treat arbitrary trailing bytes as our string:
        // only consume them when our own marker is present.
        while (packet.readableBytes() >= 4) {
            final int markerIndex = packet.readerIndex();
            final int marker = packet.readInt();
            if (marker == NTE_HEIGHT_PACKET_MAGIC) {
                try {
                    heightOffsetMap = DoubleFloatMapSerializer.deserialize(packet.readUtf());
                } catch (Exception e) {
                    heightOffsetMap = new HashMap<>();
                }
            } else if (marker == NTE_MOVE_PACKET_MAGIC && packet.readableBytes() >= 24) {
                Vec3 legacy = new Vec3(packet.readDouble(), packet.readDouble(), packet.readDouble());
                moveStart = legacy;
                moveEnd = legacy;
            } else if (marker == NTE_MOVE2_PACKET_MAGIC && packet.readableBytes() >= 48) {
                moveStart = new Vec3(packet.readDouble(), packet.readDouble(), packet.readDouble());
                moveEnd = new Vec3(packet.readDouble(), packet.readDouble(), packet.readDouble());
            } else if (marker == NTE_ROT_PACKET_MAGIC && packet.readableBytes() >= 24) {
                railRotation = new Vec3(packet.readDouble(), packet.readDouble(), packet.readDouble());
                railRotationTranslation = null; // legacy midpoint-pivot orientation
            } else if (marker == NTE_ROT4_PACKET_MAGIC && packet.readableBytes() >= 48) {
                railRotation = new Vec3(packet.readDouble(), packet.readDouble(), packet.readDouble());
                final double tx = packet.readDouble(), ty = packet.readDouble(), tz = packet.readDouble();
                railRotationTranslation = Double.isFinite(tx) && Double.isFinite(ty) && Double.isFinite(tz)
                        ? new Vec3(tx, ty, tz) : null;
            } else if (marker == NTE_CTRL_PACKET_MAGIC && packet.readableBytes() >= 4) {
                final int markerBodyIndex = packet.readerIndex();
                final int count = packet.readInt();
                if (count >= 0 && count <= 64 && packet.readableBytes() >= count * 32) {
                    List<RailMoveControlPoint> parsed = new ArrayList<>();
                    for (int i = 0; i < count; i++) {
                        parsed.add(new RailMoveControlPoint(packet.readDouble(),
                                new Vec3(packet.readDouble(), packet.readDouble(), packet.readDouble())));
                    }
                    setMoveControls(parsed);
                } else {
                    packet.readerIndex(markerBodyIndex);
                    break;
                }
            } else if (marker == NTE_CTL2_PACKET_MAGIC && packet.readableBytes() >= 4) {
                final int markerBodyIndex = packet.readerIndex();
                final int count = packet.readInt();
                if (count >= 0 && count <= 64 && packet.readableBytes() >= count * 56) {
                    List<RailMoveControlPoint> parsed = new ArrayList<>();
                    for (int i = 0; i < count; i++) {
                        parsed.add(new RailMoveControlPoint(packet.readDouble(),
                                new Vec3(packet.readDouble(), packet.readDouble(), packet.readDouble()),
                                new Vec3(packet.readDouble(), packet.readDouble(), packet.readDouble())));
                    }
                    setMoveControls(parsed);
                } else {
                    packet.readerIndex(markerBodyIndex);
                    break;
                }
            } else if (marker == NTE_EROT_PACKET_MAGIC && packet.readableBytes() >= 48) {
                endpointRotationStart = new Vec3(packet.readDouble(), packet.readDouble(), packet.readDouble());
                endpointRotationEnd = new Vec3(packet.readDouble(), packet.readDouble(), packet.readDouble());
            } else {
                packet.readerIndex(markerIndex);
                break;
            }
        }
    }

    @Inject(method = "writePacket", at = @At("TAIL"))
    private void toPacket(FriendlyByteBuf packet, CallbackInfo ci) {
        if (!Main.enableRegistry) return;
        packet.writeInt(NTE_PACKET_EXTRA_MAGIC);
        packet.writeUtf(modelKey);
        packet.writeBoolean(isSecondaryDir);
        packet.writeFloat(verticalCurveRadius);
        String res;
		try {
			res = StringMapSerializer.serializeToString(customConfigs);
		} catch (IOException e) {
			res = "";
		}
		packet.writeUtf(res);
        String res2;
        try {
			res2 = DoubleFloatMapSerializer.serializeToString(rollAngleMap);
        } catch (Exception e) {
            res2 = "";
        }
        packet.writeUtf(res2);
        packet.writeInt(openingDirection);
        packet.writeFloat(rollingOffset);
        packet.writeInt(pathMode);
        if (pathMode == 1 && bezier != null) {
            bezier.save(packet);
        }
        String resHeight;
        try {
            resHeight = DoubleFloatMapSerializer.serializeToString(heightOffsetMap);
        } catch (Exception e) {
            resHeight = "";
        }
        packet.writeInt(NTE_HEIGHT_PACKET_MAGIC);
        packet.writeUtf(resHeight);
        packet.writeInt(NTE_MOVE2_PACKET_MAGIC);
        packet.writeDouble(moveStart.x);
        packet.writeDouble(moveStart.y);
        packet.writeDouble(moveStart.z);
        packet.writeDouble(moveEnd.x);
        packet.writeDouble(moveEnd.y);
        packet.writeDouble(moveEnd.z);
        Vec3 rotation = getRotation();
        packet.writeInt(NTE_ROT4_PACKET_MAGIC);
        packet.writeDouble(rotation.x);
        packet.writeDouble(rotation.y);
        packet.writeDouble(rotation.z);
        Vec3 translation = railRotationTranslation;
        packet.writeDouble(translation == null ? Double.NaN : translation.x);
        packet.writeDouble(translation == null ? Double.NaN : translation.y);
        packet.writeDouble(translation == null ? Double.NaN : translation.z);
        packet.writeInt(NTE_CTL2_PACKET_MAGIC);
        packet.writeInt(moveControls.size());
        for (RailMoveControlPoint c : moveControls) {
            packet.writeDouble(c.position());
            packet.writeDouble(c.offset().x);
            packet.writeDouble(c.offset().y);
            packet.writeDouble(c.offset().z);
            vector(packet, c.rotation());
        }
        packet.writeInt(NTE_EROT_PACKET_MAGIC);
        vector(packet, getEndpointRotationStart());
        vector(packet, getEndpointRotationEnd());
    }

    private static void vector(FriendlyByteBuf packet, Vec3 value) {
        packet.writeDouble(value.x);
        packet.writeDouble(value.y);
        packet.writeDouble(value.z);
    }

    @Redirect(method = "renderSegment", remap = false, at = @At(value = "INVOKE", target = "Ljava/lang/Math;round(D)J"))
    private long redirectRenderSegmentRound(double r) {
        if (ClientConfig.getRailRenderLevel() < 2) return Math.round(r);

        Rail instance = (Rail)(Object)this;
        if (instance.railType == RailType.NONE) {
            return Math.round(r);
        } else {
            return Math.round(r / RailModelRegistry.getProperty(RailRenderDispatcher.getModelKeyForRender(instance)).repeatInterval);
        }
    }

    private float vTheta;

    private static final int CABLE_CURVATURE_SCALE = 1000;
	private static final int MAX_CABLE_DIP = 8;

    private double _getPositionY(double value) {
		final double length = getLength();

		if (railType.railSlopeStyle == RailType.RailSlopeStyle.CABLE) {
			if (value < 0.5) {
				return yStart;
			} else if (value > length - 0.5) {
				return yEnd;
			}

			final double offsetValue = value - 0.5;
			final double offsetLength = length - 1;
			final double posY = yStart + (yEnd - yStart) * offsetValue / offsetLength;
			final double dip = offsetLength * offsetLength / 4 / CABLE_CURVATURE_SCALE;
			return posY + (dip > MAX_CABLE_DIP ? MAX_CABLE_DIP / dip : 1) * (offsetValue - offsetLength) * offsetValue / CABLE_CURVATURE_SCALE;
		} else {
			final double intercept = length / 2;
			final double yChange;
			final double yInitial;
			final double offsetValue;

			if (value < intercept) {
				yChange = (yEnd - yStart) / 2D;
				yInitial = yStart;
				offsetValue = value;
			} else {
				yChange = (yStart - yEnd) / 2D;
				yInitial = yEnd;
				offsetValue = length - value;
			}

			return yChange * offsetValue * offsetValue / (intercept * intercept) + yInitial;
		}
	}

    @Inject(method = "getPositionY", at = @At("HEAD"), cancellable = true, remap = false)
    private void onGetPositionY(double rawValue, CallbackInfoReturnable<Double> cir) {
        if (((Rail)(Object)this).railType.railSlopeStyle == RailType.RailSlopeStyle.CABLE) {
            cir.setReturnValue(_getPositionY(rawValue) + railExtraYOffset(rawValue));
            cir.cancel();
            return;
        }
        double H = Math.abs(yEnd - yStart);
        double L = ((Rail)(Object)this).getLength();
        int sign = yStart < yEnd ? 1 : -1;
        double maxRadius = (H == 0) ? 0 : Math.abs((H * H + L * L) / (H * 4));
        double result = 0d;
        if (pathMode == 1) {
            if (bezier != null) {
                result = bezier.getPosition(rawValue).y;
            }
        } else if (verticalCurveRadius < 0) {
            result = sign * (rawValue / L) * H + yStart;
        } else if (verticalCurveRadius == 0 || verticalCurveRadius > maxRadius) {
            result  = _getPositionY(rawValue);
        } else {
            if (vTheta == 0) vTheta = RailExtraSupplier.getVTheta((Rail)(Object)this, verticalCurveRadius);
            if (!Double.isFinite(vTheta)) {
                result = _getPositionY(rawValue);
            } else {
                float curveL = Mth.sin(vTheta) * verticalCurveRadius;
                float curveH = (1 - Mth.cos(vTheta)) * verticalCurveRadius;
                if (rawValue < curveL) {
                    float r = (float)rawValue;
                    result = sign * (verticalCurveRadius - Math.sqrt(verticalCurveRadius * verticalCurveRadius - r * r)) + yStart;
                } else if (rawValue > L - curveL) {
                    float r = (float)(L - rawValue);
                    result = -sign * (verticalCurveRadius - Math.sqrt(verticalCurveRadius * verticalCurveRadius - r * r)) + yEnd;
                } else {
                    result = sign * (((rawValue - curveL) / (L - 2 * curveL)) * (H - 2 * curveH) + curveH) + yStart;
                }
            }
        }
        result += railExtraYOffset(rawValue);
        cir.setReturnValue(result);
        cir.cancel();
        return;
    }

    @Inject(method = "getPosition", at = @At("HEAD"), cancellable = true, remap = false)
    private void getPosition(double rawValue, CallbackInfoReturnable<Vec3> cir) {
        if (pathMode != 1 || bezier == null) return;
        BezierCurve.Vec3 pos = bezier.getPosition(rawValue);
        final Vec3 move = getMoveAt(rawValue);
        Vec3 result = new Vec3(pos.x, pos.y, pos.z).add(0.5, 0, 0.5).add(0, railExtraYOffset(rawValue), 0)
                .add(move.x, 0, move.z);
        if (!computingRailRotationPivot) result = applyRailRotation(result);
        cir.setReturnValue(result);
        cir.cancel();
    }

    @Inject(method = "getPosition", at = @At("RETURN"), cancellable = true, remap = false)
    private void afterGetPosition(double rawValue, CallbackInfoReturnable<Vec3> cir) {
        if (pathMode == 1 && bezier != null) return;
        Vec3 base = cir.getReturnValue();
        if (base == null) return;
        final Vec3 move = getMoveAt(rawValue);
        if (move.x != 0 || move.z != 0) {
            // Y is already supplied by getPositionY via railExtraYOffset.
            base = base.add(move.x, 0, move.z);
        }
        if (!computingRailRotationPivot) base = applyRailRotation(base);
        cir.setReturnValue(base);
    }

    /**
     * Only the endpoint edited through the move tool is displaced; the other
     * endpoint stays attached to its original location.
     *
     * A linear fade would shear the whole alignment into a stretched straight
     * chord. Instead fade each end's influence with a quintic smootherstep:
     * w(u) = 1 - (6u^5 - 15u^4 + 10u^3). Its first AND second derivatives are
     * zero at u=0 and u=1, so adding the displacement to the original MTR curve
     * preserves both the endpoint tangents and curvature. The result is a
     * smooth transition bend (for sideways or diagonal movement), not a rigid
     * stretch or a kink at either attachment.
     */
    private Vec3 getMoveAt(double rawValue) {
        final Vec3 start = getMoveStart(), end = getMoveEnd();
        final double length = ((Rail) (Object) this).getLength();
        final double u = length > 1.0E-9 ? Math.max(0.0, Math.min(1.0, rawValue / length)) : 0.0;
        Vec3 result = interpolateEndpoints(start, end, u);
        final List<RailMoveControlPoint> controls = getMoveControls();
        if (controls == null || controls.isEmpty()) return result;
        double x = result.x, y = result.y, z = result.z;
        for (int i = 0; i < controls.size(); i++) {
            final RailMoveControlPoint control = controls.get(i);
            final double left = i == 0 ? 0.0 : controls.get(i - 1).position();
            final double right = i == controls.size() - 1 ? 1.0 : controls.get(i + 1).position();
            final double weight = cardinalBump(u, control.position(), left, right);
            if (weight == 0) continue;
            x += control.offset().x * weight;
            y += control.offset().y * weight;
            z += control.offset().z * weight;
        }
        result = new Vec3(x, y, z);
        return result;
    }

    private static double smootherstep(double u) {
        final double t = Math.max(0.0, Math.min(1.0, u));
        return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
    }

    private static Vec3 interpolateEndpoints(Vec3 start, Vec3 end, double u) {
        if ((start.x == 0 && start.y == 0 && start.z == 0)
                && (end.x == 0 && end.y == 0 && end.z == 0)) return Vec3.ZERO;
        final double endWeight = smootherstep(u);
        final double startWeight = 1.0 - endWeight;
        return new Vec3(
                start.x * startWeight + end.x * endWeight,
                start.y * startWeight + end.y * endWeight,
                start.z * startWeight + end.z * endWeight);
    }

    /**
     * C2 cardinal bump: exactly 1 at its own control point and 0 at both
     * adjacent anchors. Neighbouring bumps overlap smoothly. Adding a point
     * with zero offset therefore does not alter the existing curve.
     */
    private static double cardinalBump(double u, double at, double left, double right) {
        if (u <= left || u >= right) return 0.0;
        if (u <= at) return (at - left) <= 1.0E-12 ? 0.0 : smootherstep((u - left) / (at - left));
        return (right - at) <= 1.0E-12 ? 0.0 : 1.0 - smootherstep((u - at) / (right - at));
    }

    @Override
    public Vec3 getMoveOffsetAt(double rawValue) {
        return getMoveAt(rawValue);
    }

    @Override
    public Vec3 getRotationPivotPoint() {
        return getRailRotationPivot();
    }

    private Vec3 getRailRotationPivot() {
        if (railRotationPivotCache != null) return railRotationPivotCache;
        final double rawMid = ((Rail) (Object) this).getLength() * 0.5;
        final boolean previousFlag = computingRailRotationPivot;
        computingRailRotationPivot = true;
        final Vec3 unrotated;
        try {
            unrotated = ((Rail) (Object) this).getPosition(rawMid);
        } finally {
            computingRailRotationPivot = previousFlag;
        }
        final Vec3 move = getMoveAt(rawMid);
        final double extraY = railExtraYOffset(rawMid);
        railRotationPivotCache = new Vec3(unrotated.x - move.x, unrotated.y - extraY, unrotated.z - move.z);
        return railRotationPivotCache;
    }

    private Vec3 applyRailRotation(Vec3 position) {
        final Vec3 rotation = getRotation();
        final Vec3 translation = railRotationTranslation;
        final boolean identity = rotation.x == 0 && rotation.y == 0 && rotation.z == 0;
        if (identity && translation == null) return position;
        if (translation != null) {
            final double[] rotated = RailExtraSupplier.rotateVector(position.x, position.y, position.z,
                    rotation.x, rotation.y, rotation.z);
            return new Vec3(rotated[0] + translation.x, rotated[1] + translation.y, rotated[2] + translation.z);
        }
        // Backward compatibility: candidates before ROT4 stored only Euler
        // angles about the original rail midpoint.
        final Vec3 pivot = getRailRotationPivot();
        final double dx = position.x - pivot.x, dy = position.y - pivot.y, dz = position.z - pivot.z;
        final double[] rotated = RailExtraSupplier.rotateVector(dx, dy, dz, rotation.x, rotation.y, rotation.z);
        return new Vec3(pivot.x + rotated[0], pivot.y + rotated[1], pivot.z + rotated[2]);
    }

    private double railExtraYOffset(double rawValue) {
        double heightOffset = RailExtraSupplier.getHeightOffset((Rail) (Object) this, rawValue);
        double moveY = getMoveAt(rawValue).y;
        float roll = RailExtraSupplier.getRollAngle((Rail) (Object) this, rawValue);
        if (roll == 0) return heightOffset + moveY;
        double dy = new Vec2(getRollingOffset(), 0).rotateRad(roll).z;
        return Math.abs(dy) + heightOffset + moveY;
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, remap = false)
    private void renderBezier(RenderRail callback, float offsetRadius1, float offsetRadius2, CallbackInfo ci) {
        if (pathMode != 1 || bezier == null) return;
        Rail rail = (Rail) (Object) this;
        final double count = rail.getLength();
        if (count <= 0 || !Double.isFinite(count)) {
            ci.cancel();
            return;
        }
        final double increment = count / Math.max(1.0, Math.round(count));
        final Vector3f a = new Vector3f(offsetRadius1, 0, 0);
        final Vector3f b = new Vector3f(offsetRadius2, 0, 0);

        for (double i = 0; i < count - 0.1; i += increment) {
            Matrix4f mat0 = getLookAtMat(rail, i);
            Matrix4f mat1 = getLookAtMat(rail, i + increment);
            final Vector3f corner1 = mat0.transform(a);
            final Vector3f corner2 = mat0.transform(b);
            final Vector3f corner3 = mat1.transform(b);
            final Vector3f corner4 = mat1.transform(a);
            final float y1 = mat0.transform(Vector3f.ZERO).y();
            final float y2 = mat1.transform(Vector3f.ZERO).y();
            callback.renderRail(corner1.x(), corner1.z(), corner2.x(), corner2.z(), corner3.x(), corner3.z(), corner4.x(), corner4.z(), y1, y2);
        }
        ci.cancel();
    }

    private static final double HALF_ACCEPT_THRESHOLD = ACCEPT_THRESHOLD / 2;

    private Matrix4f getLookAtMat(Rail rail, double value) {
        if (value < HALF_ACCEPT_THRESHOLD) value = HALF_ACCEPT_THRESHOLD;
        else if (value + HALF_ACCEPT_THRESHOLD > rail.getLength()) value = rail.getLength() - HALF_ACCEPT_THRESHOLD;
        Vec3 from = rail.getPosition(value - HALF_ACCEPT_THRESHOLD);
        Vec3 to = rail.getPosition(value + HALF_ACCEPT_THRESHOLD);
        Vec3 mid = from.add(to).scale(0.5F);
        float roll = RailExtraSupplier.getRollAngle(rail, value);
        return BakedRail.getLookAtMat(mid, from, to, roll, 0, isSecondaryDir);
    }

    private static final FriendlyByteBuf hashBuilder = new FriendlyByteBuf(Unpooled.buffer());
    private byte[] dataBytes;
    private int hashCode;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        if (dataBytes == null) createDataBytes();
        if (((RailMixin)o).dataBytes == null) ((RailMixin)o).createDataBytes();
        return Arrays.equals(dataBytes, ((RailMixin)o).dataBytes);
    }

    @Override
    public int hashCode() {
        if (dataBytes == null) createDataBytes();
        return hashCode;
    }

    private void createDataBytes() {
        hashBuilder.clear();
        ((Rail)(Object)this).writePacket(hashBuilder);
        dataBytes = new byte[hashBuilder.writerIndex()];
        hashBuilder.getBytes(0, dataBytes);
        hashCode = Arrays.hashCode(dataBytes);
    }
}
