package net.phoenixvine.chronicles.integration.gtceu;

import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforgespi.language.IModInfo;

import org.apache.maven.artifact.versioning.ArtifactVersion;

public final class GTCEuCompat {

    private GTCEuCompat() {}

    public static final String GTCEU_MOD_ID = "gtceu";

    public static final int MIN_MAJOR = 8;

    private static Boolean cached;

    public static boolean isAvailable() {
        Boolean c = cached;
        if (c == null) cached = c = detect();
        return c;
    }

    public static boolean isUnsupportedPresent() {
        LoadingModList list = LoadingModList.get();
        return list != null && list.getModFileById(GTCEU_MOD_ID) != null && !isAvailable();
    }

    private static boolean detect() {
        try {
            LoadingModList list = LoadingModList.get();
            if (list == null || list.getModFileById(GTCEU_MOD_ID) == null) return false;
            for (IModInfo mod : list.getModFileById(GTCEU_MOD_ID).getMods()) {
                if (!GTCEU_MOD_ID.equals(mod.getModId())) continue;
                ArtifactVersion v = mod.getVersion();
                return v != null && v.getMajorVersion() >= MIN_MAJOR;
            }
        } catch (Throwable ignored) {

        }
        return false;
    }
}
