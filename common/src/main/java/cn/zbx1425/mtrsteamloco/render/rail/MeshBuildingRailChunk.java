package cn.zbx1425.mtrsteamloco.render.rail;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.data.RailExtraSupplier;
import cn.zbx1425.mtrsteamloco.data.RailModelProperties;
import cn.zbx1425.mtrsteamloco.data.RailModelRegistry;
import cn.zbx1425.sowcer.batch.BatchManager;
import cn.zbx1425.sowcer.batch.EnqueueProp;
import cn.zbx1425.sowcer.batch.MaterialProp;
import cn.zbx1425.sowcer.batch.ShaderProp;
import cn.zbx1425.sowcer.math.Matrix4f;
import cn.zbx1425.sowcer.math.Vector3f;
import cn.zbx1425.sowcer.model.Model;
import cn.zbx1425.sowcer.model.VertArrays;
import cn.zbx1425.sowcer.vertex.VertAttrMapping;
import cn.zbx1425.sowcer.vertex.VertAttrSrc;
import cn.zbx1425.sowcer.vertex.VertAttrState;
import cn.zbx1425.sowcer.vertex.VertAttrType;
import cn.zbx1425.sowcerext.model.RawMesh;
import cn.zbx1425.sowcerext.model.RawModel;
import cn.zbx1425.sowcerext.model.Vertex;
import mtr.data.Rail;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Map;

public class MeshBuildingRailChunk extends RailChunkBase {
    private final RawModel railModel;

    private boolean deform = false;
    private Model uploadedCombinedModel;
    private VertArrays vertArrays;

    private static final double ACCEPT_THRESHOLD = 1.0E-4;
    private static final double HALF_ACCEPT_THRESHOLD = ACCEPT_THRESHOLD / 2;

    private static final VertAttrMapping RAIL_MAPPING = new VertAttrMapping.Builder()
            .set(VertAttrType.POSITION, VertAttrSrc.VERTEX_BUF)
            .set(VertAttrType.COLOR, VertAttrSrc.VERTEX_BUF_OR_GLOBAL)
            .set(VertAttrType.UV_TEXTURE, VertAttrSrc.VERTEX_BUF)
            .set(VertAttrType.UV_OVERLAY, VertAttrSrc.GLOBAL)
            .set(VertAttrType.UV_LIGHTMAP, VertAttrSrc.VERTEX_BUF_OR_GLOBAL)
            .set(VertAttrType.NORMAL, VertAttrSrc.VERTEX_BUF)
            .set(VertAttrType.MATRIX_MODEL, VertAttrSrc.GLOBAL)
            .build();

    protected MeshBuildingRailChunk(Long chunkId, String modelKey) {
        super(chunkId, modelKey);
        this.railModel = RailModelRegistry.getProperty(modelKey).getRawModel();
    }

    @Override
    public void rebuildBuffer(Level world) {
        super.rebuildBuffer(world);
        if (railModel == null) return;

        RawModel combinedModel = ClientConfig.enableRailDeform ? transformModelDeform(world) : transformModel(world);
        if (vertArrays != null) vertArrays.close();
        if (uploadedCombinedModel != null) uploadedCombinedModel.close();
        uploadedCombinedModel = combinedModel.upload(RAIL_MAPPING);
        vertArrays = VertArrays.createAll(uploadedCombinedModel, RAIL_MAPPING, null);
    }

    private RawModel transformModel(Level world) {
        deform = false;
        final boolean precise = ClientConfig.precisionFix;
        Vec3 chunkOrigin = getChunkOrigin();
        float yMin = 256, yMax = -64;
        RawModel combinedModel = new RawModel();
        for (Map.Entry<BakedRail, ArrayList<Matrix4f>> entry : containingRails.entrySet()) {
            ArrayList<Matrix4f> railSpan = entry.getValue();
            for (Matrix4f pieceMat : railSpan) {
                final Vec3 lightPos = precise
                        ? chunkOrigin.add(pieceMat.getTranslationPart().toVec3())
                        : pieceMat.getTranslationPart().toVec3();
                yMin = Math.min(yMin, (float) lightPos.y);
                yMax = Math.max(yMax, (float) lightPos.y);
                final BlockPos lightBlockPos = new BlockPos(Mth.floor(lightPos.x), Mth.floor(lightPos.y + 0.1), Mth.floor(lightPos.z));
                final int light = LightTexture.pack(world.getBrightness(LightLayer.BLOCK, lightBlockPos), world.getBrightness(LightLayer.SKY, lightBlockPos));
                combinedModel.appendTransformed(railModel, pieceMat, entry.getKey().color, light);
            }
        }
        if (yMin > yMax) yMin = yMax;
        setBoundingBox(yMin, yMax);
        return combinedModel;
    }

