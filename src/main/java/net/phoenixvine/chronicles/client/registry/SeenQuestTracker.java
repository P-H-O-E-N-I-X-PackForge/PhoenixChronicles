package net.phoenixvine.chronicles.client.registry;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.LevelResource;
import net.phoenixvine.chronicles.PhoenixChronicles;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.Set;

public final class SeenQuestTracker {

    private static final Set<ResourceLocation> seen = new HashSet<>();
    private static String loadedKey = null;

    private SeenQuestTracker() {}

    public static void markSeen(ResourceLocation questId) {
        String key = currentKey();
        sync(key);
        if (!seen.add(questId) || key == null) return;
        try {
            Path file = fileFor(key);
            Files.createDirectories(file.getParent());
            Files.writeString(file, questId + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            PhoenixChronicles.LOGGER.warn("[Chronicles] Could not save seen quests", e);
        }
    }

    public static boolean isSeen(ResourceLocation questId) {
        sync(currentKey());
        return seen.contains(questId);
    }

    public static void clear() {
        seen.clear();
        loadedKey = null;
    }

    private static void sync(@Nullable String key) {
        if (java.util.Objects.equals(key, loadedKey)) return;
        seen.clear();
        loadedKey = key;
        if (key == null) return;
        Path file = fileFor(key);
        if (!Files.isRegularFile(file)) return;
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                ResourceLocation id = ResourceLocation.tryParse(line.trim());
                if (id != null) seen.add(id);
            }
        } catch (IOException e) {
            PhoenixChronicles.LOGGER.warn("[Chronicles] Could not read seen quests", e);
        }
    }

    private static @Nullable String currentKey() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() != null) {
            Path root = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).normalize();
            Path name = root.getFileName();
            return name == null ? null : "sp_" + name;
        }
        if (mc.getCurrentServer() != null) return "mp_" + mc.getCurrentServer().ip;
        return null;
    }

    private static Path fileFor(String key) {
        String safe = key.replaceAll("[^a-zA-Z0-9._-]", "_");
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("phoenix_chronicles")
                .resolve("seen_quests").resolve(safe + ".txt");
    }
}
