package cn.zbx1425.mtrsteamloco.data;

import cn.zbx1425.mtrsteamloco.Main;
import cn.zbx1425.mtrsteamloco.MainClient;
import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.render.integration.MtrModelRegistryUtil;
import cn.zbx1425.mtrsteamloco.render.scripting.ScriptHolder;
import cn.zbx1425.sowcer.util.GlStateTracker;
import cn.zbx1425.sowcer.math.Matrix4f;
import cn.zbx1425.sowcer.math.Vector3f;
import cn.zbx1425.sowcerext.model.ModelCluster;
import cn.zbx1425.sowcerext.model.RawMesh;
import cn.zbx1425.sowcerext.model.RawModel;
import cn.zbx1425.sowcerext.model.Vertex;
import cn.zbx1425.sowcerext.util.ResourceUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Pair;
import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import mtr.mappings.Text;
import mtr.mappings.Utilities;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;
import cn.zbx1425.mtrsteamloco.BuildConfig;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Supplier;

public class EyeCandyRegistry {
    public static Map<String, EyeCandyProperties> elements = new LinkedHashMap<>();

    public static void register(String key, EyeCandyProperties properties) {
        elements.put(key, properties);
    }

    public static void reload(ResourceManager resourceManager) {
        LinkedHashMap<String, EyeCandyProperties> loaded = new LinkedHashMap<>();
        List<Pair<ResourceLocation, Resource>> resources =
                MtrModelRegistryUtil.listResources(resourceManager, "mtrsteamloco", "eyecandies", ".json");
        for (Pair<ResourceLocation, Resource> pair : resources) {
            try {
                try (InputStream is = Utilities.getInputStream(pair.getSecond())) {
                    JsonObject rootObj = (new JsonParser()).parse(IOUtils.toString(is, StandardCharsets.UTF_8)).getAsJsonObject();
                    if (rootObj.has("model") || rootObj.has("scriptFiles") || rootObj.has("scriptTexts")) {
                        String key = FilenameUtils.getBaseName(pair.getFirst().getPath());
                        loaded.put(key, loadFromJson(resourceManager, key, rootObj));
                    } else {
                        for (Map.Entry<String, JsonElement> entry : rootObj.entrySet()) {
                            if (!entry.getValue().isJsonObject()) continue;
                            String key = entry.getKey().toLowerCase(Locale.ROOT);
                            try {
                                JsonObject obj = entry.getValue().getAsJsonObject();
                                loaded.put(key, loadFromJson(resourceManager, key, obj));
                            } catch (Exception ex) {
                                Main.LOGGER.error("Failed loading eye-candy entry '{}' in {}", key, pair.getFirst(), ex);
                                MtrModelRegistryUtil.recordLoadingError("Failed loading Eye-candy " + key + " in " + pair.getFirst(), ex);
                            }
                        }
                    }
                }
            } catch (Exception ex) {
                Main.LOGGER.error("Failed loading eye-candy: " + pair.getFirst().toString(), ex);
                MtrModelRegistryUtil.recordLoadingError("Failed loading Eye-candy " + pair.getFirst().toString(), ex);
            }
        }
        elements = loaded;
    }

    public static EyeCandyProperties getProperty(String key) {
        return elements.getOrDefault(key, null);
    }