    private RawModel transformModelDeform(Level world) {
        deform = true;
        final boolean precise = ClientConfig.precisionFix;
        final Vec3 chunkOrigin = getChunkOrigin();
        float yMin = 256, yMax = -64;
        RawModel combinedModel = new RawModel();
        for (BakedRail bakedRail : containingRails.keySet()) {
            Rail rail = bakedRail.rail;
            RailModelProperties prop = bakedRail.getProperties();
            if (prop == null || prop.repeatInterval <= 0) continue;
            RailExtraSupplier supplier = (RailExtraSupplier) rail;
            boolean reverse = supplier.getRenderReversed();
            float interval = prop.repeatInterval;
            float yOffset = prop.yOffset;
            final RailArcPath movedPath = bakedRail.movedPath;
            if (movedPath != null && movedPath.getLength() > 1.0E-7) {
                // Physical-distance tiling for a moved rail. Old code walked
                // the original raw parameter and scaled each piece by its new
                // gap, which stretched the sleepers when the path got longer.
                final double totalLength = movedPath.getLength();
                final int pieceCount = Math.max(1, (int) Math.round(totalLength / interval));
                final double ins = totalLength / pieceCount;
                if (ins <= 0) continue;
                for (int pieceIndex = 0; pieceIndex < pieceCount; pieceIndex++) {
                    final double centerArc = (pieceIndex + 0.5) * ins;
                    final Vec3 midpoint = movedPath.positionAtArc(centerArc);
                    if (BakedRail.chunkIdFromWorldPos((int) midpoint.x, (int) midpoint.z) != chunkId) continue;

                    yMin = Math.min(yMin, (float) midpoint.y);
                    yMax = Math.max(yMax, (float) midpoint.y);
                    final BlockPos lightBlockPos = new BlockPos(Mth.floor(midpoint.x), Mth.floor(midpoint.y + 0.1), Mth.floor(midpoint.z));
                    final int light = LightTexture.pack(world.getBrightness(LightLayer.BLOCK, lightBlockPos), world.getBrightness(LightLayer.SKY, lightBlockPos));

                    RawModel piece = railModel.copy();
                    for (Map.Entry<MaterialProp, RawMesh> meshEntry : piece.meshList.entrySet()) {
                        for (Vertex vertex : meshEntry.getValue().vertices) {
                            double arcDistance = centerArc + ins * (vertex.position.z() / interval) * (reverse ? -1 : 1);
                            arcDistance = Math.max(0.0, Math.min(totalLength, arcDistance));
                            Matrix4f matrix = getMovedLookAtMat(rail, movedPath, arcDistance, yOffset, reverse, precise ? chunkOrigin : null);
                            vertex.position = matrix.transform(new Vector3f(vertex.position.x(), vertex.position.y(), 0));
                            vertex.normal = matrix.transform3(vertex.normal);
                            vertex.light = light;
                            vertex.color = bakedRail.color;
                        }
                    }
                    combinedModel.append(piece);
                }
                continue;
            }
            final double length = rail.getLength() - ACCEPT_THRESHOLD;
            if (length <= 0 || !Double.isFinite(length)) continue;
            final double ins = length / Math.max(1, Math.round(length / interval));
            if (ins <= 0) continue;
            final double halfIns = ins / 2;

            for (double i = halfIns; i <= length; i += ins) {
                Vec3 midpoint = rail.getPosition(i);
                if (BakedRail.chunkIdFromWorldPos((int) midpoint.x, (int) midpoint.z) != chunkId) continue;

                yMin = Math.min(yMin, (float) midpoint.y);
                yMax = Math.max(yMax, (float) midpoint.y);
                final BlockPos lightBlockPos = new BlockPos(Mth.floor(midpoint.x), Mth.floor(midpoint.y + 0.1), Mth.floor(midpoint.z));
                final int light = LightTexture.pack(world.getBrightness(LightLayer.BLOCK, lightBlockPos), world.getBrightness(LightLayer.SKY, lightBlockPos));

                RawModel piece = railModel.copy();
                for (Map.Entry<MaterialProp, RawMesh> meshEntry : piece.meshList.entrySet()) {
                    for (Vertex vertex : meshEntry.getValue().vertices) {
                        double arcDistance = transform(i, ins, interval, vertex.position.z(), reverse);
                        Matrix4f matrix = getLookAtMat(rail, arcDistance, yOffset, reverse, precise ? chunkOrigin : null);
                        vertex.position = matrix.transform(new Vector3f(vertex.position.x(), vertex.position.y(), 0));
                        vertex.normal = matrix.transform3(vertex.normal);
                        vertex.light = light;
                        vertex.color = bakedRail.color;
                    }
                }
                combinedModel.append(piece);
            }
        }
        if (yMin > yMax) yMin = yMax;
        setBoundingBox(yMin, yMax);
        return combinedModel;
    }

