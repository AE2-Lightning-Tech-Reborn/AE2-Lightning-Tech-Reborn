package com.moakiee.ae2lt.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.JarURLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.StyleManager;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Unit;
import net.minecraftforge.fml.loading.EarlyLoadingException;
import net.minecraftforge.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AE2GuiPaletteTest {
    private static final Path LT = Path.of("src/main/resources");
    private static final int SUCCESS = 0xFF228822;

    @BeforeAll
    static void bootstrap() {
        if (LoadingModList.get() == null) {
            LoadingModList.of(List.of(), List.of(), new EarlyLoadingException("test", null, List.of()));
        }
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

        try (var resources = new ReloadableResourceManager(PackType.CLIENT_RESOURCES)) {
            StyleManager.initialize(resources);
            reload(resources, pack);
            assertEquals(0xFFEDF2FF, AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR));
            assertEquals(0xFFEDF2FF, AE2GuiPalette.accent(AE2GuiPalette.common(), SUCCESS));
            assertEquals(0xFF9DC5F1, AE2GuiPalette.color(PaletteColor.TEXTFIELD_PLACEHOLDER));
            assertEquals(0x683274A6, AE2GuiPalette.color(PaletteColor.SELECTION_COLOR));

            try (var files = Files.walk(LT.resolve("assets/ae2/screens"))) {
                for (var file : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                    // These documents are fragments included by parent screen styles.
                    if (file.endsWith("tianshu_work_pages.json")
                            || file.endsWith("legacy_player_inventory.json")) continue;
                    String path = "/" + LT.resolve("assets/ae2").relativize(file).toString().replace('\\', '/');
                    var style = StyleManager.loadStyleDoc(path);
                    assertEquals(0xFFEDF2FF, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), path);
                    assertEquals(0xFFB2BFD8, style.getColor(PaletteColor.MUTED_TEXT_COLOR).toARGB(), path);
                    assertEquals(0xFFFF8171, style.getColor(PaletteColor.ERROR).toARGB(), path);
                }
            }

            Files.delete(palette);
            reload(resources, pack);
            assertEquals(0xFF404040, AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR));
            assertEquals(SUCCESS, AE2GuiPalette.accent(AE2GuiPalette.common(), SUCCESS));
        } finally {
            StyleManager.initialize(ResourceManager.Empty.INSTANCE);
        }
    }

    private static void reload(ReloadableResourceManager resources, Path pack) throws Exception {
        var packs = new ArrayList<PackResources>();
        packs.add(jarPack("ae2", "common/common.json"));
        addOptionalJarPack(packs, "ae2wtlib", "wtlib/universal_terminal_with_viewcells.json");
        addOptionalJarPack(packs, "ae2wtlib_api", "wtlib/universal_terminal.json");
        packs.add(new PathPackResources("ae2lt", LT, false));
        packs.add(new PathPackResources("dark", pack, false));
        resources.createReload(Runnable::run, Runnable::run, CompletableFuture.completedFuture(Unit.INSTANCE), packs)
                .done().join();
    }

    private static void addOptionalJarPack(List<PackResources> packs, String mod, String screen) throws Exception {
        var url = AE2GuiPaletteTest.class.getResource("/assets/ae2/screens/" + screen);
        if (url != null) {
            packs.add(jarPack(mod, screen));
        }
    }

    private static PackResources jarPack(String mod, String screen) throws Exception {
        var url = AE2GuiPaletteTest.class.getResource("/assets/ae2/screens/" + screen);
        var jar = (JarURLConnection) url.openConnection();
        return new FilePackResources(mod, Path.of(jar.getJarFileURL().toURI()).toFile(), false);
    }
}
