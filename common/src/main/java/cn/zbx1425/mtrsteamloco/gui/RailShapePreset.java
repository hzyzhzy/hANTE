package cn.zbx1425.mtrsteamloco.gui;

import cn.zbx1425.mtrsteamloco.data.RailMoveControlPoint;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Portable JSON rail-shape preset stored below &lt;gameDir&gt;/hANTE/presets. */
public final class RailShapePreset {
    public String name = "";
    public double sourceLength;
    public Vec3 moveStart = Vec3.ZERO;
    public Vec3 moveEnd = Vec3.ZERO;
    public Vec3 rotation = Vec3.ZERO; // radians
    /** Rigid translation relative to the rail midpoint reference, portable across world coordinates. */
    public Vec3 rotationTranslationRelative = Vec3.ZERO;
    public Vec3 endpointRotationStart = Vec3.ZERO; // radians, raw start accumulator
    public Vec3 endpointRotationEnd = Vec3.ZERO; // radians, raw end accumulator
    public List<RailMoveControlPoint> controls = new ArrayList<>();
    public Map<Double, Float> rollAngleMap = new HashMap<>();
    public Map<Double, Float> heightOffsetMap = new HashMap<>();
    public float rollingOffset = 1.435F / 2F;
    public float verticalCurveRadius = 0F;
    /** Custom path data is stored relative to P0 so presets remain portable. */
    public boolean bezierMode = false;
    public double bezierEpsilon = 0.1;
    public List<Vec3> bezierOffsets = new ArrayList<>();
    public File sourceFile;

    public static File directory(File gameDirectory) {
        return new File(gameDirectory, "hANTE" + File.separator + "presets");
    }

    public static List<RailShapePreset> loadAll(File gameDirectory) {
        List<RailShapePreset> result = new ArrayList<>();
        File dir = directory(gameDirectory);
        File[] files = dir.listFiles((d, n) -> n.toLowerCase().endsWith(".json"));
        if (files == null) return result;
        for (File file : files) {
            try {
                JsonObject obj = JsonParser.parseString(Files.readString(file.toPath(), StandardCharsets.UTF_8)).getAsJsonObject();
                RailShapePreset p = fromJson(obj);
                p.sourceFile = file;
                if (p.name == null || p.name.isBlank()) p.name = file.getName().replaceFirst("\\.json$", "");
                result.add(p);
            } catch (Exception ignored) {
                // A broken user-edited preset must not prevent opening the list.
            }
        }
        result.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return result;
    }

    public void save(File gameDirectory) throws IOException {
        File dir = directory(gameDirectory);
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建预设目录: " + dir);
        String safe = sanitizeFileName(name);
        if (safe.isEmpty()) throw new IOException("预设名称无效");
        File target = new File(dir, safe + ".json");
        Files.writeString(target.toPath(), toJson().toString(), StandardCharsets.UTF_8);
        sourceFile = target;
    }

    private static String sanitizeFileName(String input) {
        String s = input == null ? "" : input.trim();
        s = s.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        while (s.endsWith(".") || s.endsWith(" ")) s = s.substring(0, s.length() - 1);
        if (s.length() > 64) s = s.substring(0, 64);
        return s;
    }

