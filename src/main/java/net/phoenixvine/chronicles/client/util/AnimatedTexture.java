package net.phoenixvine.chronicles.client.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class AnimatedTexture {

    private static final String CUSTOM_PREFIX = "textures/custom/";
    private static final long MS_PER_TICK = 50L;

    private record Layout(int texW, int texH, int frameW, int frameH, int[] frameIndex, int[] frameTicks,
                          int totalTicks) {}

    private static final Layout NOT_ANIMATED = new Layout(0, 0, 0, 0, new int[0], new int[0], 0);
    private static final Map<ResourceLocation, Layout> LAYOUTS = new HashMap<>();

    private static final Map<ResourceLocation, ResourceLocation> SHEETS = new HashMap<>();
    private static final Map<ResourceLocation, Boolean> SELF_ANIMATED = new HashMap<>();

    private AnimatedTexture() {}

    public static void blit(@NotNull GuiGraphics g, @NotNull ResourceLocation tex, int x, int y, int w, int h) {
        Layout layout = LAYOUTS.computeIfAbsent(tex, AnimatedTexture::loadLayout);
        if (layout == NOT_ANIMATED) {
            g.blit(tex, x, y, 0, 0, w, h, w, h);
            return;
        }

        if (SELF_ANIMATED.computeIfAbsent(tex, t -> holdsSingleFrame(t, layout))) {
            tex = SHEETS.computeIfAbsent(tex, AnimatedTexture::registerSheetCopy);
        }

        int frame = currentFrame(layout);
        int cols = Math.max(1, layout.texW() / layout.frameW());
        float u0 = (float) ((frame % cols) * layout.frameW()) / layout.texW();
        float v0 = (float) ((frame / cols) * layout.frameH()) / layout.texH();
        float u1 = u0 + (float) layout.frameW() / layout.texW();
        float v1 = v0 + (float) layout.frameH() / layout.texH();
        drawQuad(g, tex, x, y, w, h, u0, v0, u1, v1);
    }

    private static void drawQuad(GuiGraphics g, ResourceLocation tex, int x, int y, int w, int h, float u0, float v0,
                                 float u1, float v1) {
        Matrix4f pose = g.pose().last().pose();
        RenderSystem.setShaderTexture(0, tex);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.enableBlend();
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.vertex(pose, x, y, 0).uv(u0, v0).endVertex();
        buffer.vertex(pose, x, y + h, 0).uv(u0, v1).endVertex();
        buffer.vertex(pose, x + w, y + h, 0).uv(u1, v1).endVertex();
        buffer.vertex(pose, x + w, y, 0).uv(u1, v0).endVertex();
        BufferUploader.drawWithShader(buffer.end());
    }

    static void registerSheet(@NotNull ResourceLocation tex, int texW, int texH, int frameW, int frameH, int[] ticks) {
        int[] index = new int[ticks.length];
        int total = 0;
        for (int i = 0; i < ticks.length; i++) {
            index[i] = i;
            total += ticks[i];
        }
        LAYOUTS.put(tex, ticks.length < 2 ? NOT_ANIMATED : new Layout(texW, texH, frameW, frameH, index, ticks, total));
    }

    private static ResourceLocation registerSheetCopy(ResourceLocation tex) {
        ResourceLocation copy = ResourceLocation.fromNamespaceAndPath("phoenix_chronicles",
                "animated_sheet/" + tex.getNamespace() + "/" + tex.getPath().toLowerCase(java.util.Locale.ROOT));
        try (InputStream is = Minecraft.getInstance().getResourceManager().getResource(tex).orElseThrow().open()) {
            Minecraft.getInstance().getTextureManager().register(copy, new DynamicTexture(NativeImage.read(is)));
        } catch (Exception e) {
            return tex;
        }
        return copy;
    }

    private static boolean holdsSingleFrame(ResourceLocation tex, Layout layout) {
        RenderSystem.bindTexture(Minecraft.getInstance().getTextureManager().getTexture(tex).getId());
        int glH = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        return glH > 0 && glH < layout.texH();
    }

    public static void invalidate(@NotNull ResourceLocation tex) {
        LAYOUTS.remove(tex);
        SELF_ANIMATED.remove(tex);
        releaseSheet(SHEETS.remove(tex));
    }

    public static void invalidateAll() {
        LAYOUTS.clear();
        SELF_ANIMATED.clear();
        SHEETS.values().forEach(AnimatedTexture::releaseSheet);
        SHEETS.clear();
    }

    private static void releaseSheet(@Nullable ResourceLocation sheet) {
        if (sheet != null) Minecraft.getInstance().getTextureManager().release(sheet);
    }

    private static int currentFrame(Layout layout) {
        long tick = (System.currentTimeMillis() / MS_PER_TICK) % layout.totalTicks();
        for (int i = 0; i < layout.frameIndex().length; i++) {
            tick -= layout.frameTicks()[i];
            if (tick < 0) return layout.frameIndex()[i];
        }
        return layout.frameIndex()[layout.frameIndex().length - 1];
    }

    private static Layout loadLayout(ResourceLocation tex) {
        try {
            JsonObject animation = readAnimationSection(tex);
            if (animation == null) return NOT_ANIMATED;

            int[] size = readTextureSize(tex);
            if (size == null) return NOT_ANIMATED;
            int texW = size[0], texH = size[1];

            int declaredW = animation.has("width") ? animation.get("width").getAsInt() : -1;
            int declaredH = animation.has("height") ? animation.get("height").getAsInt() : -1;
            int frameW, frameH;
            if (declaredH != -1) {
                frameW = declaredW != -1 ? declaredW : texW;
                frameH = declaredH;
            } else if (declaredW != -1) {
                frameW = declaredW;
                frameH = texH;
            } else {
                frameW = frameH = Math.min(texW, texH);
            }
            if (frameW <= 0 || frameH <= 0 || texW < frameW || texH < frameH) return NOT_ANIMATED;

            int defaultTime = animation.has("frametime") ? Math.max(1, animation.get("frametime").getAsInt()) : 1;
            int frameCount = (texW / frameW) * (texH / frameH);

            List<int[]> frames = new ArrayList<>();
            if (animation.has("frames") && animation.get("frames").isJsonArray()) {
                JsonArray listed = animation.getAsJsonArray("frames");
                for (JsonElement element : listed) {
                    if (element.isJsonObject()) {
                        JsonObject entry = element.getAsJsonObject();
                        int index = entry.get("index").getAsInt();
                        int time = entry.has("time") ? Math.max(1, entry.get("time").getAsInt()) : defaultTime;
                        if (index >= 0 && index < frameCount) frames.add(new int[] { index, time });
                    } else {
                        int index = element.getAsInt();
                        if (index >= 0 && index < frameCount) frames.add(new int[] { index, defaultTime });
                    }
                }
            } else {
                for (int i = 0; i < frameCount; i++) frames.add(new int[] { i, defaultTime });
            }
            if (frames.size() < 2) return NOT_ANIMATED;

            int[] frameIndex = new int[frames.size()];
            int[] frameTicks = new int[frames.size()];
            int total = 0;
            for (int i = 0; i < frames.size(); i++) {
                frameIndex[i] = frames.get(i)[0];
                frameTicks[i] = frames.get(i)[1];
                total += frameTicks[i];
            }
            return new Layout(texW, texH, frameW, frameH, frameIndex, frameTicks, total);
        } catch (Exception e) {
            return NOT_ANIMATED;
        }
    }

    private static @Nullable JsonObject readAnimationSection(ResourceLocation tex) throws Exception {
        try (InputStream is = openMcmeta(tex)) {
            if (is == null) return null;
            JsonElement root = JsonParser.parseReader(new BufferedReader(
                    new InputStreamReader(is, StandardCharsets.UTF_8)));
            if (!root.isJsonObject() || !root.getAsJsonObject().has("animation")) return null;
            JsonElement animation = root.getAsJsonObject().get("animation");
            return animation.isJsonObject() ? animation.getAsJsonObject() : new JsonObject();
        }
    }

    private static @Nullable InputStream openMcmeta(ResourceLocation tex) throws Exception {
        Path customFile = customFile(tex, ".mcmeta");
        if (customFile != null) return Files.exists(customFile) ? Files.newInputStream(customFile) : null;

        ResourceLocation meta = new ResourceLocation(tex.getNamespace(), tex.getPath() + ".mcmeta");
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(meta);
        return resource.isPresent() ? resource.get().open() : null;
    }

    private static @Nullable int[] readTextureSize(ResourceLocation tex) throws Exception {
        Path customFile = customFile(tex, "");
        if (customFile != null) {
            if (!Files.exists(customFile)) return null;
            try (InputStream is = Files.newInputStream(customFile); NativeImage image = NativeImage.read(is)) {
                return new int[] { image.getWidth(), image.getHeight() };
            }
        }

        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(tex);
        if (resource.isEmpty()) return null;
        try (InputStream is = resource.get().open(); NativeImage image = NativeImage.read(is)) {
            return new int[] { image.getWidth(), image.getHeight() };
        }
    }

    private static @Nullable Path customFile(ResourceLocation tex, String suffix) {
        if (!"phoenix_chronicles".equals(tex.getNamespace()) || !tex.getPath().startsWith(CUSTOM_PREFIX)) return null;
        String rel = tex.getPath().substring(CUSTOM_PREFIX.length());
        return Minecraft.getInstance().gameDirectory.toPath()
                .resolve("config").resolve("phoenix_chronicles").resolve("textures").resolve(rel + suffix);
    }
}