    private static EyeCandyProperties loadFromJson(ResourceManager resourceManager, String key, JsonObject obj) throws Exception {
        if (key.isEmpty()) {
            throw new IllegalArgumentException("Invalid eye-candy key: " + key + " (empty)");
        }

        if (obj.has("atlasIndex")) {
            MainClient.atlasManager.load(
                    MtrModelRegistryUtil.resourceManager,  new ResourceLocation(obj.get("atlasIndex").getAsString())
            );
        }

        int lightLevel = 0;
        if (obj.has("lightLevel")) {
            lightLevel = obj.get("lightLevel").getAsInt();
        }

        Supplier<ModelCluster> modelSupplier = null;
        final EyeCandyProperties[] propertiesHolder = new EyeCandyProperties[1];
        if (obj.has("model")) {
            final JsonObject modelObj = obj;
            modelSupplier = () -> {
                try {
                    ModelCluster cluster = loadModel(resourceManager, key, modelObj);
                    if (cluster != null && propertiesHolder[0] != null) {
                        setupItemPreview(propertiesHolder[0], cluster, resourceManager, modelObj, key);
                    }
                    return cluster;
                } catch (Exception ex) {
                    Main.LOGGER.error("Failed loading eye-candy model: " + key, ex);
                    MtrModelRegistryUtil.recordLoadingError("Failed loading Eye-candy " + key, ex);
                    return null;
                }
            };
        }
        ScriptHolder script = null;
        if (obj.has("scriptFiles")) {
            script = new ScriptHolder();
            Map<ResourceLocation, String> scripts = new Object2ObjectArrayMap<>();
            if (obj.has("scriptTexts")) {
                JsonArray scriptTexts = obj.get("scriptTexts").getAsJsonArray();
                for (int i = 0; i < scriptTexts.size(); i++) {
                    scripts.put(new ResourceLocation("mtrsteamloco", "script_texts/" + key + "/" + i),
                            scriptTexts.get(i).getAsString());
                }
            }
            JsonArray scriptFiles = obj.get("scriptFiles").getAsJsonArray();
            for (int i = 0; i < scriptFiles.size(); i++) {
                ResourceLocation scriptLocation = new ResourceLocation(scriptFiles.get(i).getAsString());
                scripts.put(scriptLocation, ResourceUtil.readResource(resourceManager, scriptLocation));
            }
            script.load("EyeCandy " + key, "Block", resourceManager, scripts, obj, key);
        }
        String shape = obj.has("shape")? obj.get("shape").getAsString() : "0, 0, 0, 16, 16, 16";
        String collisionShape = obj.has("collisionShape") ? obj.get("collisionShape").getAsString() : "0, 0, 0, 0, 0, 0";
        boolean fixedMatrix = obj.has("fixedMatrix") ? obj.get("fixedMatrix").getAsBoolean() : false;
        boolean isTicketBarrier = obj.has("isTicketBarrier") ? obj.get("isTicketBarrier").getAsBoolean() : false;
        boolean isEntrance = obj.has("isEntrance") ? obj.get("isEntrance").getAsBoolean() : false;
        boolean asPlatform = obj.has("asPlatform") ? obj.get("asPlatform").getAsBoolean() : false;
        if (modelSupplier == null && script == null) {
            throw new IllegalArgumentException("Invalid eye-candy json: " + key);
        } else if (modelSupplier != null) {
            EyeCandyProperties properties = EyeCandyProperties.lazy(obj.has("name") ? Text.translatable(obj.get("name").getAsString()) : Text.literal(key), modelSupplier, script, shape, collisionShape, fixedMatrix, lightLevel, isTicketBarrier, isEntrance, asPlatform);
            propertiesHolder[0] = properties;
            if (!ClientConfig.experimentalLazyEyeCandyModels) {
                properties.getModel();
            }
            return properties;
        } else {
            return new EyeCandyProperties(obj.has("name") ? Text.translatable(obj.get("name").getAsString()) : Text.literal(key), null, script, shape, collisionShape, fixedMatrix, lightLevel, isTicketBarrier, isEntrance, asPlatform);
        }
    }

    /**
     * Prepares the 3D item icon in the same way as MTR34: an optional explicit raw itemModel file,
     * otherwise the eye-candy's own model, is rotated -30 degrees around Y and auto-fitted into a
     * 0.5-block-radius, 1-block-tall box standing on y=0 of the item slot.
     */
    private static void setupItemPreview(EyeCandyProperties properties, ModelCluster mainCluster,
                                         ResourceManager resourceManager, JsonObject obj, String key) {
        ModelCluster itemCluster = mainCluster;
        if (obj.has("itemModel")) {
            String path = obj.get("itemModel").getAsString();
            String[] parts = path.split("/");
            String fileName = parts.length == 0 ? path : parts[parts.length - 1];
            if (!path.endsWith(".png") && fileName.contains(".")) {
                boolean needProtection = !GlStateTracker.isStateProtected;
                if (needProtection) GlStateTracker.capture();
                try {
                    RawModel rawModel = MainClient.modelManager.loadRawModel(resourceManager,
                            new ResourceLocation(path), MainClient.atlasManager).copy();
                    rawModel.sourceLocation = new ResourceLocation(rawModel.sourceLocation.toString() + "/" + key + "/item");
                    itemCluster = MainClient.modelManager.uploadVertArrays(rawModel);
                } catch (Exception ex) {
                    Main.LOGGER.warn("Failed loading itemModel '{}' for eye-candy '{}'; using its main model instead", path, key, ex);
                    itemCluster = mainCluster;
                } finally {
                    if (needProtection) GlStateTracker.restore();
                }
            } else {
                // Baked item-model/texture remapping from MTR34 is not ported; a 3D preview is
                // still preferable to a blank/default item, so fall back to the eye-candy model.
                Main.LOGGER.info("Eye-candy '{}': baked itemModel '{}' is not supported, using 3D auto preview", key, path);
            }
        }
        properties.setItemPreview(itemCluster, createItemTransform(itemCluster));
    }