    private JsonObject toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("format", 1);
        root.addProperty("name", name);
        root.addProperty("sourceLength", sourceLength);
        root.add("moveStart", vecToJson(moveStart));
        root.add("moveEnd", vecToJson(moveEnd));
        root.addProperty("rotation_x_deg", Math.toDegrees(rotation.x));
        root.addProperty("rotation_y_deg", Math.toDegrees(rotation.y));
        root.addProperty("rotation_z_deg", Math.toDegrees(rotation.z));
        root.add("rotation_translation_rel", vecToJson(rotationTranslationRelative));
        root.add("endpoint_rotation_start_deg", vecToDegrees(endpointRotationStart));
        root.add("endpoint_rotation_end_deg", vecToDegrees(endpointRotationEnd));
        JsonArray controlArray = new JsonArray();
        for (RailMoveControlPoint c : controls) {
            JsonObject o = new JsonObject();
            o.addProperty("t", c.position());
            o.add("offset", vecToJson(c.offset()));
            o.add("rotation_deg", vecToDegrees(c.rotation()));
            controlArray.add(o);
        }
        root.add("controls", controlArray);
        root.add("rollAngleMap", mapToJson(rollAngleMap));
        root.add("heightOffsetMap", mapToJson(heightOffsetMap));
        root.addProperty("rollingOffset", rollingOffset);
        root.addProperty("verticalCurveRadius", verticalCurveRadius);
        if (bezierMode && bezierOffsets.size() >= 2) {
            JsonArray points = new JsonArray();
            for (Vec3 point : bezierOffsets) points.add(vecToJson(point));
            root.add("bezierOffsets", points);
            root.addProperty("bezierEpsilon", bezierEpsilon);
        }
        return root;
    }

    private static RailShapePreset fromJson(JsonObject root) {
        RailShapePreset p = new RailShapePreset();
        p.name = root.has("name") ? root.get("name").getAsString() : "";
        p.sourceLength = root.get("sourceLength").getAsDouble();
        p.moveStart = vecFromJson(root.getAsJsonArray("moveStart"));
        p.moveEnd = vecFromJson(root.getAsJsonArray("moveEnd"));
        p.rotation = new Vec3(Math.toRadians(root.get("rotation_x_deg").getAsDouble()),
                Math.toRadians(root.get("rotation_y_deg").getAsDouble()),
                Math.toRadians(root.get("rotation_z_deg").getAsDouble()));
        p.rotationTranslationRelative = root.has("rotation_translation_rel")
                ? vecFromJson(root.getAsJsonArray("rotation_translation_rel")) : Vec3.ZERO;
        p.endpointRotationStart = root.has("endpoint_rotation_start_deg")
                ? vecFromDegrees(root.getAsJsonArray("endpoint_rotation_start_deg")) : Vec3.ZERO;
        p.endpointRotationEnd = root.has("endpoint_rotation_end_deg")
                ? vecFromDegrees(root.getAsJsonArray("endpoint_rotation_end_deg")) : Vec3.ZERO;
        for (JsonElement e : root.getAsJsonArray("controls")) {
            JsonObject o = e.getAsJsonObject();
            double t = o.get("t").getAsDouble();
            if (t > 1.0E-4 && t < 1.0 - 1.0E-4) {
                Vec3 controlRotation = o.has("rotation_deg")
                        ? vecFromDegrees(o.getAsJsonArray("rotation_deg")) : Vec3.ZERO;
                p.controls.add(new RailMoveControlPoint(t, vecFromJson(o.getAsJsonArray("offset")), controlRotation));
            }
        }
        p.rollAngleMap = mapFromJson(root.getAsJsonObject("rollAngleMap"));
        p.heightOffsetMap = mapFromJson(root.getAsJsonObject("heightOffsetMap"));
        p.rollingOffset = root.has("rollingOffset") ? root.get("rollingOffset").getAsFloat() : 1.435F / 2F;
        p.verticalCurveRadius = root.has("verticalCurveRadius") ? root.get("verticalCurveRadius").getAsFloat() : 0F;
        if (root.has("bezierOffsets") && root.get("bezierOffsets").isJsonArray()) {
            for (JsonElement element : root.getAsJsonArray("bezierOffsets")) {
                if (element.isJsonArray() && element.getAsJsonArray().size() == 3) {
                    p.bezierOffsets.add(vecFromJson(element.getAsJsonArray()));
                }
            }
            p.bezierMode = p.bezierOffsets.size() >= 2;
            p.bezierEpsilon = root.has("bezierEpsilon") ? root.get("bezierEpsilon").getAsDouble() : 0.1;
        }
        return p;
    }

    private static JsonArray vecToJson(Vec3 v) {
        JsonArray a = new JsonArray();
        a.add(v.x); a.add(v.y); a.add(v.z);
        return a;
    }

    private static Vec3 vecFromJson(JsonArray a) {
        return new Vec3(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble());
    }

    private static JsonArray vecToDegrees(Vec3 v) {
        JsonArray a = new JsonArray();
        a.add(Math.toDegrees(v.x)); a.add(Math.toDegrees(v.y)); a.add(Math.toDegrees(v.z));
        return a;
    }

    private static Vec3 vecFromDegrees(JsonArray a) {
        return new Vec3(Math.toRadians(a.get(0).getAsDouble()), Math.toRadians(a.get(1).getAsDouble()),
                Math.toRadians(a.get(2).getAsDouble()));
    }

    private static JsonObject mapToJson(Map<Double, Float> map) {
        JsonObject o = new JsonObject();
        for (Map.Entry<Double, Float> e : map.entrySet()) o.addProperty(Double.toString(e.getKey()), e.getValue());
        return o;
    }

    private static Map<Double, Float> mapFromJson(JsonObject o) {
        Map<Double, Float> result = new HashMap<>();
        if (o == null) return result;
        for (String key : o.keySet()) {
            try {
                result.put(Double.parseDouble(key), o.get(key).getAsFloat());
            } catch (NumberFormatException ignored) {
            }
        }
        return result;
    }
}
