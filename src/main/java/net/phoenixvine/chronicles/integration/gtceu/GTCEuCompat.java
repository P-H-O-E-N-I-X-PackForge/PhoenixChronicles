package net.phoenixvine.chronicles.integration.gtceu;

import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.LoadingModList;
import net.phoenixvine.chronicles.PhoenixChronicles;

import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import java.nio.file.Files;
import java.nio.file.Path;

public final class GTCEuCompat {

    private GTCEuCompat() {}

    public static final String GTCEU_MOD_ID = "gtceu";

    private static final String BASE = "com/gregtechceu/gtceu/api/";

    private static Integer cachedLine;

    public static int apiLine() {
        Integer c = cachedLine;
        if (c == null) cachedLine = c = detect();
        return c;
    }

    public static boolean isAvailable() {
        return apiLine() != -1;
    }

    public static boolean usesNewApi() {
        return apiLine() == 8;
    }

    public static boolean isUnsupportedPresent() {
        LoadingModList list = LoadingModList.get();
        return list != null && list.getModFileById(GTCEU_MOD_ID) != null && !isAvailable();
    }

    private static int detect() {
        try {
            LoadingModList list = LoadingModList.get();
            if (list == null) return -1;
            var file = list.getModFileById(GTCEU_MOD_ID);
            if (file == null) return -1;
            var jar = file.getFile();

            Path marker = jar.findResource("com", "gregtechceu", "gtceu", "api", "multiblock",
                    "MultiblockWorldSavedData.class");
            int line = marker != null && Files.exists(marker) ? 8 : 7;

            Path multiblock = jar.findResource("com", "gregtechceu", "gtceu", "api", "machine", "multiblock",
                    "MultiblockControllerMachine.class");
            Path recipeLogic = line == 8 ?
                    jar.findResource("com", "gregtechceu", "gtceu", "api", "machine", "trait", "recipe",
                            "RecipeLogic.class") :
                    jar.findResource("com", "gregtechceu", "gtceu", "api", "machine", "trait", "RecipeLogic.class");

            if (!declares(multiblock, "onStructureFormed", "()V", null)) return -1;
            if (!declares(recipeLogic, "onRecipeFinish", "()V", "lastRecipe")) return -1;
            return line;
        } catch (Throwable t) {

            return -1;
        }
    }

    private static boolean declares(Path classFile, String method, String desc, String field) throws Exception {
        if (classFile == null || !Files.exists(classFile)) return false;
        ClassNode node = new ClassNode();
        new ClassReader(Files.readAllBytes(classFile)).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG);
        boolean hasMethod = node.methods.stream().anyMatch(m -> m.name.equals(method) && m.desc.equals(desc));
        boolean hasField = field == null || node.fields.stream().anyMatch(f -> f.name.equals(field));
        return hasMethod && hasField;
    }

    public static void init(@NotNull IEventBus modEventBus) {
        String name = "net.phoenixvine.chronicles.integration.gtceu." + (usesNewApi() ? "GtmBootstrap8" :
                "GtmBootstrap7");
        try {
            ((GtmBootstrap) Class.forName(name).getDeclaredConstructor().newInstance()).init(modEventBus);
        } catch (ReflectiveOperationException | LinkageError e) {
            PhoenixChronicles.LOGGER.error("Could not start the GregTech integration ({}); GregTech features of " +
                    "Chronicles are disabled.", name, e);
        }
    }
}
