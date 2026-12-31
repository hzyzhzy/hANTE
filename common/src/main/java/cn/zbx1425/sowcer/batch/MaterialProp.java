package cn.zbx1425.sowcer.batch;

import cn.zbx1425.sowcer.shader.BlazeRenderType;
import cn.zbx1425.sowcer.vertex.VertAttrState;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL33;
import cn.zbx1425.sowcer.math.Matrix4f;
import cn.zbx1425.sowcer.vertex.VertAttrState;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;

public class MaterialProp {
    /** 日志去重：同一张法线贴图只报一次，方便确认资源包被识别。 */
    private static final Set<String> NORMAL_LOGGED = new HashSet<>();

    public String shaderName;

    public ResourceLocation texture;
    /**
     * ★ 法线贴图（切线空间，RGB 直接编码法线 xyz）。
     * 由 {@link #resolveNormalTexture()} 按 labPBR 约定（同路径加 `_n`）解析出来，
     * 渲染时绑定到着色器的 NormalSampler；为 null 表示这张材质没有法线贴图。
     */
    public ResourceLocation normalTexture;

    public VertAttrState attrState = new VertAttrState();

    public boolean translucent = false;

    public boolean writeDepthBuf = true;

    public boolean cutoutHack = false;

    public int sheetElementsU = 0;

    public int sheetElementsV = 0;

    public MaterialProp() {
    }
    public MaterialProp(String shaderName) {
        this.shaderName = shaderName;
    }

    public MaterialProp(DataInputStream dis) throws IOException {
        int len = dis.readInt();
        String content = new String(dis.readNBytes(len), StandardCharsets.UTF_8);
        JsonObject mtlObj = (JsonObject)new JsonParser().parse(content);
        this.shaderName = mtlObj.get("shaderName").getAsString();
        this.texture = mtlObj.get("texture").isJsonNull() ? null : new ResourceLocation(mtlObj.get("texture").getAsString());
        this.attrState.color = mtlObj.get("color").isJsonNull() ? null : mtlObj.get("color").getAsInt();
        this.attrState.lightmapUV = mtlObj.get("lightmapUV").isJsonNull() ? null : mtlObj.get("lightmapUV").getAsInt();
        this.translucent = mtlObj.has("translucent") && mtlObj.get("translucent").getAsBoolean();
        this.writeDepthBuf = mtlObj.has("writeDepthBuf") && mtlObj.get("writeDepthBuf").getAsBoolean();
        boolean isBillboard = mtlObj.has("billboard") && mtlObj.get("billboard").getAsBoolean();
        attrState.setMatixProcess(VertAttrState.BILLBOARD);
        this.cutoutHack = mtlObj.has("cutoutHack") && mtlObj.get("cutoutHack").getAsBoolean();
    }

    public static final ResourceLocation WHITE_TEXTURE_LOCATION = new ResourceLocation("minecraft:textures/misc/white.png");

