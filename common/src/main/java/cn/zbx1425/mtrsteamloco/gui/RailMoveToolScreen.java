package cn.zbx1425.mtrsteamloco.gui;

import cn.zbx1425.mtrsteamloco.MainClient;
import cn.zbx1425.mtrsteamloco.data.BezierCurve;
import cn.zbx1425.mtrsteamloco.data.RailExtraSupplier;
import cn.zbx1425.mtrsteamloco.data.RailMoveControlPoint;
import cn.zbx1425.mtrsteamloco.network.PacketUpdateRail;
import cn.zbx1425.mtrsteamloco.render.RailPicker;
import cn.zbx1425.mtrsteamloco.render.RenderSpace;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import mtr.client.ClientData;
import mtr.client.IDrawing;
import mtr.data.Rail;
import net.minecraft.client.Minecraft;
#if MC_VERSION >= "12000"
import net.minecraft.client.gui.GuiGraphics;
#else
#endif
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
#if MC_VERSION >= "12000"
import org.joml.Matrix4f;
#else
import com.mojang.math.Matrix4f;
#endif

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * In-world advanced rail shaping tool.
 *
 * A selected oriented rail has movable raw-start/end offsets in its local frame,
 * optional interior cardinal free points, and a 3D Euler rotation around the
 * original MTR midpoint. Endpoint selection can be changed through connection
 * markers; every edit is undoable and can be saved as a portable shape preset.
 */
public class RailMoveToolScreen extends Screen {
    private static final double AXIS_LENGTH = 2.0;
    private static final double CUBE_HALF = 0.105;
    private static final double ROTATION_RADIUS = 0.88;
    private static final double SNAP_RADIUS = 1.0;
    private static final double CONNECTION_NEAR_RADIUS = 2.2;
    private static final double CONNECTION_MARKER_HEIGHT = 0.32;
    private static final int HANDLE_CENTER = 0;
    private static final int HANDLE_X = 1;
    private static final int HANDLE_Y = 2;
    private static final int HANDLE_Z = 3;
    private static final int MAX_HISTORY = 80;
    private static final int MAX_CONTROLS = 16;

    private static RailMoveToolScreen active;
    private static RailKey lastEdited;

    private final Minecraft minecraft;
    private final Supplier<Screen> parent;
    private final boolean originalHideGui;
    private BlockPos posStart, posEnd;
    private RailKey currentKey;
    private Rail fallbackRail;

    private double camX, camY, camZ;
    private float camYaw, camPitch;
    private boolean keyForward, keyBack, keyLeft, keyRight;
    private boolean orbiting, panning;
    private boolean draggingAxis;
    private int dragHandle = -1;
    private double lastDragX, lastDragY;
    private int rotatingAxis = -1;
    private double rotationDragLastAngle;
    private Vec3 rotationDragPivotWorld;
    private int selectedControlIndex = -1;
    private int selectedBezierHandle = -1;
    private boolean draggingBezier;
    private boolean placingFreePoint;
    private boolean moved;
    private boolean dragHistoryCaptured;
    private boolean snapEnabled = true;
    private int snapTargetEnd = 0; // 0 auto, 1 start, 2 end
    private RailKey snapTargetKey;
    private String snapStatus = "";

    private EditBox inputX, inputY, inputZ, rotInputX, rotInputY, rotInputZ;
    private EditBox presetNameInput;
    private final Deque<EditState> undoStack = new ArrayDeque<>();
    private final Deque<EditState> redoStack = new ArrayDeque<>();

    private Modal modal = Modal.NONE;
    private final List<EndpointRef> connectionChoices = new ArrayList<>();
    private EndpointRef hoverConnection;
    private List<RailShapePreset> presets = new ArrayList<>();

    private enum Modal { NONE, CONNECTION, SAVE_PRESET, SELECT_PRESET }

    private record EndpointRef(BlockPos start, BlockPos end) { }

    private record RailKey(ResourceLocation dim, BlockPos a, BlockPos b) {
        static RailKey of(ResourceLocation dim, BlockPos first, BlockPos second) {
            return first.asLong() <= second.asLong()
                    ? new RailKey(dim, first.immutable(), second.immutable())
                    : new RailKey(dim, second.immutable(), first.immutable());
        }
    }

    private static final class ConnectionCluster {
        final Vec3 point;
        final List<EndpointRef> refs = new ArrayList<>();
        ConnectionCluster(Vec3 point) { this.point = point; }
    }

    private static final class EditState {
        final Vec3 moveStart, moveEnd, rotation, rotationTranslation, endpointRotationStart, endpointRotationEnd;
        final List<RailMoveControlPoint> controls;
        final Map<Double, Float> rollAngleMap, heightOffsetMap;
        final float rollingOffset, verticalCurveRadius;
        final BezierCurve bezier;

        EditState(RailExtraSupplier s) {
            moveStart = s.getMoveStart();
            moveEnd = s.getMoveEnd();
            rotation = s.getRotation();
            rotationTranslation = s.getRotationTranslation();
            endpointRotationStart = s.getEndpointRotationStart();
            endpointRotationEnd = s.getEndpointRotationEnd();
            controls = new ArrayList<>();
            for (RailMoveControlPoint c : s.getMoveControls()) controls.add(new RailMoveControlPoint(c.position(), c.offset(), c.rotation()));
            rollAngleMap = s.getRollAngleMap() == null ? new HashMap<>() : new HashMap<>(s.getRollAngleMap());
            heightOffsetMap = s.getHeightOffsetMap() == null ? new HashMap<>() : new HashMap<>(s.getHeightOffsetMap());
            rollingOffset = s.getRollingOffset();
            verticalCurveRadius = s.getVerticalCurveRadius();
            bezier = s.getPathMode() == 1 ? s.getBezier() : null;
        }

        EditState(RailShapePreset p, RailExtraSupplier target) {
            moveStart = p.moveStart;
            moveEnd = p.moveEnd;
            rotation = p.rotation;
            final Vec3 reference = target.getRotationPivotPoint();
            final double[] rotatedReference = RailExtraSupplier.rotateVector(reference.x, reference.y, reference.z,
                    rotation.x, rotation.y, rotation.z);
            rotationTranslation = new Vec3(
                    p.rotationTranslationRelative.x + reference.x - rotatedReference[0],
                    p.rotationTranslationRelative.y + reference.y - rotatedReference[1],
                    p.rotationTranslationRelative.z + reference.z - rotatedReference[2]);
            endpointRotationStart = p.endpointRotationStart;
            endpointRotationEnd = p.endpointRotationEnd;
            controls = new ArrayList<>(p.controls);
            rollAngleMap = new HashMap<>(p.rollAngleMap);
            heightOffsetMap = new HashMap<>(p.heightOffsetMap);
            rollingOffset = p.rollingOffset;
            verticalCurveRadius = p.verticalCurveRadius;
            if (p.bezierMode && p.bezierOffsets.size() >= 2) {
                Vec3 origin = ((Rail) (Object) target).getPosition(0);
                List<BezierCurve.Vec3> points = new ArrayList<>();
                for (Vec3 offset : p.bezierOffsets) {
                    points.add(new BezierCurve.Vec3(origin.x + offset.x, origin.y + offset.y, origin.z + offset.z));
                }
                bezier = new BezierCurve(p.bezierEpsilon, points);
            } else {
                bezier = null;
            }
        }
    }

    public RailMoveToolScreen(Rail rail, BlockPos posStart, BlockPos posEnd, Supplier<Screen> parent) {
        super(Component.literal("hANTE Rail Move Tool"));
        this.minecraft = Minecraft.getInstance();
        this.posStart = posStart.immutable();
        this.posEnd = posEnd.immutable();
        this.fallbackRail = rail;
        this.parent = parent;
        this.currentKey = RailKey.of(minecraft.level.dimension().location(), posStart, posEnd);
        this.originalHideGui = minecraft.options.hideGui;
        Vec3 startCam = minecraft.gameRenderer.getMainCamera().getPosition();
        this.camX = startCam.x;
        this.camY = startCam.y;
        this.camZ = startCam.z;
        this.camYaw = minecraft.gameRenderer.getMainCamera().getYRot();
        this.camPitch = minecraft.gameRenderer.getMainCamera().getXRot();
        if (lastEdited != null && !lastEdited.equals(currentKey) && lastEdited.dim.equals(currentKey.dim)
                && findRail(lastEdited) != null) {
            this.snapTargetKey = lastEdited;
        }
        active = this;
    }

    public static boolean isCameraActive() { return active != null; }
    public static Vec3 cameraPosition() { return active == null ? Vec3.ZERO : new Vec3(active.camX, active.camY, active.camZ); }
    public static float cameraYaw() { return active == null ? 0 : active.camYaw; }
    public static float cameraPitch() { return active == null ? 0 : active.camPitch; }

    // ---------------------------------------------------------------------
    // Rail access and persistent shape edits
    // ---------------------------------------------------------------------

    private Rail getRail() {
        Rail oriented = getOrientedRail(posStart, posEnd);
        return oriented != null ? oriented : fallbackRail;
    }

    private Rail getOrientedRail(BlockPos atStart, BlockPos atEnd) {
        if (minecraft.level == null) return null;
        Map<BlockPos, Rail> outgoing = ClientData.RAILS.get(atStart);
        return outgoing == null ? null : outgoing.get(atEnd);
    }

    private Rail findRail(RailKey key) {
        if (minecraft.level == null || !key.dim.equals(minecraft.level.dimension().location())) return null;
        Rail rail = getOrientedRail(key.a, key.b);
        if (rail == null) rail = getOrientedRail(key.b, key.a);
        return rail;
    }

    private RailExtraSupplier currentSupplier() {
        Rail rail = getRail();
        return rail == null ? null : (RailExtraSupplier) (Object) rail;
    }

    private Vec3 getSelectedOffset() {
        RailExtraSupplier s = currentSupplier();
        if (s == null) return Vec3.ZERO;
        if (selectedControlIndex >= 0 && selectedControlIndex < s.getMoveControls().size()) {
            return s.getMoveControls().get(selectedControlIndex).offset();
        }
        return s.getMoveStart();
    }

    private Vec3 getRotationVec() {
        RailExtraSupplier s = currentSupplier();
        if (s == null) return Vec3.ZERO;
        if (selectedControlIndex >= 0 && selectedControlIndex < s.getMoveControls().size()) {
            return s.getMoveControls().get(selectedControlIndex).rotation();
        }
        return s.getEndpointRotationStart();
    }

    private void setSelectedRotationAccumulator(Vec3 radians) {
        RailExtraSupplier s = currentSupplier();
        if (s == null) return;
        if (selectedControlIndex >= 0 && selectedControlIndex < s.getMoveControls().size()) {
            List<RailMoveControlPoint> copy = new ArrayList<>(s.getMoveControls());
            RailMoveControlPoint old = copy.get(selectedControlIndex);
            if (old.rotation().equals(radians)) return;
            copy.set(selectedControlIndex, old.withRotation(radians));
            setLocalControls(copy);
        } else {
            if (s.getEndpointRotationStart().equals(radians)) return;
            Rail forward = getRail();
            if (forward == null) return;
            s.setEndpointRotationStart(radians);
            Rail backward = getBackwardRail();
            if (backward != null) ((RailExtraSupplier) (Object) backward).setEndpointRotationEnd(radians);
            // Only the accumulator/numeric state changed here; geometry offsets
            // are updated by the same orbit operation and trigger the rebuild.
        }
    }