    private double transform(double i, double di, double interval, double value, boolean reverse) {
        return i + di * (value / interval) * (reverse ? -1 : 1);
    }

    private Matrix4f getLookAtMat(Rail rail, double value, float yOffset, boolean reverse, Vec3 originShift) {
        double railLength = rail.getLength();
        if (value < HALF_ACCEPT_THRESHOLD) value = HALF_ACCEPT_THRESHOLD;
        else if (value + HALF_ACCEPT_THRESHOLD > railLength) value = railLength - HALF_ACCEPT_THRESHOLD;
        Vec3 from = rail.getPosition(value - HALF_ACCEPT_THRESHOLD);
        Vec3 to = rail.getPosition(value + HALF_ACCEPT_THRESHOLD);
        Vec3 mid = from.add(to).scale(0.5F);
        if (originShift != null) mid = mid.subtract(originShift);
        float roll = RailExtraSupplier.getRollAngle(rail, value);
        return BakedRail.getLookAtMat(mid, from, to, roll, yOffset, reverse);
    }

    private Matrix4f getMovedLookAtMat(Rail rail, RailArcPath path, double arc, float yOffset, boolean reverse, Vec3 originShift) {
        final double totalLength = path.getLength();
        final double clampedArc = Math.max(0.0, Math.min(totalLength, arc));
        final double probe = Math.min(5.0E-4, totalLength * 0.25);
        final Vec3 from = path.positionAtArc(Math.max(0.0, clampedArc - probe));
        final Vec3 to = path.positionAtArc(Math.min(totalLength, clampedArc + probe));
        Vec3 mid = path.positionAtArc(clampedArc);
        if (originShift != null) mid = mid.subtract(originShift);
        final float roll = RailExtraSupplier.getRollAngle(rail, path.rawAtArc(clampedArc));
        return BakedRail.getLookAtMat(mid, from, to, roll, yOffset, reverse);
    }

    @Override
    public void enqueue(BatchManager batchManager, ShaderProp shaderProp) {
        if (railModel == null) return;
        if (vertArrays == null) return;
        if (ClientConfig.enableRailDeform != deform) isDirty = true;

        Matrix4f modelMatrix;
        if (ClientConfig.precisionFix) {
            Vec3 cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            Vec3 chunkOrigin = getChunkOrigin();
            modelMatrix = RailChunkBase.chunkViewMatrix(shaderProp.viewMatrix, chunkOrigin, cameraPos);
        } else {
            modelMatrix = shaderProp.viewMatrix;
        }
        VertAttrState attrState = new VertAttrState().setModelMatrix(modelMatrix).setOverlayUVNoOverlay();
        if (!RailRenderDispatcher.isHoldingRailItem) attrState.setColor(-1);
        batchManager.enqueue(vertArrays, new EnqueueProp(attrState), ShaderProp.DEFAULT);
    }

    @Override
    public void close() {
        if (vertArrays != null) vertArrays.close();
        if (uploadedCombinedModel != null) uploadedCombinedModel.close();
        vertArrays = null;
        uploadedCombinedModel = null;
    }
}