    public void setupCompositeState() {
#if MC_VERSION <= "11903"
        RenderSystem.enableTexture();
#endif
        if (texture != null) {
            RenderSystem.setShaderTexture(0, texture);
        } else {
            RenderSystem.setShaderTexture(0, WHITE_TEXTURE_LOCATION);
        }

        if (translucent || cutoutHack) {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        } else {
            RenderSystem.disableBlend();
        }
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL33.GL_LEQUAL);
        RenderSystem.enableCull();
        Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
        Minecraft.getInstance().gameRenderer.overlayTexture().setupOverlayColor();
        RenderSystem.depthMask(writeDepthBuf);
    }

    public RenderType getBlazeRenderType() {
        RenderType result;
        ResourceLocation textureToUse = texture == null ? WHITE_TEXTURE_LOCATION : texture;
        switch (shaderName) {
            case "rendertype_entity_cutout":
                result = BlazeRenderType.entityCutout(textureToUse);
                break;
            case "rendertype_entity_translucent_cull":
                result = BlazeRenderType.entityTranslucentCull(textureToUse);
                break;
            case "rendertype_beacon_beam":
                result = BlazeRenderType.beaconBeam(textureToUse, translucent);
                break;
            default:
                result = BlazeRenderType.entityCutout(textureToUse);
                break;
        }
        return result;
    }

    public MaterialProp copy() {
        MaterialProp result = new MaterialProp();
        result.copyFrom(this);
        return result;
    }

    public void copyFrom(MaterialProp other) {
        this.shaderName = other.shaderName;
        this.texture = other.texture;
        this.normalTexture = other.normalTexture;
        this.attrState = other.attrState.copy();
        this.translucent = other.translucent;
        this.writeDepthBuf = other.writeDepthBuf;
        this.sheetElementsU = other.sheetElementsU;
        this.sheetElementsV = other.sheetElementsV;
    }

    /**
     * ★ 解析法线贴图：与漫反射贴图同路径，文件名后加 `_n`（如 `car.png` → `car_n.png`）。
     * 资源包不提供时正常退回（normalTexture 保持 null，着色器 NormalStrength = 0）。
     * 在入批之前调用（VertArrays.createAll / replaceTexture 之后），因为 normalTexture
     * 参与 equals/hashCode，不能留到渲染阶段再改。
     */
    public void resolveNormalTexture() {
        normalTexture = null;
        if (texture == null) return;
        final String path = texture.getPath();
        if (!path.endsWith(".png")) return;
        final ResourceLocation candidate = new ResourceLocation(texture.getNamespace(),
                path.substring(0, path.length() - 4) + "_n.png");
        try {
            if (Minecraft.getInstance().getResourceManager().getResource(candidate).isPresent()) {
                normalTexture = candidate;
                if (NORMAL_LOGGED.add(candidate.toString())) {
                    cn.zbx1425.mtrsteamloco.Main.LOGGER.info("[hANTE-Normal] 材质 {} 启用法线贴图 {}",
                            texture, candidate);
                }
            }
        } catch (Exception ignored) {
        }
    }

    public void serializeTo(DataOutputStream dos) throws IOException {
        JsonObject mtlObj = new JsonObject();
        mtlObj.addProperty("version", 2);
        mtlObj.addProperty("shaderName", shaderName);
        if (texture == null) {
            mtlObj.add("texture", new JsonNull());
        } else {
            mtlObj.addProperty("texture", texture.toString());
        }
        if (this.attrState.color == null) {
            mtlObj.add("color", new JsonNull());
        } else {
            mtlObj.addProperty("color", this.attrState.color);
        }
        if (this.attrState.lightmapUV == null) {
            mtlObj.add("lightmapUV", new JsonNull());
        } else {
            mtlObj.addProperty("lightmapUV", this.attrState.lightmapUV);
        }
        mtlObj.addProperty("translucent", this.translucent);
        mtlObj.addProperty("writeDepthBuf", this.writeDepthBuf);
        mtlObj.addProperty("billboard", this.attrState.useMatixProcess());
        mtlObj.addProperty("cutoutHack", this.cutoutHack);
        String content = mtlObj.toString();
        byte[] contentBytes = content.getBytes(StandardCharsets.UTF_8);
        dos.writeInt(contentBytes.length);
        dos.write(contentBytes);
    }

    public boolean useMatixProcess() {
        return attrState.useMatixProcess();
    }

    public void setMatixProcess(Function<Matrix4f, Matrix4f> matrixProces) {
        attrState.setMatixProcess(matrixProces);
    }

    @Override
    public String toString() {
        return String.format("{%s: %s%s}",
                texture == null ? "null" : texture.toString(), translucent ? " T-" : "", shaderName);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        MaterialProp that = (MaterialProp) o;
        return translucent == that.translucent && writeDepthBuf == that.writeDepthBuf
                && cutoutHack == that.cutoutHack
                && sheetElementsU == that.sheetElementsU && sheetElementsV == that.sheetElementsV
                && Objects.equals(shaderName, that.shaderName) && Objects.equals(texture, that.texture)
                && Objects.equals(normalTexture, that.normalTexture)
                && Objects.equals(attrState, that.attrState);
    }

    @Override
    public int hashCode() {
        return Objects.hash(shaderName, texture, normalTexture, attrState, translucent, writeDepthBuf,
                cutoutHack, sheetElementsU, sheetElementsV);
    }
}