    private Rail getBackwardRail() {
        Rail forward = getRail();
        Rail backward = getOrientedRail(posEnd, posStart);
        return backward == forward ? null : backward;
    }

    private void rebuildBoth(Rail forward, Rail backward) {
        MainClient.railRenderDispatcher.rebuildRail(forward);
        MainClient.railRenderDispatcher.rebuildRail(backward);
    }

    private void setLocalOffset(Vec3 offset) {
        Rail forward = getRail();
        if (forward == null) return;
        RailExtraSupplier fs = (RailExtraSupplier) (Object) forward;
        if (fs.getMoveStart().equals(offset)) return;
        fs.setMoveStart(offset);
        fallbackRail = forward;
        Rail backward = getBackwardRail();
        if (backward != null) {
            RailExtraSupplier bs = (RailExtraSupplier) (Object) backward;
            bs.setMoveStart(fs.getMoveEnd());
            bs.setMoveEnd(offset);
        }
        rebuildBoth(forward, backward);
    }

    private void setLocalControls(List<RailMoveControlPoint> controls) {
        Rail forward = getRail();
        RailExtraSupplier fs = currentSupplier();
        if (forward == null || fs == null) return;
        fs.setMoveControls(controls);
        Rail backward = getBackwardRail();
        if (backward != null) {
            List<RailMoveControlPoint> mirrored = new ArrayList<>();
            for (RailMoveControlPoint c : fs.getMoveControls()) {
                mirrored.add(new RailMoveControlPoint(1.0 - c.position(), c.offset(), c.rotation()));
            }
            ((RailExtraSupplier) (Object) backward).setMoveControls(mirrored);
        }
        rebuildBoth(forward, backward);
    }

    private void setLocalRigid(Vec3 radians, Vec3 worldTranslation) {
        Rail forward = getRail();
        if (forward == null) return;
        RailExtraSupplier fs = (RailExtraSupplier) (Object) forward;
        Vec3 oldTranslation = fs.getRotationTranslation();
        boolean same = fs.getRotation().equals(radians)
                && (oldTranslation == null ? worldTranslation == null : oldTranslation.equals(worldTranslation));
        if (same) return;
        fs.setRigidTransform(radians, worldTranslation);
        Rail backward = getBackwardRail();
        if (backward != null) ((RailExtraSupplier) (Object) backward).setRigidTransform(radians, worldTranslation);
        rebuildBoth(forward, backward);
    }

    private void setSelectedOffset(Vec3 offset) {
        if (selectedControlIndex < 0) {
            setLocalOffset(offset);
            return;
        }
        RailExtraSupplier s = currentSupplier();
        if (s == null || selectedControlIndex >= s.getMoveControls().size()) return;
        List<RailMoveControlPoint> copy = new ArrayList<>(s.getMoveControls());
        RailMoveControlPoint old = copy.get(selectedControlIndex);
        if (old.offset().equals(offset)) return;
        copy.set(selectedControlIndex, old.withOffset(offset));
        setLocalControls(copy);
    }

    private void sendRailUpdate() {
        Rail rail = getRail();
        if (rail == null) return;
        PacketUpdateRail.sendUpdateC2S(rail, posStart, posEnd);
        lastEdited = currentKey;
    }

    private void commitOffset() {
        if (moved) sendRailUpdate();
        moved = false;
        dragHistoryCaptured = false;
    }

    // ---------------------------------------------------------------------
    // Undo / redo and presets
    // ---------------------------------------------------------------------

    private EditState captureState() {
        RailExtraSupplier s = currentSupplier();
        return s == null ? null : new EditState(s);
    }

    private void pushUndo() {
        EditState state = captureState();
        if (state == null) return;
        undoStack.push(state);
        while (undoStack.size() > MAX_HISTORY) undoStack.removeLast();
        redoStack.clear();
    }

    private static void writeState(RailExtraSupplier s, EditState state, boolean mirror) {
        if (state.bezier != null) {
            s.setBezier(mirror ? state.bezier.getTransposition() : state.bezier.copy());
        } else if (s.getPathMode() != 0) {
            s.changePathMode(0);
        }
        s.setMoveStart(mirror ? state.moveEnd : state.moveStart);
        s.setMoveEnd(mirror ? state.moveStart : state.moveEnd);
        s.setRigidTransform(state.rotation, state.rotationTranslation);
        s.setEndpointRotationStart(mirror ? state.endpointRotationEnd : state.endpointRotationStart);
        s.setEndpointRotationEnd(mirror ? state.endpointRotationStart : state.endpointRotationEnd);
        List<RailMoveControlPoint> controls = new ArrayList<>();
        for (RailMoveControlPoint c : state.controls) {
            controls.add(new RailMoveControlPoint(mirror ? 1.0 - c.position() : c.position(), c.offset(), c.rotation()));
        }
        s.setMoveControls(controls);
        s.setRollAngleMap(new HashMap<>(state.rollAngleMap));
        s.setHeightOffsetMap(new HashMap<>(state.heightOffsetMap));
        s.setRollingOffset(state.rollingOffset);
        s.setVerticalCurveRadius(state.verticalCurveRadius);
    }

    private BezierCurve currentBezier() {
        RailExtraSupplier s = currentSupplier();
        return s == null || s.getPathMode() != 1 ? null : s.getBezier();
    }

    /** Switch the selected existing rail between ordinary arcs and an editable cubic Bezier. */
    private void toggleBezierPath() {
        RailExtraSupplier forwardSupplier = currentSupplier();
        Rail forward = getRail();
        if (forwardSupplier == null || forward == null) return;
        Rail backward = getBackwardRail();
        pushUndo();
        selectedBezierHandle = -1;
        if (forwardSupplier.getPathMode() == 1) {
            forwardSupplier.changePathMode(0);
            if (backward != null) ((RailExtraSupplier) (Object) backward).changePathMode(0);
            snapStatus = "已恢复原版圆弧模式";
        } else {
            forwardSupplier.changePathMode(1);
            BezierCurve curve = forwardSupplier.getBezier();
            if (curve == null) return;
            if (backward != null) ((RailExtraSupplier) (Object) backward).setBezier(curve.getTransposition());
            snapStatus = "贝塞尔模式：拖动青色 P1/P2 控制点塑形；Shift 精调，G 切换 1/4 栅格";
        }
        rebuildBoth(forward, backward);
        moved = true;
        dragHistoryCaptured = true;
        commitOffset();
    }

    private int bezierHandleAt(double mouseX, double mouseY) {
        BezierCurve curve = currentBezier();
        if (curve == null || curve.getPoints().size() < 3) return -1;
        int best = -1;
        double bestDistance = 13.0;
        List<BezierCurve.Vec3> points = curve.getPoints();
        for (int i = 1; i < points.size() - 1; i++) {
            BezierCurve.Vec3 p = points.get(i);
            double[] screen = project(new Vec3(p.x, p.y, p.z));
            if (screen[2] <= 0.02) continue;
            double distance = Math.hypot(mouseX - screen[0], mouseY - screen[1]);
            if (distance < bestDistance) { bestDistance = distance; best = i; }
        }
        return best;
    }

    private void applyLocalState(EditState state) {
        Rail forward = getRail(), backward = getBackwardRail();
        RailExtraSupplier fs = currentSupplier();
        if (forward == null || fs == null || state == null) return;
        writeState(fs, state, false);
        if (backward != null) writeState((RailExtraSupplier) (Object) backward, state, true);
        rebuildBoth(forward, backward);
    }

    private void undo() {
        if (modal != Modal.NONE) closeModal();
        placingFreePoint = false;
        if (undoStack.isEmpty()) { snapStatus = "没有可撤回的操作"; return; }
        EditState current = captureState();
        if (current != null) redoStack.push(current);
        EditState previous = undoStack.pop();
        applyLocalState(previous);
        selectedControlIndex = -1;
        moved = true;
        dragHistoryCaptured = true;
        commitOffset();
        snapStatus = "已撤回";
        syncInputFields(true);
    }

    private void redo() {
        if (modal != Modal.NONE) closeModal();
        placingFreePoint = false;
        if (redoStack.isEmpty()) { snapStatus = "没有可重做的操作"; return; }
        EditState current = captureState();
        if (current != null) undoStack.push(current);
        EditState next = redoStack.pop();
        applyLocalState(next);
        selectedControlIndex = -1;
        moved = true;
        dragHistoryCaptured = true;
        commitOffset();
        snapStatus = "已重做";
        syncInputFields(true);
    }

