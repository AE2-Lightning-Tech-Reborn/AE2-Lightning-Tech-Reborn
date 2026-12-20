package com.moakiee.ae2lt.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.JarURLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.StyleManager;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Unit;
import net.minecraft.world.flag.FeatureFlagSet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AE2GuiPaletteTest {
    private static final Path LT = Path.of("src/main/resources");
    private static final int SUCCESS = 0xFF228822;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void allScreenStylesFollowTheActiveAe2PaletteAcrossReloads(@TempDir Path pack) throws Exception {
        var palette = pack.resolve("assets/ae2/screens/common/palette.json");
        Files.createDirectories(palette.getParent());
        Files.writeString(palette, """
                {
                  "palette": {
                    "DEFAULT_TEXT_COLOR": "#edf2ff",
                    "MUTED_TEXT_COLOR": "#b2bfd8",
                    "SELECTION_COLOR": "#683274a6",
                    "TEXTFIELD_PLACEHOLDER": "#9dc5f1",
                    "TEXTFIELD_SELECTION": "#384751",
                    "TEXTFIELD_ERROR": "#ff5555",
                    "TEXTFIELD_TEXT": "#fceccd",
                    "ERROR": "#ff8171"
                  }
                }
                """);

        var reloadListener = StyleManager.getReloadListener();
        try (var resources = new ReloadableResourceManager(PackType.CLIENT_RESOURCES)) {
            resources.registerReloadListener(reloadListener);
            reload(resources, pack);
            assertEquals(0xFFEDF2FF, AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR));
            assertEquals(0xFFEDF2FF, AE2GuiPalette.accent(AE2GuiPalette.common(), SUCCESS));
            assertEquals(0xFF9DC5F1, AE2GuiPalette.color(PaletteColor.TEXTFIELD_PLACEHOLDER));
            assertEquals(0x683274A6, AE2GuiPalette.color(PaletteColor.SELECTION_COLOR));

            try (var files = Files.walk(LT.resolve("assets/ae2/screens"))) {
                for (var file : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                    // This document contributes slots and widgets to a parent terminal.
                    if (file.endsWith("tianshu_work_pages.json")) continue;
                    String path = "/" + LT.resolve("assets/ae2").relativize(file).toString().replace('\\', '/');
                    var style = StyleManager.loadStyleDoc(path);
                    assertEquals(0xFFEDF2FF, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), path);
                    assertEquals(0xFFB2BFD8, style.getColor(PaletteColor.MUTED_TEXT_COLOR).toARGB(), path);
                    assertEquals(0xFFFF8171, style.getColor(PaletteColor.ERROR).toARGB(), path);
                }
            }

            Files.delete(palette);
            reload(resources, pack);
            assertEquals(0xFF413F54, AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR));
            assertEquals(SUCCESS, AE2GuiPalette.accent(AE2GuiPalette.common(), SUCCESS));
        } finally {
            reloadListener.onResourceManagerReload(ResourceManager.Empty.INSTANCE);
        }
    }

    private static void reload(ReloadableResourceManager resources, Path pack) throws Exception {
        resources.createReload(Runnable::run, Runnable::run, CompletableFuture.completedFuture(Unit.INSTANCE), List.of(
                jarPack("ae2", "common/common.json"),
                jarPack("ae2wtlib_api", "wtlib/universal_terminal.json"),
                jarPack("ae2wtlib", "wtlib/wireless_crafting_terminal.json"),
                new PathPackResources(location("ae2lt"), LT),
                new PathPackResources(location("dark"), pack))).done().join();
    }

    private static PackResources jarPack(String mod, String screen) throws Exception {
        var resourcePath = "assets/ae2/screens/" + screen;
        var url = AE2GuiPaletteTest.class.getClassLoader().getResource(resourcePath);
        if (url == null) {
            throw new IllegalStateException("Missing classpath resource: " + resourcePath);
        }
        var connection = url.openConnection();
        if (connection instanceof JarURLConnection jar) {
            var metadata = new Pack.Metadata(Component.empty(), PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), List.of());
            return new FilePackResources.FileResourcesSupplier(Path.of(jar.getJarFileURL().toURI()))
                    .openResources(location(mod), metadata)
                    .findFirst()
                    .orElseThrow();
        }
        var resourceFile = Path.of(url.toURI());
        var root = resourceFile;
        for (int i = 0; i < resourcePath.split("/").length; i++) {
            root = root.getParent();
        }
        return new PathPackResources(location(mod), root);
    }

    private static PackLocationInfo location(String id) {
        return new PackLocationInfo(id, Component.literal(id), PackSource.DEFAULT, Optional.empty());
    }
}