    public static Matrix4f createItemTransform(ModelCluster cluster) {
        Matrix4f transform = new Matrix4f();
        transform.rotateY((float) Math.toRadians(-30));
        float minx = 0, miny = 0, minz = 0, maxx = 0, maxy = 0, maxz = 0;
        RawModel[] parts = new RawModel[]{cluster.opaqueParts, cluster.translucentParts};
        for (RawModel rm : parts) {
            if (rm == null) continue;
            for (RawMesh mesh : rm.meshList.values()) {
                for (Vertex vert : mesh.vertices) {
                    if (vert.position == null) continue;
                    Vector3f pos = transform.transform(vert.position);
                    minx = Math.min(minx, pos.x());
                    maxx = Math.max(maxx, pos.x());
                    miny = Math.min(miny, pos.y());
                    maxy = Math.max(maxy, pos.y());
                    minz = Math.min(minz, pos.z());
                    maxz = Math.max(maxz, pos.z());
                }
            }
        }
        miny = Math.min(miny, 0);
        float xm = Math.max(Math.abs(minx), Math.abs(maxx));
        float ym = maxy - miny;
        float zm = Math.max(Math.abs(minz), Math.abs(maxz));
        float f1 = 0.5f / Math.max(0.5f, Math.max(xm, zm));
        float f2 = 1f / Math.max(1f, ym);
        float scale = Math.min(f1, f2);
        transform.scale(scale, scale, scale);
        transform.translate(0, -miny, 0);
        return transform;
    }

    private static ModelCluster loadModel(ResourceManager resourceManager, String key, JsonObject obj) throws Exception {
        boolean needProtection = !GlStateTracker.isStateProtected;
        if (needProtection) GlStateTracker.capture();
        try {
            RawModel rawModel = MainClient.modelManager.loadRawModel(resourceManager,
                    new ResourceLocation(obj.get("model").getAsString()), MainClient.atlasManager).copy();

            if (obj.has("textureId")) {
                rawModel.replaceTexture("default.png", new ResourceLocation(obj.get("textureId").getAsString()));
            }
            if (obj.has("flipV") && obj.get("flipV").getAsBoolean()) {
                rawModel.applyUVMirror(false, true);
            }

            if (obj.has("translation")) {
                JsonArray vec = obj.get("translation").getAsJsonArray();
                rawModel.applyTranslation(vec.get(0).getAsFloat(), vec.get(1).getAsFloat(), vec.get(2).getAsFloat());
            }
            if (obj.has("rotation")) {
                JsonArray vec = obj.get("rotation").getAsJsonArray();
                rawModel.applyRotation(new Vector3f(1, 0, 0), vec.get(0).getAsFloat());
                rawModel.applyRotation(new Vector3f(0, 1, 0), vec.get(1).getAsFloat());
                rawModel.applyRotation(new Vector3f(0, 0, 1), vec.get(2).getAsFloat());
            }
            if (obj.has("scale")) {
                JsonArray vec = obj.get("scale").getAsJsonArray();
                rawModel.applyScale(vec.get(0).getAsFloat(), vec.get(1).getAsFloat(), vec.get(2).getAsFloat());
            }
            if (obj.has("mirror")) {
                JsonArray vec = obj.get("mirror").getAsJsonArray();
                rawModel.applyMirror(
                        vec.get(0).getAsBoolean(), vec.get(1).getAsBoolean(), vec.get(2).getAsBoolean(),
                        vec.get(0).getAsBoolean(), vec.get(1).getAsBoolean(), vec.get(2).getAsBoolean()
                );
            }

            rawModel.sourceLocation = new ResourceLocation(rawModel.sourceLocation.toString() + "/" + key);
            return MainClient.modelManager.uploadVertArrays(rawModel);
        } finally {
            if (needProtection) GlStateTracker.restore();
        }
    }
}