    private void openSavePresetModal() {
        closeModal();
        modal = Modal.SAVE_PRESET;
        presetNameInput.setVisible(true);
        presetNameInput.setX(width / 2 - 90);
        #if MC_VERSION >= "12000"
        presetNameInput.setY(height / 2 - 9);
        #else
        presetNameInput = new EditBox(font, width / 2 - 90, height / 2 - 9, 180, 18, Component.literal("预设名称"));
        presetNameInput.setMaxLength(48);
        presetNameInput.setVisible(true);
        addRenderableWidget(presetNameInput);
        #endif
        presetNameInput.setValue("预设_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss").format(new java.util.Date()));
        presetNameInput.setCursorPosition(presetNameInput.getValue().length());
        setFocused(presetNameInput);
        #if MC_VERSION >= "12000"
        presetNameInput.setFocused(true);
        #endif
    }

    private void confirmSavePreset() {
        RailExtraSupplier s = currentSupplier();
        Rail rail = getRail();
        if (s == null || rail == null || presetNameInput == null) return;
        String name = presetNameInput.getValue().trim();
        if (name.isEmpty()) { snapStatus = "预设名称不能为空"; return; }
        EditState state = captureState();
        RailShapePreset p = new RailShapePreset();
        p.name = name;
        p.sourceLength = rail.getLength();
        p.moveStart = state.moveStart; p.moveEnd = state.moveEnd; p.rotation = state.rotation;
        final Vec3 reference = s.getRotationPivotPoint();
        final double[] rotatedReference = RailExtraSupplier.rotateVector(reference.x, reference.y, reference.z,
                state.rotation.x, state.rotation.y, state.rotation.z);
        Vec3 effectiveTranslation = state.rotationTranslation != null ? state.rotationTranslation
                : reference.subtract(rotatedReference[0], rotatedReference[1], rotatedReference[2]);
        p.rotationTranslationRelative = effectiveTranslation.subtract(reference).add(rotatedReference[0], rotatedReference[1], rotatedReference[2]);
        p.controls = new ArrayList<>(state.controls);
        p.endpointRotationStart = state.endpointRotationStart;
        p.endpointRotationEnd = state.endpointRotationEnd;
        p.rollAngleMap = new HashMap<>(state.rollAngleMap);
        p.heightOffsetMap = new HashMap<>(state.heightOffsetMap);
        p.rollingOffset = state.rollingOffset;
        p.verticalCurveRadius = state.verticalCurveRadius;
        if (state.bezier != null) {
            p.bezierMode = true;
            p.bezierEpsilon = state.bezier.getEpsilon();
            Vec3 origin = rail.getPosition(0);
            for (BezierCurve.Vec3 point : state.bezier.getPoints()) {
                p.bezierOffsets.add(new Vec3(point.x - origin.x, point.y - origin.y, point.z - origin.z));
            }
        }
        try {
            p.save(minecraft.gameDirectory);
            snapStatus = "预设已保存: " + p.sourceFile.getName();
            closeModal();
        } catch (Exception e) {
            snapStatus = "保存失败: " + e.getMessage();
        }
    }

    private void openSelectPresetModal() {
        closeModal();
        presets = RailShapePreset.loadAll(minecraft.gameDirectory);
        modal = Modal.SELECT_PRESET;
        if (presets.isEmpty()) snapStatus = "暂无预设，可先点击“保存预设”";
    }

    private void applyPreset(RailShapePreset p) {
        Rail rail = getRail();
        if (rail == null) return;
        double currentLength = rail.getLength();
        if (!Double.isFinite(p.sourceLength) || Math.abs(currentLength - p.sourceLength) > 1.0E-3) {
            snapStatus = String.format(Locale.ROOT, "预设长度 %.3fM 与当前轨道 %.3fM 不一致", p.sourceLength, currentLength);
            return;
        }
        pushUndo();
        placingFreePoint = false;
        applyLocalState(new EditState(p, currentSupplier()));
        selectedControlIndex = -1;
        moved = true;
        dragHistoryCaptured = true;
        commitOffset();
        snapStatus = "已应用预设: " + p.name;
        closeModal();
        syncInputFields(true);
    }

    private void closeModal() {
        modal = Modal.NONE;
        connectionChoices.clear();
        hoverConnection = null;
        if (presetNameInput != null) presetNameInput.setVisible(false);
        releaseInputFocus();
    }

    // ---------------------------------------------------------------------
    // Connection markers and endpoint switching
    // ---------------------------------------------------------------------

    private EndpointRef currentRef() {
        return new EndpointRef(posStart, posEnd);
    }

    private List<RailKey> allRailKeys() {
        List<RailKey> result = new ArrayList<>();
        if (minecraft.level == null) return result;
        ResourceLocation dim = minecraft.level.dimension().location();
        for (Map.Entry<BlockPos, Map<BlockPos, Rail>> first : ClientData.RAILS.entrySet()) {
            for (Map.Entry<BlockPos, Rail> second : first.getValue().entrySet()) {
                if (first.getKey().equals(second.getKey())) continue;
                RailKey key = RailKey.of(dim, first.getKey(), second.getKey());
                if (!result.contains(key)) result.add(key);
            }
        }
        return result;
    }

    private List<ConnectionCluster> connectionClusters() {
        List<ConnectionCluster> clusters = new ArrayList<>();
        Rail current = getRail();
        if (current == null || minecraft.level == null) return clusters;
        Vec3 ownA = current.getPosition(0.0), ownB = current.getPosition(current.getLength());
        for (RailKey key : allRailKeys()) {
            Rail ab = getOrientedRail(key.a, key.b);
            if (ab != null) addEndpointCandidate(clusters, new EndpointRef(key.a, key.b), ab, ownA, ownB);
            Rail ba = getOrientedRail(key.b, key.a);
            if (ba != null) addEndpointCandidate(clusters, new EndpointRef(key.b, key.a), ba, ownA, ownB);
        }
        return clusters;
    }

    private void addEndpointCandidate(List<ConnectionCluster> clusters, EndpointRef ref, Rail rail, Vec3 ownA, Vec3 ownB) {
        Vec3 point = rail.getPosition(0.0);
        if (point.distanceTo(ownA) > CONNECTION_NEAR_RADIUS && point.distanceTo(ownB) > CONNECTION_NEAR_RADIUS) return;
        for (ConnectionCluster cluster : clusters) {
            if (cluster.point.distanceTo(point) <= 0.32) {
                cluster.refs.add(ref);
                return;
            }
        }
        ConnectionCluster cluster = new ConnectionCluster(point);
        cluster.refs.add(ref);
        clusters.add(cluster);
    }

    private Vec3 connectionMarkerPoint(ConnectionCluster cluster) {
        return cluster.point.add(0, CONNECTION_MARKER_HEIGHT, 0);
    }

    private boolean connectionClusterVisible(ConnectionCluster cluster) {
        return !(cluster.refs.size() == 1 && cluster.refs.get(0).equals(currentRef()) && selectedControlIndex < 0);
    }

    private void selectEndpoint(EndpointRef ref) {
        Rail target = getOrientedRail(ref.start, ref.end);
        if (target == null) return;
        if (ref.equals(currentRef()) && selectedControlIndex < 0) { closeModal(); return; }
        if (moved) commitOffset();
        placingFreePoint = false;
        posStart = ref.start.immutable();
        posEnd = ref.end.immutable();
        fallbackRail = target;
        currentKey = RailKey.of(minecraft.level.dimension().location(), posStart, posEnd);
        selectedControlIndex = -1;
        undoStack.clear();
        redoStack.clear();
        moved = false;
        dragHistoryCaptured = false;
        if (snapTargetKey != null && snapTargetKey.equals(currentKey)) snapTargetKey = null;
        if (snapTargetKey == null && lastEdited != null && !lastEdited.equals(currentKey) && findRail(lastEdited) != null) {
            snapTargetKey = lastEdited;
        }
        snapStatus = "已切换到轨道末端 " + posStart.toShortString();
        closeModal();
        syncInputFields(true);
    }

    private String endpointLabel(EndpointRef ref) {
        String current = ref.equals(currentRef()) ? "  [当前]" : "";
        return "轨段 " + ref.start.toShortString() + " → " + ref.end.toShortString() + current;
    }

    private int[] connectionPanelRect() {
        int rows = Math.max(1, connectionChoices.size());
        int w = 340, h = 34 + rows * 22 + 8;
        return new int[]{w, h, (width - w) / 2, (height - h) / 2};
    }

    private int[] savePanelRect() {
        int w = 280, h = 86;
        return new int[]{w, h, (width - w) / 2, (height - h) / 2};
    }

    private int[] selectPanelRect() {
        int rows = Math.max(1, Math.min(10, presets.size()));
        int w = 380, h = 42 + rows * 22 + 8;
        return new int[]{w, h, (width - w) / 2, (height - h) / 2};
    }

    private int connectionRowAt(double mouseX, double mouseY) {
        if (modal != Modal.CONNECTION) return -1;
        int[] r = connectionPanelRect();
        int rel = (int) (mouseY - (r[3] + 28));
        if (mouseX < r[2] || mouseX > r[2] + r[0] || rel < 0) return -1;
        int row = rel / 22;
        return row < connectionChoices.size() ? row : -1;
    }

    private int presetRowAt(double mouseX, double mouseY) {
        if (modal != Modal.SELECT_PRESET) return -1;
        int[] r = selectPanelRect();
        int rows = Math.min(10, presets.size());
        int rel = (int) (mouseY - (r[3] + 34));
        if (mouseX < r[2] || mouseX > r[2] + r[0] || rel < 0) return -1;
        int row = rel / 22;
        return row < rows ? row : -1;
    }

    private boolean handleModalClick(double mouseX, double mouseY, int button) {
        if (modal == Modal.CONNECTION) {
            int row = connectionRowAt(mouseX, mouseY);
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && row >= 0) {
                selectEndpoint(connectionChoices.get(row));
            } else if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT || button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                closeModal();
            }
            return true;
        }
        if (modal == Modal.SELECT_PRESET) {
            int row = presetRowAt(mouseX, mouseY);
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && row >= 0) applyPreset(presets.get(row));
            else if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT || button == GLFW.GLFW_MOUSE_BUTTON_LEFT) closeModal();
            return true;
        }
        if (modal == Modal.SAVE_PRESET) {
            int[] r = savePanelRect();
            int okX = r[2] + r[0] / 2 - 88, cancelX = r[2] + r[0] / 2 + 8;
            int btnY = r[3] + r[1] - 28;
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && mouseY >= btnY && mouseY <= btnY + 18) {
                if (mouseX >= okX && mouseX <= okX + 80) { confirmSavePreset(); return true; }
                if (mouseX >= cancelX && mouseX <= cancelX + 80) { closeModal(); return true; }
            }
            // Let the preset name text box consume clicks inside it.
            #if MC_VERSION >= "12000"
            return mouseX >= presetNameInput.getX() && mouseX <= presetNameInput.getX() + presetNameInput.getWidth()
                    && mouseY >= presetNameInput.getY() && mouseY <= presetNameInput.getY() + presetNameInput.getHeight()
                    && super.mouseClicked(mouseX, mouseY, button);
            #else
            return mouseX >= width / 2 - 90 && mouseX <= width / 2 + 90
                    && mouseY >= height / 2 - 9 && mouseY <= height / 2 + 9
                    && super.mouseClicked(mouseX, mouseY, button);
            #endif
        }
        return false;
    }

    // ---------------------------------------------------------------------
    // Free shaping points
    // ---------------------------------------------------------------------

    private void beginFreePointPlacement() {
        RailExtraSupplier s = currentSupplier();
        if (s == null) return;
        if (s.getMoveControls().size() >= MAX_CONTROLS) { snapStatus = "自由点数量已达上限"; return; }
        placingFreePoint = true;
        snapStatus = "自由点放置：沿轨道中央导线移动，左键点击位置创建；右键取消";
    }

    private void addFreePointAt(double position) {
        RailExtraSupplier s = currentSupplier();
        if (s == null) return;
        List<RailMoveControlPoint> controls = s.getMoveControls();
        if (controls.size() >= MAX_CONTROLS) { placingFreePoint = false; snapStatus = "自由点数量已达上限"; return; }
        final double at = Math.max(0.001, Math.min(0.999, position));
        for (RailMoveControlPoint c : controls) {
            if (Math.abs(c.position() - at) < 0.002) {
                snapStatus = "这里已有自由点，请点击轨道的其他位置";
                return;
            }
        }
        pushUndo();
        List<RailMoveControlPoint> updated = new ArrayList<>(controls);
        updated.add(new RailMoveControlPoint(at, Vec3.ZERO));
        updated.sort(Comparator.comparingDouble(RailMoveControlPoint::position));
        setLocalControls(updated);
        for (int i = 0; i < updated.size(); i++) {
            if (updated.get(i).position() == at) { selectedControlIndex = i; break; }
        }
        placingFreePoint = false;
        moved = true;
        dragHistoryCaptured = true;
        commitOffset();
        snapStatus = String.format(Locale.ROOT, "已在轨长 %.2f%% 的中央线上创建自由点；可拖动箭头/中心/旋转环", at * 100.0);
        syncInputFields(true);
    }

    /** @return {normalized position, screen pixel distance}; t is negative if no visible candidate. */
    private double[] pickCenterlinePoint(double mouseX, double mouseY) {
        Rail rail = getRail();
        if (rail == null) return new double[]{-1, Double.MAX_VALUE};
        final int samples = 180;
        int bestIndex = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i <= samples; i++) {
            double t = i / (double) samples;
            Vec3 world = rail.getPosition(t * rail.getLength());
            double[] p = project(world);
            if (p[2] <= 0.02) continue;
            double d = Math.hypot(mouseX - p[0], mouseY - p[1]);
            if (d < bestDistance) { bestDistance = d; bestIndex = i; }
        }
        if (bestIndex < 0) return new double[]{-1, Double.MAX_VALUE};
        double coarse = bestIndex / (double) samples;
        double radius = 1.0 / samples;
        for (int pass = 0; pass < 2; pass++) {
            for (int j = -8; j <= 8; j++) {
                double t = Math.max(0.001, Math.min(0.999, coarse + radius * j / 8.0));
                double[] p = project(rail.getPosition(t * rail.getLength()));
                if (p[2] <= 0.02) continue;
                double d = Math.hypot(mouseX - p[0], mouseY - p[1]);
                if (d < bestDistance) { bestDistance = d; bestIndex = -2; coarse = t; }
            }
            radius /= 8.0;
        }
        return new double[]{coarse, bestDistance};
    }

    private void deleteSelectedFreePoint() {
        RailExtraSupplier s = currentSupplier();
        if (s == null || selectedControlIndex < 0 || selectedControlIndex >= s.getMoveControls().size()) {
            snapStatus = "请先选中一个洋红色自由点";
            return;
        }
        pushUndo();
        List<RailMoveControlPoint> updated = new ArrayList<>(s.getMoveControls());
        updated.remove(selectedControlIndex);
        selectedControlIndex = -1;
        setLocalControls(updated);
        moved = true;
        dragHistoryCaptured = true;
        commitOffset();
        snapStatus = "已删除自由点";
        syncInputFields(true);
    }

    private int pickFreePoint(double mouseX, double mouseY) {
        Rail rail = getRail();
        RailExtraSupplier s = currentSupplier();
        if (rail == null || s == null) return -1;
        int best = -1;
        double bestDist = 11.0;
        List<RailMoveControlPoint> controls = s.getMoveControls();
        for (int i = 0; i < controls.size(); i++) {
            Vec3 world = rail.getPosition(controls.get(i).position() * rail.getLength());
            double[] p = project(world);
            if (p[2] <= 0.02) continue;
            double dist = Math.hypot(mouseX - p[0], mouseY - p[1]);
            if (dist < bestDist) { bestDist = dist; best = i; }
        }
        return best;
    }

    // ---------------------------------------------------------------------
    // Snapping and translation math
    // ---------------------------------------------------------------------

    private void applyCandidateOffset(Vec3 candidate) {
        if (!dragHistoryCaptured) {
            pushUndo();
            dragHistoryCaptured = true;
        }
        setSelectedOffset(candidate);
        // Translating a point starts a new reference vector; subsequent numeric
        // rotation angles are measured from this freshly moved position.
        setSelectedRotationAccumulator(Vec3.ZERO);
        moved = true;
        snapStatus = "";
        if (snapEnabled && selectedControlIndex < 0) trySnap();
    }

    private Vec3 railKeySamples(RailKey key, int end) {
        Rail rail = findRail(key);
        if (rail == null) return null;
        return rail.getPosition(end == 0 ? 0.0 : rail.getLength());
    }

    private void trySnap() {
        if (snapTargetKey == null || snapTargetKey.equals(currentKey)) return;
        Rail rail = getRail();
        if (rail == null) return;
        int[] targetEnds = snapTargetEnd == 0 ? new int[]{0, 1} : new int[]{snapTargetEnd - 1};
        double best = SNAP_RADIUS;
        Vec3 bestWorldDelta = null;
        int bestTarget = 0;
        Vec3 from = rail.getPosition(0.0);
        for (int target : targetEnds) {
            Vec3 to = railKeySamples(snapTargetKey, target);
            if (to == null) continue;
            double dist = from.distanceTo(to);
            if (dist < best && dist > 1.0E-7) {
                best = dist;
                bestWorldDelta = to.subtract(from);
                bestTarget = target;
            }
        }
        if (bestWorldDelta != null) {
            Vec3 rot = globalLegacyRotation();
            double[] local = RailExtraSupplier.rotateVector(bestWorldDelta.x, bestWorldDelta.y, bestWorldDelta.z,
                    -rot.x, -rot.y, -rot.z);
            setLocalOffset(getSelectedOffset().add(local[0], local[1], local[2]));
            snapStatus = String.format(Locale.ROOT, "已吸附：移动端 → 目标%s (%.3f m)",
                    bestTarget == 0 ? "起点" : "终点", best);
        }
    }

    private static Vec3 rotateEuler(Vec3 value, Vec3 euler) {
        double[] r = RailExtraSupplier.rotateVector(value.x, value.y, value.z, euler.x, euler.y, euler.z);
        return new Vec3(r[0], r[1], r[2]);
    }

    private Vec3 globalLegacyRotation() {
        RailExtraSupplier s = currentSupplier();
        return s == null ? Vec3.ZERO : s.getRotation();
    }

    /** Rotate the selected endpoint/free point by delta = R(new) * inverse(R(old)), leaving the pivot fixed. */
    private void rotateSelectedByDelta(Vec3 oldEuler, Vec3 newEuler, Vec3 fixedPivotWorld) {
        RailExtraSupplier s = currentSupplier();
        if (s == null) return;
        Vec3 globalRotation = s.getRotation();
        Vec3 offset = getSelectedOffset();
        Vec3 newOffset;
        if (selectedControlIndex >= 0 && selectedControlIndex < s.getMoveControls().size()) {
            // Free point: pivot is its original centerline anchor. Only its
            // local displacement vector rotates; endpoints/other points stay.
            Vec3 worldVector = rotateEuler(offset, globalRotation);
            Vec3 rotatedWorld = rotateEuler(rotateEuler(worldVector, negate(oldEuler)), newEuler);
            newOffset = rotateEuler(rotatedWorld, negate(globalRotation));
        } else {
            // Endpoint: the opposite endpoint is fixed in world space.
            Vec3 selectedWorld = markerCenter();
            Vec3 arm = selectedWorld.subtract(fixedPivotWorld);
            Vec3 rotatedArm = rotateEuler(rotateEuler(arm, negate(oldEuler)), newEuler);
            Vec3 worldDelta = rotatedArm.subtract(arm);
            Vec3 localDelta = rotateEuler(worldDelta, negate(globalRotation));
            newOffset = offset.add(localDelta);
        }
        setSelectedOffset(newOffset);
        setSelectedRotationAccumulator(newEuler);
    }

    private static Vec3 negate(Vec3 value) {
        return new Vec3(-value.x, -value.y, -value.z);
    }

    private void applyCandidateRotation(Vec3 candidate) {
        if (!dragHistoryCaptured) {
            pushUndo();
            dragHistoryCaptured = true;
        }
        if (rotationDragPivotWorld == null) rotationDragPivotWorld = rotationPivotWorld();
        rotateSelectedByDelta(getRotationVec(), candidate, rotationDragPivotWorld);
        moved = true;
        snapStatus = selectedControlIndex >= 0 ? "旋转自由点中（两端固定）" : "旋转所选末端中（另一端固定）";
    }

    // ---------------------------------------------------------------------
    // Camera, inputs and layout
    // ---------------------------------------------------------------------

    @Override
    public void tick() {
        minecraft.options.hideGui = true;
        if (getFocused() instanceof EditBox) {
            keyForward = keyBack = keyLeft = keyRight = false;
            return;
        }
        double speed = 0.16;
        Vec3 look = Vec3.directionFromRotation(camPitch, camYaw);
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() > 1.0E-6) right = right.normalize();
        double dx = 0, dy = 0, dz = 0;
        if (keyForward) { dx += look.x; dy += look.y; dz += look.z; }
        if (keyBack) { dx -= look.x; dy -= look.y; dz -= look.z; }
        if (keyRight) { dx += right.x; dy += right.y; dz += right.z; }
        if (keyLeft) { dx -= right.x; dy -= right.y; dz -= right.z; }
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len > 1.0E-6) {
            camX += dx / len * speed;
            camY += dy / len * speed;
            camZ += dz / len * speed;
        }
    }

    @Override
    protected void init() {
        super.init();
        final int boxY = height - 29;
        final int rotY = height - 50;
        final int firstX = width - 254;
        inputX = createNumericInput(firstX, boxY, "X");
        inputY = createNumericInput(firstX + 86, boxY, "Y");
        inputZ = createNumericInput(firstX + 172, boxY, "Z");
        rotInputX = createNumericInput(firstX, rotY, "RX");
        rotInputY = createNumericInput(firstX + 86, rotY, "RY");
        rotInputZ = createNumericInput(firstX + 172, rotY, "RZ");
        presetNameInput = new EditBox(font, 0, 0, 180, 18, Component.literal("预设名称"));
        presetNameInput.setMaxLength(48);
        presetNameInput.setVisible(false);
        addRenderableWidget(presetNameInput);
        syncInputFields(true);
    }

    private EditBox createNumericInput(int x, int y, String name) {
        EditBox box = new EditBox(font, x, y, 68, 18, Component.literal(name));
        box.setMaxLength(20);
        box.setFilter(s -> s.matches("-?\\d{0,9}(\\.\\d{0,6})?"));
        box.setBordered(true);
        box.setValue("0.000");
        addRenderableWidget(box);
        return box;
    }

    private static double normalizeRadians(double a) {
        while (a <= -Math.PI) a += Math.PI * 2.0;
        while (a > Math.PI) a -= Math.PI * 2.0;
        return a;
    }

    private void syncInputFields(boolean force) {
        if (inputX == null) return;
        Vec3 offset = getSelectedOffset();
        setField(inputX, offset.x, force);
        setField(inputY, offset.y, force);
        setField(inputZ, offset.z, force);
        Vec3 r = getRotationVec();
        setField(rotInputX, Math.toDegrees(r.x), force);
        setField(rotInputY, Math.toDegrees(r.y), force);
        setField(rotInputZ, Math.toDegrees(r.z), force);
    }

    private static void setField(EditBox box, double value, boolean force) {
        if (!force && box.isFocused()) return;
        String text = String.format(Locale.ROOT, "%.3f", value);
        if (!text.equals(box.getValue())) box.setValue(text);
        box.setTextColor(0xFFFFFF);
    }

    private void releaseInputFocus() {
        if (getFocused() != null) {
            setFocused(null);
        }
    }

    private void applyPreciseInput() {
        if (inputX == null) return;
        EditBox[] boxes = {inputX, inputY, inputZ, rotInputX, rotInputY, rotInputZ};
        double[] values = new double[6];
        boolean valid = true;
        for (int i = 0; i < boxes.length; i++) {
            try {
                values[i] = Double.parseDouble(boxes[i].getValue().trim());
                if (!Double.isFinite(values[i])) throw new NumberFormatException();
                boxes[i].setTextColor(0xFFFFFF);
            } catch (NumberFormatException e) {
                boxes[i].setTextColor(0xFF5555);
                valid = false;
            }
        }
        if (!valid) { snapStatus = "输入无效：请输入有限的十进制数"; return; }
        Vec3 newOffset = new Vec3(values[0], values[1], values[2]);
        Vec3 newRotation = new Vec3(normalizeRadians(Math.toRadians(values[3])),
                normalizeRadians(Math.toRadians(values[4])), normalizeRadians(Math.toRadians(values[5])));
        Vec3 oldRotation = getRotationVec();
        boolean offsetChanged = !getSelectedOffset().equals(newOffset);
        boolean rotationChanged = !oldRotation.equals(newRotation);
        if (!offsetChanged && !rotationChanged) { releaseInputFocus(); return; }
        pushUndo();
        if (offsetChanged) {
            setSelectedOffset(newOffset);
            setSelectedRotationAccumulator(Vec3.ZERO);
            // The numeric rotation values are absolute relative to the newly
            // moved reference vector.
            if (newRotation.x != 0 || newRotation.y != 0 || newRotation.z != 0) {
                rotateSelectedByDelta(Vec3.ZERO, newRotation, rotationPivotWorld());
            }
        } else if (rotationChanged) {
            rotateSelectedByDelta(oldRotation, newRotation, rotationPivotWorld());
        }
        moved = true;
        dragHistoryCaptured = true;
        snapStatus = selectedControlIndex >= 0 ? "已应用自由点位移与旋转（两端固定）" : "已应用末端位移与旋转（另一端固定）";
        releaseInputFocus();
        commitOffset();
        syncInputFields(true);
    }

    private static final class MenuItem {
        final String label; final int action, x, y, w, h; final boolean enabled;
        MenuItem(String label, int action, int x, int y, int w, int h, boolean enabled) {
            this.label = label; this.action = action; this.x = x; this.y = y; this.w = w; this.h = h; this.enabled = enabled;
        }
    }

    private List<MenuItem> menuItems() {
        String[] labels = {"撤回", "重做", "自由点+", "删除点", "保存预设", "选择预设", "贝塞尔"};
        boolean[] enabled = {!undoStack.isEmpty(), !redoStack.isEmpty(), selectedControlIndex < 0 || currentSupplier() != null,
                selectedControlIndex >= 0, true, true, currentSupplier() != null};
        List<MenuItem> items = new ArrayList<>();
        int x = 8;
        for (int i = 0; i < labels.length; i++) {
            int w = font.width(labels[i]) + 12;
            items.add(new MenuItem(labels[i], i, x, 8, w, 18, enabled[i]));
            x += w + 3;
        }
        return items;
    }

    private boolean clickMenuItem(double mouseX, double mouseY) {
        for (MenuItem item : menuItems()) {
            if (mouseX >= item.x && mouseX <= item.x + item.w && mouseY >= item.y && mouseY <= item.y + item.h) {
                if (!item.enabled) return true;
                releaseInputFocus();
                if (item.action != 2) placingFreePoint = false;
                switch (item.action) {
                    case 0 -> undo();
                    case 1 -> redo();
                    case 2 -> beginFreePointPlacement();
                    case 3 -> deleteSelectedFreePoint();
                    case 4 -> openSavePresetModal();
                    case 5 -> openSelectPresetModal();
                    case 6 -> toggleBezierPath();
                    default -> { }
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (modal == Modal.SAVE_PRESET) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) { confirmSavePreset(); return true; }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) { closeModal(); return true; }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (modal != Modal.NONE) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) closeModal();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (getFocused() instanceof EditBox) { applyPreciseInput(); return true; }
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (placingFreePoint) {
                placingFreePoint = false;
                snapStatus = "已取消自由点放置";
            } else {
                onClose();
            }
            return true;
        }
        if (getFocused() instanceof EditBox) return super.keyPressed(keyCode, scanCode, modifiers);
        switch (keyCode) {
            case GLFW.GLFW_KEY_W -> keyForward = true;
            case GLFW.GLFW_KEY_S -> keyBack = true;
            case GLFW.GLFW_KEY_A -> keyLeft = true;
            case GLFW.GLFW_KEY_D -> keyRight = true;
            case GLFW.GLFW_KEY_G -> snapEnabled = !snapEnabled;
            case GLFW.GLFW_KEY_T -> snapTargetEnd = (snapTargetEnd + 1) % 3;
            case GLFW.GLFW_KEY_F -> beginFreePointPlacement();
            case GLFW.GLFW_KEY_B -> toggleBezierPath();
            case GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> deleteSelectedFreePoint();
            default -> { return super.keyPressed(keyCode, scanCode, modifiers); }
        }
        return true;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_W -> keyForward = false;
            case GLFW.GLFW_KEY_S -> keyBack = false;
            case GLFW.GLFW_KEY_A -> keyLeft = false;
            case GLFW.GLFW_KEY_D -> keyRight = false;
            default -> { return super.keyReleased(keyCode, scanCode, modifiers); }
        }
        return true;
    }

    private Vec3 lookVector() { return Vec3.directionFromRotation(camPitch, camYaw).normalize(); }

    private Vec3 rightVector() {
        Vec3 look = lookVector();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        return right.lengthSqr() < 1.0E-8 ? new Vec3(-1, 0, 0) : right.normalize();
    }

    private Vec3 upVector() { return rightVector().cross(lookVector()).normalize(); }

    private double fovTanHalf() { return Math.tan(Math.toRadians(minecraft.options.fov().get()) * 0.5); }

    /** @return {guiX, guiY, cameraDepth}; depth <= 0 means behind the camera. */
    private double[] project(Vec3 world) {
        Vec3 rel = world.subtract(camX, camY, camZ);
        Vec3 look = lookVector(), right = rightVector(), up = upVector();
        double depth = rel.dot(look);
        if (depth <= 0.02) return new double[]{0, 0, depth};
        double tan = fovTanHalf();
        double aspect = (double) width / Math.max(1, height);
        double ndcX = rel.dot(right) / (depth * tan * aspect);
        double ndcY = rel.dot(up) / (depth * tan);
        return new double[]{(ndcX + 1.0) * 0.5 * width, (1.0 - ndcY) * 0.5 * height, depth};
    }

    private Vec3 markerCenter() {
        Rail rail = getRail();
        RailExtraSupplier s = currentSupplier();
        if (rail == null || s == null) return new Vec3(camX, camY, camZ);
        if (selectedControlIndex >= 0 && selectedControlIndex < s.getMoveControls().size()) {
            return rail.getPosition(s.getMoveControls().get(selectedControlIndex).position() * rail.getLength());
        }
        return rail.getPosition(0.0);
    }

    private Vec3 localAxisVector(int axis) {
        Vec3 rotation = globalLegacyRotation();
        double x = axis == 0 ? 1 : 0, y = axis == 1 ? 1 : 0, z = axis == 2 ? 1 : 0;
        double[] v = RailExtraSupplier.rotateVector(x, y, z, rotation.x, rotation.y, rotation.z);
        return new Vec3(v[0], v[1], v[2]);
    }

    private Vec3 markerTip(int handle) {
        return markerCenter().add(localAxisVector(handle - HANDLE_X).scale(AXIS_LENGTH));
    }

    private static double distanceToSegment(double px, double py, double ax, double ay, double bx, double by) {
        double vx = bx - ax, vy = by - ay;
        double len2 = vx * vx + vy * vy;
        if (len2 < 1.0E-8) return Math.hypot(px - ax, py - ay);
        double t = Math.max(0.0, Math.min(1.0, ((px - ax) * vx + (py - ay) * vy) / len2));
        return Math.hypot(px - (ax + t * vx), py - (ay + t * vy));
    }

    private int pickHandle(double mouseX, double mouseY) {
        double[] center = project(markerCenter());
        if (center[2] <= 0.02) return -1;
        if (Math.hypot(mouseX - center[0], mouseY - center[1]) <= 9.0) return HANDLE_CENTER;
        int best = -1;
        double bestDist = 10.0;
        for (int handle = HANDLE_X; handle <= HANDLE_Z; handle++) {
            double[] tip = project(markerTip(handle));
            if (tip[2] <= 0.02) continue;
            double dist = distanceToSegment(mouseX, mouseY, center[0], center[1], tip[0], tip[1]);
            if (dist < bestDist) { bestDist = dist; best = handle; }
        }
        return best;
    }

    private Vec3 rotationPivotWorld() {
        Rail rail = getRail();
        RailExtraSupplier s = currentSupplier();
        if (rail == null || s == null) return markerCenter();
        if (selectedControlIndex >= 0 && selectedControlIndex < s.getMoveControls().size()) {
            // Free point rotates around its home position on the centerline.
            // Both endpoints and every other control stay fixed.
            RailMoveControlPoint control = s.getMoveControls().get(selectedControlIndex);
            Vec3 worldOffset = rotateEuler(control.offset(), s.getRotation());
            return markerCenter().subtract(worldOffset);
        }
        // Selected rail endpoint rotates while the opposite endpoint stays fixed.
        return rail.getPosition(rail.getLength());
    }

    private double selectedTargetRaw() {
        Rail rail = getRail();
        RailExtraSupplier s = currentSupplier();
        if (rail == null || s == null) return 0.0;
        if (selectedControlIndex >= 0 && selectedControlIndex < s.getMoveControls().size()) {
            return s.getMoveControls().get(selectedControlIndex).position() * rail.getLength();
        }
        return 0.0;
    }

    /** Effective world axis for incrementing the corresponding Euler component. */
    private Vec3 rotationComponentAxis(int axis) {
        Vec3 r = getRotationVec();
        if (axis == 0) return new Vec3(1, 0, 0);
        if (axis == 1) return new Vec3(0, Math.cos(r.x), Math.sin(r.x)).normalize();
        double cy = Math.cos(r.y), sy = Math.sin(r.y);
        return new Vec3(sy, -Math.sin(r.x) * cy, Math.cos(r.x) * cy).normalize();
    }

    private static void perpendicularBasis(Vec3 axis, Vec3[] result) {
        Vec3 ref = Math.abs(axis.y) < 0.92 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 u = axis.cross(ref).normalize();
        result[0] = u;
        result[1] = axis.cross(u).normalize();
    }

    private int pickRotationHandle(double mouseX, double mouseY) {
        Vec3 center = rotationPivotWorld();
        double[] c = project(center);
        if (c[2] <= 0.02) return -1;
        int best = -1;
        double bestDist = 6.5;
        Vec3[] basis = new Vec3[2];
        for (int axis = 0; axis < 3; axis++) {
            Vec3 normal = rotationComponentAxis(axis);
            perpendicularBasis(normal, basis);
            double prevX = 0, prevY = 0;
            boolean prevVisible = false;
            for (int i = 0; i <= 48; i++) {
                double theta = Math.PI * 2.0 * i / 48.0;
                Vec3 p = center.add(basis[0].scale(Math.cos(theta) * ROTATION_RADIUS))
                        .add(basis[1].scale(Math.sin(theta) * ROTATION_RADIUS));
                double[] s = project(p);
                boolean visible = s[2] > 0.02;
                if (visible && prevVisible) {
                    double d = distanceToSegment(mouseX, mouseY, prevX, prevY, s[0], s[1]);
                    if (d < bestDist) { bestDist = d; best = axis; }
                }
                prevX = s[0]; prevY = s[1]; prevVisible = visible;
            }
        }
        return best;
    }

    private int pickConnection(double mouseX, double mouseY) {
        List<ConnectionCluster> clusters = connectionClusters();
        int best = -1;
        double bestDist = 11.0;
        for (int i = 0; i < clusters.size(); i++) {
            if (!connectionClusterVisible(clusters.get(i))) continue;
            double[] p = project(connectionMarkerPoint(clusters.get(i)));
            if (p[2] <= 0.02) continue;
            double d = Math.hypot(mouseX - p[0], mouseY - p[1]);
            if (d < bestDist) { bestDist = d; best = i; }
        }
        return best;
    }

    private Vec3 rayFromMouse(double mouseX, double mouseY) {
        double nx = (mouseX - width * 0.5) / Math.max(1.0, width * 0.5);
        double ny = -(mouseY - height * 0.5) / Math.max(1.0, height * 0.5);
        double tan = fovTanHalf();
        double aspect = (double) width / Math.max(1, height);
        return lookVector().add(rightVector().scale(nx * tan * aspect)).add(upVector().scale(ny * tan)).normalize();
    }

    private RailKey pickRailAtCursor(double mouseX, double mouseY) {
        Vec3 origin = new Vec3(camX, camY, camZ);
        Vec3 dir = rayFromMouse(mouseX, mouseY);
        RailKey best = null;
        double bestDistance = 3.0;
        for (RailKey key : allRailKeys()) {
            if (key.equals(currentKey)) continue;
            Rail rail = findRail(key);
            if (rail == null) continue;
            for (int i = 0; i <= 8; i++) {
                Vec3 point = rail.getPosition(rail.getLength() * i / 8.0);
                Vec3 rel = point.subtract(origin);
                double along = Math.max(0.05, rel.dot(dir));
                double dist = rel.subtract(dir.scale(along)).length();
                if (dist < bestDistance) { bestDistance = dist; best = key; }
            }
        }
        return best;
    }

    // ---------------------------------------------------------------------
    // Mouse input
    // ---------------------------------------------------------------------

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        lastMouseXForRender = mouseX;
        lastMouseYForRender = mouseY;
        int row = connectionRowAt(mouseX, mouseY);
        hoverConnection = row >= 0 ? connectionChoices.get(row) : null;
        super.mouseMoved(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (modal != Modal.NONE) return handleModalClick(mouseX, mouseY, button);
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && clickMenuItem(mouseX, mouseY)) return true;

        if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            releaseInputFocus();
            orbiting = true;
            panning = hasShiftDown();
            lastDragX = mouseX; lastDragY = mouseY;
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (placingFreePoint) {
                placingFreePoint = false;
                snapStatus = "已取消自由点放置";
                return true;
            }
            releaseInputFocus();
            RailKey picked = pickRailAtCursor(mouseX, mouseY);
            if (picked != null) { snapTargetKey = picked; snapStatus = "已设置吸附目标轨道"; }
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            int bezierHandle = bezierHandleAt(mouseX, mouseY);
            if (bezierHandle >= 0) {
                releaseInputFocus();
                pushUndo();
                selectedBezierHandle = bezierHandle;
                draggingBezier = true;
                lastDragX = mouseX; lastDragY = mouseY;
                snapStatus = "拖动 P" + bezierHandle + " 控制点；松开提交，Shift 精调";
                return true;
            }
            if (placingFreePoint) {
                double[] hit = pickCenterlinePoint(mouseX, mouseY);
                if (hit[0] < 0 || hit[1] > 18.0) {
                    snapStatus = "请将鼠标移到轨道中间的彩色导线上再点击";
                } else {
                    addFreePointAt(hit[0]);
                }
                return true;
            }
            int control = pickFreePoint(mouseX, mouseY);
            if (control >= 0 && control != selectedControlIndex) {
                releaseInputFocus();
                selectedControlIndex = control;
                snapStatus = "已选中自由点；只调整该点，轨道两端保持";
                syncInputFields(true);
                return true;
            }
            dragHandle = pickHandle(mouseX, mouseY);
            if (dragHandle >= 0) {
                releaseInputFocus();
                draggingAxis = true;
                dragHistoryCaptured = false;
                lastDragX = mouseX; lastDragY = mouseY;
                return true;
            }
            int rotAxis = pickRotationHandle(mouseX, mouseY);
            if (rotAxis >= 0) {
                releaseInputFocus();
                double[] c = project(rotationPivotWorld());
                if (c[2] > 0.02) {
                    rotatingAxis = rotAxis;
                    rotationDragPivotWorld = rotationPivotWorld();
                    rotationDragLastAngle = Math.atan2(-(mouseY - c[1]), mouseX - c[0]);
                    dragHistoryCaptured = false;
                    return true;
                }
            }
            int clusterIndex = pickConnection(mouseX, mouseY);
            if (clusterIndex >= 0) {
                List<ConnectionCluster> clusters = connectionClusters();
                if (clusterIndex < clusters.size()) {
                    ConnectionCluster cluster = clusters.get(clusterIndex);
                    if (cluster.refs.size() == 1) selectEndpoint(cluster.refs.get(0));
                    else {
                        connectionChoices.clear();
                        connectionChoices.addAll(cluster.refs);
                        modal = Modal.CONNECTION;
                        hoverConnection = null;
                        releaseInputFocus();
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingBezier && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            BezierCurve curve = currentBezier();
            if (curve == null || selectedBezierHandle < 1 || selectedBezierHandle >= curve.getPoints().size() - 1) return true;
            BezierCurve.Vec3 point = curve.getPoints().get(selectedBezierHandle);
            double[] screen = project(new Vec3(point.x, point.y, point.z));
            if (screen[2] <= 0.02) return true;
            double worldPerPixel = 2.0 * screen[2] * fovTanHalf() / Math.max(1, height);
            Vec3 right = rightVector(), up = upVector();
            Vec3 delta = right.scale(dragX * worldPerPixel).add(up.scale(-dragY * worldPerPixel));
            double nx = point.x + delta.x, ny = point.y + delta.y, nz = point.z + delta.z;
            if (snapEnabled && !hasShiftDown()) {
                nx = Math.round(nx * 4.0) / 4.0; ny = Math.round(ny * 4.0) / 4.0; nz = Math.round(nz * 4.0) / 4.0;
            }
            if (!Double.isFinite(nx) || !Double.isFinite(ny) || !Double.isFinite(nz)) return true;
            point.x = nx; point.y = ny; point.z = nz;
            BezierCurve updated = new BezierCurve(curve.getEpsilon(), curve.getPoints());
            RailExtraSupplier supplier = currentSupplier();
            if (supplier == null) return true;
            supplier.setBezier(updated);
            Rail backward = getBackwardRail();
            if (backward != null) ((RailExtraSupplier) (Object) backward).setBezier(updated.getTransposition());
            rebuildBoth(getRail(), backward);
            moved = true;
            snapStatus = String.format(Locale.ROOT, "P%d = (%.3f, %.3f, %.3f)  曲线长 %.3fM", selectedBezierHandle, nx, ny, nz, updated.getLength());
            return true;
        }
        if (orbiting) {
            if (panning) {
                Vec3 right = rightVector(), up = upVector();
                double panScale = 0.035;
                camX += (-right.x * dragX + up.x * dragY) * panScale;
                camY += (-right.y * dragX + up.y * dragY) * panScale;
                camZ += (-right.z * dragX + up.z * dragY) * panScale;
            } else {
                camYaw += (float) (dragX * 0.28);
                camPitch = (float) Math.max(-89.9, Math.min(89.9, camPitch + dragY * 0.28));
            }
            return true;
        }
        if (rotatingAxis >= 0 && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            double[] c = project(rotationPivotWorld());
            if (c[2] <= 0.02) return true;
            double angle = Math.atan2(-(mouseY - c[1]), mouseX - c[0]);
            double delta = angle - rotationDragLastAngle;
            while (delta > Math.PI) delta -= Math.PI * 2.0;
            while (delta < -Math.PI) delta += Math.PI * 2.0;
            rotationDragLastAngle = angle;
            if (Math.abs(delta) < 1.0E-7) return true;
            double sign = rotationComponentAxis(rotatingAxis).dot(lookVector()) < 0 ? 1.0 : -1.0;
            Vec3 r = getRotationVec();
            Vec3 candidate = switch (rotatingAxis) {
                case 0 -> new Vec3(normalizeRadians(r.x + sign * delta), r.y, r.z);
                case 1 -> new Vec3(r.x, normalizeRadians(r.y + sign * delta), r.z);
                default -> new Vec3(r.x, r.y, normalizeRadians(r.z + sign * delta));
            };
            applyCandidateRotation(candidate);
            return true;
        }
        if (!draggingAxis || button != GLFW.GLFW_MOUSE_BUTTON_LEFT || dragHandle < 0) {
            return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }
        Vec3 offset = getSelectedOffset();
        Vec3 rotation = globalLegacyRotation();
        if (dragHandle == HANDLE_CENTER) {
            double depth = project(markerCenter())[2];
            if (depth <= 0.02) depth = 6.0;
            double scale = 2.0 * depth * fovTanHalf() / Math.max(1, height);
            Vec3 right = rightVector(), up = upVector();
            Vec3 worldDelta = right.scale(dragX * scale).add(up.scale(-dragY * scale));
            double[] local = RailExtraSupplier.rotateVector(worldDelta.x, worldDelta.y, worldDelta.z,
                    -rotation.x, -rotation.y, -rotation.z);
            applyCandidateOffset(offset.add(local[0], local[1], local[2]));
        } else {
            int axis = dragHandle - HANDLE_X;
            double[] center = project(markerCenter());
            double[] tip = project(markerTip(dragHandle));
            double sx = tip[0] - center[0], sy = tip[1] - center[1];
            double pixelLen = Math.hypot(sx, sy);
            if (pixelLen < 3.0) return true;
            double alongPixels = dragX * sx / pixelLen + dragY * sy / pixelLen;
            double delta = alongPixels * AXIS_LENGTH / pixelLen;
            Vec3 candidate = switch (axis) {
                case 0 -> offset.add(delta, 0, 0);
                case 1 -> offset.add(0, delta, 0);
                default -> offset.add(0, 0, delta);
            };
            applyCandidateOffset(candidate);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            orbiting = false; panning = false;
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && draggingBezier) {
            draggingBezier = false;
            commitOffset();
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && rotatingAxis >= 0) {
            rotatingAxis = -1;
            rotationDragPivotWorld = null;
            commitOffset();
            snapStatus = selectedControlIndex >= 0 ? "自由点已绕中心线锚点旋转；两端保持固定" : "所选末端已绕固定另一端旋转";
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && draggingAxis) {
            draggingAxis = false;
            dragHandle = -1;
            commitOffset();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        if (draggingAxis || rotatingAxis >= 0) commitOffset();
        super.onClose();
        if (parent != null) {
            Screen back = parent.get();
            if (back != null) minecraft.setScreen(back);
        }
    }

    @Override
    public void removed() {
        super.removed();
        if (active == this) active = null;
        minecraft.options.hideGui = originalHideGui;
        keyForward = keyBack = keyLeft = keyRight = false;
        orbiting = panning = draggingAxis = false;
        rotatingAxis = -1;
        RailPicker.pickedRail = null;
    }

    @Override
    public boolean isPauseScreen() { return false; }

#if MC_VERSION >= "12000"
    @Override public void renderBackground(GuiGraphics gui) {
        // Transparent world-editing overlay.
    }
#else
    @Override public void renderBackground(PoseStack pose) {
    }
    @Override public void render(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        renderTool(new GuiGraphics(pose, minecraft), mouseX, mouseY, partialTick);
        super.render(pose, mouseX, mouseY, partialTick);
    }
#endif

    // ---------------------------------------------------------------------
    // Screen HUD and floating windows
    // ---------------------------------------------------------------------

#if MC_VERSION >= "12000"
    @Override public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        renderTool(gui, mouseX, mouseY, partialTick);
        super.render(gui, mouseX, mouseY, partialTick);
    }
#else
    private void renderTool(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
#endif
#if MC_VERSION >= "12000"
    private void renderTool(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
#endif
        syncInputFields(false);

        // Floating menu at top-left.
        for (MenuItem item : menuItems()) {
            boolean hover = item.enabled && mouseX >= item.x && mouseX <= item.x + item.w && mouseY >= item.y && mouseY <= item.y + item.h;
            gui.fill(item.x, item.y, item.x + item.w, item.y + item.h, hover ? 0xE0345A78 : 0xC0202630);
            gui.drawString(font, item.label, item.x + 6, item.y + 5, item.enabled ? 0xFFF0F4FF : 0xFF777777, false);
        }

        // Compact key hints at bottom-left.
        List<String> lines = new ArrayList<>();
        lines.add("WASD 相机 · 中键 旋转 · Shift+中键 平移");
        lines.add("左键 箭头/中心 位移 · 色环旋转所选端/自由点（固定点不动） · Esc 完成");
        String target = switch (snapTargetEnd) { case 1 -> "起点"; case 2 -> "终点"; default -> "自动"; };
        lines.add(String.format("右键 选吸附目标 · G 吸附[%s] · T 目标端点[%s] · 点击青色连接点切轨段",
                snapEnabled ? "开" : "关", target));
        String status = !snapStatus.isEmpty() ? snapStatus
                : (selectedControlIndex >= 0 ? "当前：自由点（端点保持）" : (snapTargetKey == null ? "吸附目标未设置" : "吸附目标已选择"));
        lines.add(status);
        int hintWidth = 0;
        for (String line : lines) hintWidth = Math.max(hintWidth, font.width(line));
        final int margin = 8;
        final int panelLeft = width - 282;
        int hintTop = height - margin - lines.size() * 10 - 4;
        if (margin + hintWidth + 15 > panelLeft) hintTop = Math.min(hintTop, height - 74 - lines.size() * 10 - 4);
        gui.fill(margin, hintTop, margin + hintWidth + 12, height - margin + 1, 0x78000000);
        for (int i = 0; i < lines.size(); i++) {
            int color = i == 3 ? (snapStatus.isEmpty() ? (selectedControlIndex >= 0 ? 0xFFFF88DD : 0xFFBBBBBB)
                    : (snapStatus.contains("无效") || snapStatus.contains("不一致") || snapStatus.contains("失败") ? 0xFFFF7777 : 0xFF66EEFF)) : 0xFFE8E8E8;
            gui.drawString(font, lines.get(i), margin + 6, hintTop + 4 + i * 10, color, false);
        }

        // Numeric editor at bottom-right: local displacement + world Euler degrees.
        final int panelTop = height - 69;
        gui.fill(panelLeft, panelTop, width - 6, height - 7, 0x98000000);
        gui.drawString(font, selectedControlIndex >= 0 ? "自由点位移(M) / 绕锚点旋转(°) · 回车应用" : "末端位移(M) / 绕另一端旋转(°) · 回车应用",
                panelLeft + 8, panelTop + 4, 0xFFAADDFF, false);
        if (inputX != null) {
            #if MC_VERSION >= "12000"
            gui.drawString(font, "X", inputX.getX() - 9, inputX.getY() + 5, 0xFFFF6666, true);
            gui.drawString(font, "Y", inputY.getX() - 9, inputY.getY() + 5, 0xFF66FF77, true);
            gui.drawString(font, "Z", inputZ.getX() - 9, inputZ.getY() + 5, 0xFF6699FF, true);
            gui.drawString(font, "RX", rotInputX.getX() - 16, rotInputX.getY() + 5, 0xFFFF8888, true);
            gui.drawString(font, "RY", rotInputY.getX() - 16, rotInputY.getY() + 5, 0xFF88FF99, true);
            gui.drawString(font, "RZ", rotInputZ.getX() - 16, rotInputZ.getY() + 5, 0xFF88AAFF, true);
            #else
            int boxY = height - 29, rotY = height - 50;
            gui.drawString(font, "X", width - 263, boxY + 5, 0xFFFF6666, true);
            gui.drawString(font, "Y", width - 177, boxY + 5, 0xFF66FF77, true);
            gui.drawString(font, "Z", width - 91, boxY + 5, 0xFF6699FF, true);
            gui.drawString(font, "RX", width - 270, rotY + 5, 0xFFFF8888, true);
            gui.drawString(font, "RY", width - 184, rotY + 5, 0xFF88FF99, true);
            gui.drawString(font, "RZ", width - 98, rotY + 5, 0xFF88AAFF, true);
            #endif
        }

        drawModal(gui, mouseX, mouseY);
    }

    private void drawModal(GuiGraphics gui, int mouseX, int mouseY) {
        if (modal == Modal.NONE) return;
        if (modal == Modal.SAVE_PRESET) {
            int[] r = savePanelRect();
            gui.fill(r[2] - 1, r[3] - 1, r[2] + r[0] + 1, r[3] + r[1] + 1, 0xFF526784);
            gui.fill(r[2], r[3], r[2] + r[0], r[3] + r[1], 0xF018202C);
            gui.drawString(font, "保存轨道形状预设", r[2] + 10, r[3] + 8, 0xFFAAFFFF, false);
            gui.drawString(font, "名称", r[2] + 10, r[3] + 24, 0xFFDDDDDD, false);
            int okX = r[2] + r[0] / 2 - 88, cancelX = r[2] + r[0] / 2 + 8;
            int btnY = r[3] + r[1] - 28;
            boolean okHover = mouseX >= okX && mouseX <= okX + 80 && mouseY >= btnY && mouseY <= btnY + 18;
            boolean cancelHover = mouseX >= cancelX && mouseX <= cancelX + 80 && mouseY >= btnY && mouseY <= btnY + 18;
            gui.fill(okX, btnY, okX + 80, btnY + 18, okHover ? 0xFF3D6A92 : 0xFF29384A);
            gui.fill(cancelX, btnY, cancelX + 80, btnY + 18, cancelHover ? 0xFF4A4A55 : 0xFF303038);
            gui.drawString(font, "保存", okX + 24, btnY + 5, 0xFFFFFFFF, false);
            gui.drawString(font, "取消", cancelX + 24, btnY + 5, 0xFFFFFFFF, false);
            return;
        }
        if (modal == Modal.CONNECTION) {
            int[] r = connectionPanelRect();
            gui.fill(r[2] - 1, r[3] - 1, r[2] + r[0] + 1, r[3] + r[1] + 1, 0xFF4AA6B8);
            gui.fill(r[2], r[3], r[2] + r[0], r[3] + r[1], 0xF018202C);
            gui.drawString(font, "该连接点有多条轨段，请选择要调整的轨道末端", r[2] + 10, r[3] + 10, 0xFFAAFFFF, false);
            for (int i = 0; i < connectionChoices.size(); i++) {
                EndpointRef ref = connectionChoices.get(i);
                int y = r[3] + 28 + i * 22;
                boolean hover = ref.equals(hoverConnection);
                gui.fill(r[2] + 6, y, r[2] + r[0] - 6, y + 20, hover ? 0xFF315C78 : (ref.equals(currentRef()) ? 0xFF283A4A : 0xFF202A36));
                gui.drawString(font, endpointLabel(ref), r[2] + 12, y + 6, hover ? 0xFFFFFFFF : 0xFFE0E8F0, false);
            }
            return;
        }
        if (modal == Modal.SELECT_PRESET) {
            int[] r = selectPanelRect();
            gui.fill(r[2] - 1, r[3] - 1, r[2] + r[0] + 1, r[3] + r[1] + 1, 0xFF526784);
            gui.fill(r[2], r[3], r[2] + r[0], r[3] + r[1], 0xF018202C);
            gui.drawString(font, "选择轨道形状预设（需要源轨段长度一致）", r[2] + 10, r[3] + 10, 0xFFAAFFFF, false);
            if (presets.isEmpty()) {
                gui.drawString(font, "暂无预设文件。目录：hANTE/presets", r[2] + 12, r[3] + 38, 0xFFBBBBBB, false);
                return;
            }
            Rail rail = getRail();
            double currentLength = rail == null ? 0 : rail.getLength();
            int row = presetRowAt(mouseX, mouseY);
            for (int i = 0; i < Math.min(10, presets.size()); i++) {
                RailShapePreset p = presets.get(i);
                int y = r[3] + 34 + i * 22;
                boolean compatible = Double.isFinite(p.sourceLength) && Math.abs(currentLength - p.sourceLength) <= 1.0E-3;
                boolean hover = row == i;
                gui.fill(r[2] + 6, y, r[2] + r[0] - 6, y + 20, hover && compatible ? 0xFF315C78 : 0xFF202A36);
                String label = String.format(Locale.ROOT, "%s   [%.3fM]%s", p.name, p.sourceLength, compatible ? "" : "  长度不匹配");
                gui.drawString(font, label, r[2] + 12, y + 6, compatible ? (hover ? 0xFFFFFFFF : 0xFFE0E8F0) : 0xFF888888, false);
            }
        }
    }

    // ---------------------------------------------------------------------
    // World-space gizmo, markers and brush-like connection preview
    // ---------------------------------------------------------------------

    public static void renderWorld(PoseStack matrices, MultiBufferSource vertexConsumers) {
        RailMoveToolScreen tool = active;
        if (tool == null || Minecraft.getInstance().level == null) return;
        Rail rail = tool.getRail();
        if (rail == null) return;
        Vec3 shift = RenderSpace.worldShift();
        RailExtraSupplier supplier = (RailExtraSupplier) (Object) rail;

        // Free-point placement: the whole rail centerline becomes a solid yellow
        // rectangular bar, matching the rail-node marker's yellow colour.
        if (tool.placingFreePoint) {
            Vec3 prev = null;
            final int guideSegments = 72;
            for (int i = 0; i <= guideSegments; i++) {
                Vec3 cur = rail.getPosition(rail.getLength() * i / guideSegments);
                if (prev != null) drawBeam(matrices, vertexConsumers, prev, cur, shift, 0.05, 0.05, 240, 240, 100);
                prev = cur;
            }
            double[] guide = tool.pickCenterlinePoint(tool.lastMouseXForRender, tool.lastMouseYForRender);
            if (guide[0] >= 0 && guide[1] <= 18.0) {
                Vec3 candidate = rail.getPosition(guide[0] * rail.getLength());
                // Preview of the magenta cube that left-click will create.
                drawCube(matrices, vertexConsumers, candidate, shift, CUBE_HALF * 1.15, 255, 95, 225, 210);
            }
        }

        // Snap target highlight.
        if (tool.snapTargetKey != null) {
            Rail targetRail = tool.findRail(tool.snapTargetKey);
            if (targetRail != null) {
                Vec3 prev = null;
                for (int i = 0; i <= 24; i++) {
                    Vec3 cur = targetRail.getPosition(targetRail.getLength() * i / 24.0);
                    if (prev != null) drawLine(matrices, vertexConsumers, prev, cur, shift, 60, 220, 255);
                    prev = cur;
                }
                drawCross(matrices, vertexConsumers, targetRail.getPosition(0), shift, 60, 255, 255, 0.14);
                drawCross(matrices, vertexConsumers, targetRail.getPosition(targetRail.getLength()), shift, 60, 255, 255, 0.14);
            }
        }

        // Cyan connection points near the selected rail's ends.
        List<ConnectionCluster> clusters = tool.connectionClusters();
        int hoveredCluster = -1;
        if (tool.modal != Modal.CONNECTION) {
            double hoverBest = 11.0;
            for (int i = 0; i < clusters.size(); i++) {
                if (!tool.connectionClusterVisible(clusters.get(i))) continue;
                double[] p = tool.project(tool.connectionMarkerPoint(clusters.get(i)));
                if (p[2] <= 0.02) continue;
                double d = Math.hypot(tool.lastMouseXForRender - p[0], tool.lastMouseYForRender - p[1]);
                if (d < hoverBest) { hoverBest = d; hoveredCluster = i; }
            }
        }
        for (int i = 0; i < clusters.size(); i++) {
            if (!tool.connectionClusterVisible(clusters.get(i))) continue;
            Vec3 base = clusters.get(i).point;
            Vec3 marker = tool.connectionMarkerPoint(clusters.get(i));
            int r = i == hoveredCluster ? 255 : 70, g = i == hoveredCluster ? 255 : 235, b = i == hoveredCluster ? 255 : 245;
            drawLine(matrices, vertexConsumers, base, marker, shift, r, g, b);
            drawCross(matrices, vertexConsumers, marker, shift, r, g, b, clusters.get(i).refs.size() > 1 ? 0.15 : 0.10);
        }

        // Magenta free shaping points: solid cubes, all exactly the same size.
        for (int i = 0; i < supplier.getMoveControls().size(); i++) {
            RailMoveControlPoint c = supplier.getMoveControls().get(i);
            Vec3 pointWorld = rail.getPosition(c.position() * rail.getLength());
            boolean selected = i == tool.selectedControlIndex;
            drawCube(matrices, vertexConsumers, pointWorld, shift, CUBE_HALF,
                    255, selected ? 135 : 72, selected ? 238 : 214, 255);
        }

        // Rotation rings are centered on the fixed pivot: the opposite endpoint
        // for an endpoint selection, or the centerline anchor for a free point.
        Vec3 pivot = tool.rotationPivotWorld();
        Vec3[] basis = new Vec3[2];
        for (int axis = 0; axis < 3; axis++) {
            Vec3 normal = tool.rotationComponentAxis(axis);
            perpendicularBasis(normal, basis);
            boolean selected = tool.rotatingAxis == axis;
            int color = axis == 0 ? 0xFF5B5B : axis == 1 ? 0x55E069 : 0x669CFF;
            if (selected) color = 0xFFFFFF;
            int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
            Vec3 prev = null;
            for (int i = 0; i <= 52; i++) {
                double theta = Math.PI * 2.0 * i / 52.0;
                Vec3 p = pivot.add(basis[0].scale(Math.cos(theta) * ROTATION_RADIUS))
                        .add(basis[1].scale(Math.sin(theta) * ROTATION_RADIUS));
                if (prev != null) drawLine(matrices, vertexConsumers, prev, p, shift, r, g, b);
                prev = p;
            }
        }

        // Translation arrows in local (rotated) axes; pivot is movable end/free point.
        Vec3 center = tool.markerCenter();
        int selected = tool.dragHandle;
        int colX = selected == HANDLE_X ? 0xFFFFFF : 0xFF4040;
        int colY = selected == HANDLE_Y ? 0xFFFFFF : 0x45FF55;
        int colZ = selected == HANDLE_Z ? 0xFFFFFF : 0x5599FF;
        drawAxis(matrices, vertexConsumers, center, tool.localAxisVector(0), shift, colX, selected == HANDLE_X);
        drawAxis(matrices, vertexConsumers, center, tool.localAxisVector(1), shift, colY, selected == HANDLE_Y);
        drawAxis(matrices, vertexConsumers, center, tool.localAxisVector(2), shift, colZ, selected == HANDLE_Z);
        // Center handle: a solid yellow cube using the rail node's exact colour.
        drawCube(matrices, vertexConsumers, center, shift, CUBE_HALF,
                240, 240, selected == HANDLE_CENTER ? 170 : 100, 255);

        // Editable Bezier control polygon. Endpoints P0/Pn stay on the rail;
        // cyan interior points are mathematical handles, not extra track nodes.
        if (supplier.getPathMode() == 1) {
            BezierCurve curve = supplier.getBezier();
            if (curve != null && curve.getPoints().size() >= 3) {
                List<BezierCurve.Vec3> points = curve.getPoints();
                for (int i = 0; i + 1 < points.size(); i++) {
                    BezierCurve.Vec3 a = points.get(i), b = points.get(i + 1);
                    Vec3 from = new Vec3(a.x, a.y, a.z), to = new Vec3(b.x, b.y, b.z);
                    drawLine(matrices, vertexConsumers,
                            from.add(0, 0.025, 0), to.add(0, 0.025, 0), shift, 70, 200, 255);
                }
                for (int i = 1; i < points.size() - 1; i++) {
                    BezierCurve.Vec3 p = points.get(i);
                    boolean activeHandle = i == tool.selectedBezierHandle;
                    drawCube(matrices, vertexConsumers, new Vec3(p.x, p.y, p.z), shift,
                            activeHandle ? CUBE_HALF * 1.45 : CUBE_HALF * 1.1,
                            activeHandle ? 255 : 60, activeHandle ? 230 : 210, activeHandle ? 80 : 255, 255);
                }
            }
        }

        // Brush-style yellow alignment preview while hovering a connection-popup row.
        if (tool.modal == Modal.CONNECTION && tool.hoverConnection != null) {
            Rail previewRail = tool.getOrientedRail(tool.hoverConnection.start, tool.hoverConnection.end);
            if (previewRail != null) {
                Vec3 prev = null;
                for (int i = 0; i <= 40; i++) {
                    Vec3 cur = previewRail.getPosition(previewRail.getLength() * i / 40.0).add(0, 0.04, 0);
                    if (prev != null) {
                        drawLine(matrices, vertexConsumers, prev, cur, shift, 255, 255, 180);
                        drawLine(matrices, vertexConsumers, prev.add(0, 0.025, 0), cur.add(0, 0.025, 0), shift, 255, 255, 180);
                    }
                    prev = cur;
                }
            }
        }
    }

    // Last mouse coordinates for world marker hover. Screen.mouseMoved updates these.
    private double lastMouseXForRender = -1000, lastMouseYForRender = -1000;

    private static void drawAxis(PoseStack matrices, MultiBufferSource consumers, Vec3 center, Vec3 direction,
                                 Vec3 shift, int color, boolean selected) {
        int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
        Vec3 axis = direction.normalize();
        Vec3 tip = center.add(axis.scale(AXIS_LENGTH));
        drawLine(matrices, consumers, center, tip, shift, r, g, b);
        Vec3 back = tip.subtract(axis.scale(0.24));
        Vec3[] basis = new Vec3[2];
        perpendicularBasis(axis, basis);
        for (int i = 0; i < 2; i++) {
            drawLine(matrices, consumers, tip, back.add(basis[i].scale(0.11)), shift, r, g, b);
            drawLine(matrices, consumers, tip, back.subtract(basis[i].scale(0.11)), shift, r, g, b);
        }
        if (selected) {
            drawLine(matrices, consumers, center.add(basis[0].scale(0.025)), tip.add(basis[0].scale(0.025)), shift, r, g, b);
        }
    }

    private static void quad(VertexConsumer consumer, Matrix4f pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             int r, int g, int bl, int alpha) {
        consumer.vertex(pose, (float) a.x, (float) a.y, (float) a.z).color(r, g, bl, alpha).endVertex();
        consumer.vertex(pose, (float) b.x, (float) b.y, (float) b.z).color(r, g, bl, alpha).endVertex();
        consumer.vertex(pose, (float) c.x, (float) c.y, (float) c.z).color(r, g, bl, alpha).endVertex();
        consumer.vertex(pose, (float) d.x, (float) d.y, (float) d.z).color(r, g, bl, alpha).endVertex();
    }

    /** Solid axis-aligned colored cube for gizmo center/free-point handles. */
    private static void drawCube(PoseStack matrices, MultiBufferSource consumers, Vec3 center, Vec3 shift,
                                 double half, int r, int g, int b, int alpha) {
        final Vec3 c = center.add(shift);
        final double x0 = c.x - half, x1 = c.x + half;
        final double y0 = c.y - half, y1 = c.y + half;
        final double z0 = c.z - half, z1 = c.z + half;
        final Vec3 p000 = new Vec3(x0, y0, z0), p100 = new Vec3(x1, y0, z0);
        final Vec3 p110 = new Vec3(x1, y1, z0), p010 = new Vec3(x0, y1, z0);
        final Vec3 p001 = new Vec3(x0, y0, z1), p101 = new Vec3(x1, y0, z1);
        final Vec3 p111 = new Vec3(x1, y1, z1), p011 = new Vec3(x0, y1, z1);
        #if MC_VERSION >= "12000"
        final VertexConsumer vc = consumers.getBuffer(RenderType.debugQuads());
        final Matrix4f pose = matrices.last().pose();
        quad(vc, pose, p000, p100, p110, p010, r, g, b, alpha);
        quad(vc, pose, p101, p001, p011, p111, r, g, b, alpha);
        quad(vc, pose, p001, p000, p010, p011, r, g, b, alpha);
        quad(vc, pose, p100, p101, p111, p110, r, g, b, alpha);
        quad(vc, pose, p010, p110, p111, p011, r, g, b, alpha);
        quad(vc, pose, p001, p101, p100, p000, r, g, b, alpha);
        #endif
    }

    /** Solid rectangular bar between two centerline points (used for free-point placement guide). */
    private static void drawBeam(PoseStack matrices, MultiBufferSource consumers, Vec3 fromWorld, Vec3 toWorld,
                                 Vec3 shift, double halfWidth, double halfHeight, int r, int g, int b) {
        Vec3 delta = toWorld.subtract(fromWorld);
        if (delta.lengthSqr() < 1.0E-10) return;
        Vec3 dir = delta.normalize();
        Vec3 reference = Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 side = dir.cross(reference).normalize().scale(halfWidth);
        Vec3 up = side.cross(dir).normalize().scale(halfHeight);
        Vec3 from = fromWorld.add(shift), to = toWorld.add(shift);
        Vec3 a0 = from.add(side).add(up), a1 = from.subtract(side).add(up);
        Vec3 a2 = from.subtract(side).subtract(up), a3 = from.add(side).subtract(up);
        Vec3 b0 = to.add(side).add(up), b1 = to.subtract(side).add(up);
        Vec3 b2 = to.subtract(side).subtract(up), b3 = to.add(side).subtract(up);
        #if MC_VERSION >= "12000"
        final VertexConsumer vc = consumers.getBuffer(RenderType.debugQuads());
        final Matrix4f pose = matrices.last().pose();
        quad(vc, pose, a0, a1, a2, a3, r, g, b, 255);
        quad(vc, pose, b3, b2, b1, b0, r, g, b, 255);
        quad(vc, pose, a3, a2, b2, b3, r, g, b, 255);
        quad(vc, pose, a1, a0, b0, b1, r, g, b, 255);
        quad(vc, pose, a0, a3, b3, b0, r, g, b, 255);
        quad(vc, pose, a2, a1, b1, b2, r, g, b, 255);
        #endif
    }

    private static void drawCross(PoseStack matrices, MultiBufferSource consumers, Vec3 point, Vec3 shift,
                                  int r, int g, int b, double radius) {
        drawLine(matrices, consumers, point.add(-radius, 0, 0), point.add(radius, 0, 0), shift, r, g, b);
        drawLine(matrices, consumers, point.add(0, -radius, 0), point.add(0, radius, 0), shift, r, g, b);
        drawLine(matrices, consumers, point.add(0, 0, -radius), point.add(0, 0, radius), shift, r, g, b);
    }

    private static void drawLine(PoseStack matrices, MultiBufferSource consumers, Vec3 from, Vec3 to, Vec3 shift,
                                 int r, int g, int b) {
        final Vec3 a = from.add(shift), c = to.add(shift);
        IDrawing.drawLine(matrices, consumers, (float) a.x, (float) a.y, (float) a.z,
                (float) c.x, (float) c.y, (float) c.z, r, g, b);
    }
}
