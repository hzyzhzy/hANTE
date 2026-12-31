package cn.zbx1425.sowcer.shader;

import cn.zbx1425.mtrsteamloco.Main;
import cn.zbx1425.sowcer.ContextCapability;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
#if MC_VERSION < "11900"
import net.minecraft.server.packs.resources.SimpleResource;
#endif
import org.apache.commons.io.IOUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;

public class PatchingResourceProvider implements ResourceProvider {
    private final ResourceProvider source;

    public PatchingResourceProvider(ResourceProvider source) {
        this.source = source;
    }

    @Override
#if MC_VERSION >= "11900"
    public Optional<Resource> getResource(ResourceLocation resourceLocation) {
#else
    public Resource getResource(ResourceLocation resourceLocation) throws IOException {
#endif
        try {
            if (resourceLocation.getPath().contains("_modelmat"))
                resourceLocation = new ResourceLocation(resourceLocation.getNamespace(),
                        resourceLocation.getPath().replace("_modelmat", ""));

            InputStream srcInputStream;
#if MC_VERSION >= "11900"
            Optional<Resource> srcResource = source.getResource(resourceLocation);
            if (srcResource.isEmpty()) {
                return Optional.empty();
            } else {
                srcInputStream = srcResource.get().open();
            }
#else
            Resource srcResource = source.getResource(resourceLocation);
            srcInputStream = srcResource.getInputStream();
#endif
            String returningContent = "";

            if (resourceLocation.getPath().endsWith(".json")) {
                String srcContent = IOUtils.toString(srcInputStream, StandardCharsets.UTF_8);
                JsonObject data = Main.JSON_PARSER.parse(srcContent).getAsJsonObject();
                data.addProperty("vertex", data.get("vertex").getAsString() + "_modelmat");

                JsonArray attribArray = data.get("attributes").getAsJsonArray();
                int dummyAttribCount = 6 - attribArray.size();
                for (int i = 0; i < dummyAttribCount; i++) {
                    attribArray.add("Dummy" + i);
                }
                attribArray.add("ModelMat");
                // ★ 法线贴图：只给实体管线（cutout / translucent_cull）追加 NormalSampler
                //   与 NormalStrength；beacon_beam（灯条）用不到，不动它。
                if (resourceLocation.getPath().contains("rendertype_entity_")) {
                    if (data.has("samplers")) {
                        JsonObject normalSampler = new JsonObject();
                        normalSampler.addProperty("name", "NormalSampler");
                        data.getAsJsonArray("samplers").add(normalSampler);
                    }
                    if (data.has("uniforms")) {
                        JsonObject strength = new JsonObject();
                        strength.addProperty("name", "NormalStrength");
                        strength.addProperty("type", "float");
                        strength.addProperty("count", 1);
                        JsonArray values = new JsonArray();
                        values.add(new JsonPrimitive(0.0));
                        strength.add("values", values);
                        data.getAsJsonArray("uniforms").add(strength);
                    }
                }
                returningContent = data.toString();
                srcInputStream.close();
            } else if (resourceLocation.getPath().endsWith(".vsh")) {
                String srcContent = IOUtils.toString(srcInputStream, StandardCharsets.UTF_8);
                returningContent = patchVertexShaderSource(srcContent);
                srcInputStream.close();
            } else if (resourceLocation.getPath().endsWith(".fsh")) {
                String srcContent = IOUtils.toString(srcInputStream, StandardCharsets.UTF_8);
                returningContent = patchFragmentShaderSource(srcContent, resourceLocation.getPath());
                srcInputStream.close();
            } else {
                return srcResource;
            }

            final InputStream newContentStream = new ByteArrayInputStream(returningContent.getBytes(StandardCharsets.UTF_8));
#if MC_VERSION >= "11903"
            return Optional.of(new Resource(srcResource.get().source(), () -> newContentStream));
#elif MC_VERSION >= "11900"
            return Optional.of(new Resource(srcResource.get().sourcePackId(), () -> newContentStream));
#else
            return new SimpleResource(srcResource.getSourceName(), resourceLocation, newContentStream, null);
#endif
        } catch (IOException ignored) {
#if MC_VERSION >= "11900"
            return Optional.empty();
#else
            throw ignored;
#endif
        }
    }

    public static String patchVertexShaderSource(String srcContent) {
        String[] contentParts = srcContent.split("void main");
        contentParts[0] = contentParts[0]
                .replace("uniform mat4 ModelViewMat;", "uniform mat4 ModelViewMat;\nin mat4 ModelMat;")
        ;
        if (ContextCapability.isGL4ES) {
            contentParts[0] = contentParts[0].replace("ivec2", "vec2");
        }
        contentParts[1] = contentParts[1]
                .replaceAll("\\bPosition\\b", "(MODELVIEWMAT * ModelMat * vec4(Position, 1.0)).xyz")
                .replaceAll("\\bNormal\\b", "normalize(mat3(MODELVIEWMAT * ModelMat) * Normal)")
                .replace("ModelViewMat", "mat4(1.0)")
                .replace("MODELVIEWMAT", "ModelViewMat")
        ;
        // ★ 法线贴图需要片元里能拿到视空间位置与视空间法线（用来构造 TBN）。
        //   ⚠ 必须放在上面那串替换**之后**插入 —— 否则这里写的 Position / Normal / ModelViewMat
        //     会被那几条 replace / replaceAll 再处理一次（位置会被包两层变换），全错。
        if (srcContent.contains("in vec3 Normal;") && contentParts[0].contains("out vec4 normal;")) {
            contentParts[0] += "\nout vec3 hViewPos;\nout vec3 hNormalVS;\n";
            final int brace = contentParts[1].indexOf('{');
            if (brace >= 0) {
                contentParts[1] = contentParts[1].substring(0, brace + 1)
                        + "\n    hViewPos = (ModelViewMat * ModelMat * vec4(Position, 1.0)).xyz;"
                        + "\n    hNormalVS = normalize(mat3(ModelViewMat * ModelMat) * Normal);\n"
                        + contentParts[1].substring(brace + 1);
            }
        }
        return contentParts[0] + "void main" + contentParts[1];
    }

    /**
     * ★ 给实体片元着色器注入法线贴图逻辑（hANTE 新增）。
     *
     * 只处理 rendertype_entity_*（cutout / translucent_cull）；beacon_beam（灯条）不动。
     * 找不到锚点就原样返回 —— 宁可没有法线效果，也不能把原版着色器改坏。
     *
     * 原理：
     *   · vsh 已经输出 hViewPos（视空间位置）和 hNormalVS（视空间几何法线）；
     *   · 这里用屏幕空间导数（dFdx/dFdy）从位置与 UV 的变化率重建切线基（不需要顶点带切线）；
     *   · 采样 NormalSampler（切线空间法线，RGB = 2*n-1），变换到视空间；
     *   · 用与该 shader 原有的 minecraft_mix_light 完全相同的公式（0.6/0.4），
     *     比较「扰动后法线 / 原法线」的亮度比，按 NormalStrength 混进颜色；
     *   · 再叠一点 Blinn-Phong 高光（金属皮反光感）。
     *   NormalStrength = 0（没有法线贴图的材质）时函数直接返回原颜色，零开销。
     */
    public static String patchFragmentShaderSource(String srcContent, String path) {
        if (!path.contains("rendertype_entity_")) return srcContent;
        final String outMarker = "out vec4 fragColor;";
        final String fogCall = "fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);";
        if (!srcContent.contains(outMarker) || !srcContent.contains(fogCall)) return srcContent;

        final String decls = ""
                + "\nuniform sampler2D NormalSampler;\n"
                + "uniform float NormalStrength;\n"
                + "uniform vec3 Light0_Direction;\n"
                + "uniform vec3 Light1_Direction;\n"
                + "in vec3 hViewPos;\n"
                + "in vec3 hNormalVS;\n"
                + "\n// ---- hANTE normal map support ----\n"
                + "vec3 hPerturbNormal(vec3 N, vec3 viewPos, vec2 uv) {\n"
                + "    vec3 dp1 = dFdx(viewPos);\n"
                + "    vec3 dp2 = dFdy(viewPos);\n"
                + "    vec2 duv1 = dFdx(uv);\n"
                + "    vec2 duv2 = dFdy(uv);\n"
                + "    vec3 t = dp1 * duv2.y - dp2 * duv1.y;\n"
                + "    vec3 b = dp2 * duv1.x - dp1 * duv2.x;\n"
                + "    vec3 T;\n"
                + "    if (dot(t, t) > 1.0e-12) { T = normalize(t); }\n"
                + "    else if (abs(N.y) < 0.9) { T = normalize(cross(N, vec3(0.0, 1.0, 0.0))); }\n"
                + "    else { T = normalize(cross(N, vec3(1.0, 0.0, 0.0))); }\n"
                + "    T = normalize(T - N * dot(N, T));\n"
                + "    vec3 B = normalize(cross(N, T));\n"
                + "    if (dot(b, b) > 1.0e-12 && dot(b, B) < 0.0) { B = -B; }\n"
                + "    vec3 n = texture(NormalSampler, uv).xyz * 2.0 - 1.0;\n"
                + "    return normalize(T * n.x + B * n.y + N * n.z);\n"
                + "}\n"
                + "vec3 hApplyNormal(vec3 color, vec3 N, vec3 viewPos, vec2 uv) {\n"
                + "    if (NormalStrength <= 0.0) return color;\n"
                + "    vec3 Np = hPerturbNormal(N, viewPos, uv);\n"
                + "    vec3 L0 = normalize(Light0_Direction);\n"
                + "    vec3 L1 = normalize(Light1_Direction);\n"
                + "    float oldLight = min(1.0, (max(0.0, dot(L0, N)) + max(0.0, dot(L1, N))) * 0.6 + 0.4);\n"
                + "    float newLight = min(1.0, (max(0.0, dot(L0, Np)) + max(0.0, dot(L1, Np))) * 0.6 + 0.4);\n"
                + "    color *= mix(1.0, newLight / max(oldLight, 0.001), NormalStrength);\n"
                + "    vec3 V = normalize(-viewPos);\n"
                + "    vec3 H = normalize(L0 + V);\n"
                + "    float spec = pow(max(dot(Np, H), 0.0), 24.0);\n"
                + "    color += vec3(spec * NormalStrength * 0.12);\n"
                + "    return color;\n"
                + "}\n";

        String result = srcContent.replace(outMarker, outMarker + decls);
        result = result.replace(fogCall,
                "    color.rgb = hApplyNormal(color.rgb, normalize(hNormalVS), hViewPos, texCoord0);\n    " + fogCall);
        return result;
    }
}
