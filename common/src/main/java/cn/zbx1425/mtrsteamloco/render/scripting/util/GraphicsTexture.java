package cn.zbx1425.mtrsteamloco.render.scripting.util;

import cn.zbx1425.mtrsteamloco.Main;
import cn.zbx1425.mtrsteamloco.mixin.NativeImageAccessor;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.system.MemoryUtil;

import java.awt.*;
import java.awt.image.*;
import java.io.Closeable;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.UUID;
import java.util.concurrent.*;

@SuppressWarnings("unused")
public class GraphicsTexture implements Closeable {
    private static final ScheduledExecutorService executor = Executors.newScheduledThreadPool(2);

    private final DynamicTexture dynamicTexture;
    public final ResourceLocation identifier;

    public final BufferedImage bufferedImage;
    public final Graphics2D graphics;

    public final int width, height;
    private volatile boolean isClosed = false;

    public GraphicsTexture(int width, int height, ResourceLocation path) {
        this.width = width;
        this.height = height;
        dynamicTexture = new DynamicTexture(new NativeImage(width, height, false));
        identifier = path;
        Minecraft.getInstance().execute(() -> {
            if (isClosed) return;
            Minecraft.getInstance().getTextureManager().register(identifier, dynamicTexture);
        });
        bufferedImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        graphics = bufferedImage.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    public GraphicsTexture(int width, int height){
        this(width, height, new ResourceLocation(Main.MOD_ID, String.format("dynamic/graphics/%s", UUID.randomUUID().toString().replace("-", "_"))));
    }

    public static BufferedImage createArgbBufferedImage(BufferedImage src) {
        BufferedImage newImage = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = newImage.createGraphics();
        graphics.drawImage(src, 0, 0, null);
        graphics.dispose();
        return newImage;
    }

    public void upload() {
        upload(bufferedImage);
    }

    public synchronized void upload(BufferedImage image) {
        if (isClosed || dynamicTexture.getPixels() == null) {
            Main.LOGGER.debug("GraphicsTexture already closed");
            return;
        }

        if (image.getType() != BufferedImage.TYPE_INT_ARGB) {
            Main.LOGGER.warn("Image type is not TYPE_INT_ARGB, converting...");
            image = createArgbBufferedImage(image);
        }

        Raster raster = image.getRaster();
        if (raster == null) {
            Main.LOGGER.error("Image raster is null");
            return;
        }

        DataBuffer dataBuffer = raster.getDataBuffer();
        if (!(dataBuffer instanceof DataBufferInt)) {
            Main.LOGGER.error("Image data buffer is not an instance of DataBufferInt");
            return;
        }

        IntBuffer imgData = IntBuffer.wrap(((DataBufferInt) dataBuffer).getData());
        if (imgData == null || imgData.remaining() < width * height) {
            Main.LOGGER.error("Image data buffer is null or insufficient data");
            return;
        }

        NativeImage nativeImage = dynamicTexture.getPixels();
        if (nativeImage == null) {
            Main.LOGGER.error("DynamicTexture pixels are null");
            return;
        }

        long pixelAddr = ((NativeImageAccessor) (Object) nativeImage).getPixels();
        if (pixelAddr == 0) {
            Main.LOGGER.error("Pixel address is 0");
            return;
        }

        ByteBuffer target = MemoryUtil.memByteBuffer(pixelAddr, width * height * 4);
        if (target == null || target.remaining() < width * height * 4) {
            Main.LOGGER.error("Target ByteBuffer is null or insufficient size");
            return;
        }

        for (int i = 0; i < width * height; i++) {
            int pixel = imgData.get();
            target.put((byte) ((pixel >> 16) & 0xFF));
            target.put((byte) ((pixel >> 8) & 0xFF));
            target.put((byte) (pixel & 0xFF));
            target.put((byte) ((pixel >> 24) & 0xFF));
        }

        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(() -> {
                if (isClosed) return;
                try {
                    dynamicTexture.upload();
                } catch (Exception e) {
                    Main.LOGGER.error("Failed to upload texture", e);
                }
            });
        } else {
            try {
                dynamicTexture.upload();
            } catch (Exception e) {
                Main.LOGGER.error("Failed to upload texture", e);
            }
        }
    }

    public boolean isClosed() {
        return isClosed;
    }

    @Override
    public void close() {
        close(10000);
    }

    public synchronized void close(int delay) {
        if (isClosed) {
            Main.LOGGER.debug("GraphicsTexture already closed");
            return;
        }
        isClosed = true;
        graphics.dispose();
        // Closing rejects further uploads immediately, but the texture itself
        // stays available to in-flight renders until the delayed cleanup runs.
        // The cleanup must run unconditionally: isClosed was already set above.
        try {
            executor.schedule(this::queueTextureRelease, Math.max(0, delay), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            Main.LOGGER.warn("GraphicsTexture cleanup executor rejected task, releasing immediately");
            queueTextureRelease();
        }
    }

    private void queueTextureRelease() {
        try {
            Minecraft.getInstance().execute(this::releaseTexture);
        } catch (RuntimeException e) {
            Main.LOGGER.error("Failed to queue GraphicsTexture release", e);
        }
    }

    private void releaseTexture() {
        try {
            // The identifier can be supplied explicitly. Only remove the
            // registration if it is still this instance, then always release
            // our own NativeImage/GL texture even after a texture-manager reload.
            if (Minecraft.getInstance().getTextureManager().getTexture(identifier, null) == dynamicTexture) {
                Minecraft.getInstance().getTextureManager().release(identifier);
            }
        } catch (Exception e) {
            Main.LOGGER.error("Failed to release GraphicsTexture registration", e);
        } finally {
            try {
                dynamicTexture.close();
            } catch (Exception e) {
                Main.LOGGER.error("Failed to free GraphicsTexture data", e);
            }
        }
    }
}
