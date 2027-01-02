package com.moakiee.ae2lt.tiangong;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;

import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Preset;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

/**
 * Pure JUnit coverage for ToolSettings cross-version degradation, PhaseExchange
 * conflict resolution (overwrite / rename / omit for phases and groups),
 * PhaseOrders remaining math, and Mixin compatibility contracts on 1.20.1 Forge.
 */
final class TiangongPhaseLogicTest {

    @Test
    void tiangongModelUsesForgeFormOrdinalsAndEmissiveFaces() throws Exception {
        var model = com.google.gson.JsonParser.parseString(Files.readString(
                Path.of("src/main/resources/assets/ae2lt/models/item/tiangong.json"))).getAsJsonObject();
        var overrides = model.getAsJsonArray("overrides");
        assertEquals(Form.values().length - 1, overrides.size());
        Map.of(Form.TRIDENT, "ae2lt:item/tiangong_trident",
                Form.RAILGUN, "ae2lt:item/electromagnetic_railgun",
                Form.WRENCH, "ae2:item/certus_quartz_wrench").forEach((form, expected) -> {
            var override = overrides.get(form.ordinal() - 1).getAsJsonObject();
            assertEquals(form.ordinal() / 16f, override.getAsJsonObject("predicate").get("ae2lt:form").getAsFloat());
            assertEquals(expected, override.get("model").getAsString());
        });
        int lights = 0;
        for (var element : model.getAsJsonArray("elements")) {
            for (var face : element.getAsJsonObject().getAsJsonObject("faces").entrySet()) {
                var data = face.getValue().getAsJsonObject();
                var key = data.get("texture").getAsString().substring(1);
                if (!model.getAsJsonObject("textures").get(key).getAsString().startsWith("ae2lt:item/tiangong/light_")) continue;
                var light = data.getAsJsonObject("forge_data");
                assertNotNull(light);
                assertEquals(15, light.get("block_light").getAsInt());
                assertEquals(15, light.get("sky_light").getAsInt());
                lights++;
            }
        }
        assertTrue(lights > 0);
    }

    @Test
    void mythicOnlyTooltipFollowsPhaseBinding() {
        var mythic = new PhaseTooltip.MythicSummary(false, 80, 4, List.of(Component.literal("Gem")), List.of());
        for (boolean bound : new boolean[] { false, true }) {
            var info = new PhaseTooltip.Snapshot(bound, "", "", false, false, false, List.of(), List.of(), List.of(), List.of(), mythic);
            assertTrue(info.hasDetails());
            assertEquals(bound, info.hasShared());
            assertEquals(!bound, info.hasOwned());
        }
    }

    @Test
    void directShortcutsSwapOnlyTheChosenSlotsAndSurviveReload() {
        var profile = new PhaseProfile();
        var initial = List.copyOf(profile.wheel);
        assertTrue(profile.assignShortcut("p:Mine", 2));
        assertEquals("p:Mine", profile.wheel.get(2));
        assertEquals(initial.get(2), profile.wheel.get(profile.wheel.size() - 1));
        assertTrue(profile.assignShortcut("f:wrench", 2));
        assertEquals("p:Mine", profile.wheel.get(initial.indexOf("f:wrench")));
        assertTrue(profile.assignShortcut("f:wrench", 0));
        assertEquals(initial.get(0), profile.wheel.get(2));
        assertEquals(initial.get(1), profile.wheel.get(1));
        assertFalse(profile.assignShortcut("p:Mine", -1));
        assertFalse(profile.assignShortcut("p:Mine", 8));
        assertEquals(profile.wheel.size(), profile.wheel.stream().distinct().count());
        var encoded = PhaseProfile.CODEC.encodeStart(JsonOps.INSTANCE, profile).result().orElseThrow();
        assertEquals(profile.wheel, PhaseProfile.CODEC.parse(JsonOps.INSTANCE, encoded).result().orElseThrow().wheel);
        profile.wheel.clear();
        assertFalse(profile.assignShortcut("f:axe", 1));
        assertTrue(profile.assignShortcut("f:axe", 0));
        assertFalse(profile.assignShortcut("f:axe", 1));
    }

    @Test
    void savedPhaseCanPreserveOrRestoreTheCurrentToolFormAndLegacyDataIncludesIt() {
        var profile = new PhaseProfile();
        var saved = new Setup(ToolSettings.DEFAULT.withForm(Form.PICK), Map.of("module", 2), Map.of(),
                RailgunSettings.DEFAULT);
        var current = ToolSettings.DEFAULT.withForm(Form.SWORD);
        var preserveForm = new Preset("Mine", Gear.TOOL, Map.of(Gear.TOOL, saved), false);
        var preserved = preserveForm.resolvedTargets(current.form()).get(Gear.TOOL);
        assertEquals(Form.SWORD, preserved.tool().form());
        assertEquals(saved.modules(), preserved.modules());

        var includeForm = new Preset("Pick", Gear.TOOL, Map.of(Gear.TOOL, saved), true);
        assertEquals(Form.PICK, includeForm.resolvedTargets(Form.SWORD).get(Gear.TOOL).tool().form());

        var encoded = PhaseProfile.PRESET.encodeStart(JsonOps.INSTANCE, preserveForm).result().orElseThrow();
        assertFalse(PhaseProfile.PRESET.parse(JsonOps.INSTANCE, encoded).result().orElseThrow().includeForm());
        var legacy = encoded.getAsJsonObject().deepCopy();
        legacy.remove("include_form");
        assertTrue(PhaseProfile.PRESET.parse(JsonOps.INSTANCE, legacy).result().orElseThrow().includeForm());

        profile.saveForm = false;
        var stored = PhaseProfile.CODEC.encodeStart(JsonOps.INSTANCE, profile).result().orElseThrow();
        assertFalse(PhaseProfile.CODEC.parse(JsonOps.INSTANCE, stored).result().orElseThrow().saveForm);
    }

    @Test
    void toolSettingsDegradesUnknownCrossVersionFormAndPreservesId() {
        var json = com.google.gson.JsonParser.parseString("""
                {
                  "form": "spear",
                  "mining": ["pick", "spear", "axe"],
                  "use": ["axe", "spear", "hoe"],
                  "a": 2,
                  "b": 4,
                  "enabled": ["minecraft:fortune"],
                  "minimum": {"minecraft:fortune": 3}
                }
                """);
        var parsed = ToolSettings.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow();
        assertEquals(Form.AUTO, parsed.form());
        assertTrue(parsed.hasUnsupportedForm());
        assertEquals("spear", parsed.unsupportedForm());
        assertEquals("spear", parsed.serializedForm());
        assertEquals(List.of(Form.PICK, Form.AXE), parsed.mining());
        assertEquals(List.of(Form.AXE, Form.HOE), parsed.use());

        // Switching to a known form clears unsupportedForm.
        var switched = parsed.withForm(Form.SWORD);
        assertFalse(switched.hasUnsupportedForm());
        assertEquals(Form.SWORD, switched.form());
        assertEquals("sword", switched.serializedForm());

        // Round-trip keeps "spear" serialized.
        var encoded = ToolSettings.CODEC.encodeStart(JsonOps.INSTANCE, parsed).result().orElseThrow();
        var redecoded = ToolSettings.CODEC.parse(JsonOps.INSTANCE, encoded).result().orElseThrow();
        assertEquals(parsed, redecoded);
    }

    @Test
    void phaseExchangeSupportsCrossVersionMaceAndSpearAndFiltersUnknownWheelForm() {
        String payload = PhaseExchange.PREFIX + """
                {
                  "phases": [
                    {
                      "name": "MaceBuild",
                      "icon": "TOOL",
                      "targets": {
                        "TOOL": {
                          "tool": {
                            "form": "mace",
                            "mining": ["pick", "mace"],
                            "use": ["axe"],
                            "a": 2,
                            "b": 0,
                            "enabled": []
                          },
                          "modules": {},
                          "options": {},
                          "gun": {
                            "terrain": false,
                            "pvp": false,
                            "sound": true,
                            "chain_damage": true,
                            "execution_mode": "normal",
                            "charged_splash": true,
                            "ehv_beam": true
                          }
                        }
                      }
                    }
                  ],
                  "groups": {},
                  "wheel": ["f:mace", "p:MaceBuild", "f:pick"]
                }
                """;
        var bundle = PhaseExchange.parse(payload);
        assertNotNull(bundle, "Cross-version payload with mace must parse cleanly on 1.20.1");
        assertEquals(1, bundle.phases().size());
        var maceTool = bundle.phases().get(0).targets().get(Gear.TOOL).tool();
        assertTrue(maceTool.hasUnsupportedForm());
        assertEquals("mace", maceTool.unsupportedForm());
        assertFalse(bundle.wheel().contains("f:mace"), "Unknown form wheel shortcut must be stripped");
        assertTrue(bundle.wheel().contains("p:MaceBuild"));
        assertTrue(bundle.wheel().contains("f:pick"));
    }

    @Test
    void phaseExchangeAllowsExplicitOverwriteRenameAndOmitOnNameConflicts() {
        var profile = new PhaseProfile();
        var setupA1 = new Setup(ToolSettings.DEFAULT.withForm(Form.PICK), Map.of(), Map.of(), RailgunSettings.DEFAULT);
        var setupA2 = new Setup(ToolSettings.DEFAULT.withForm(Form.SWORD), Map.of(), Map.of(), RailgunSettings.DEFAULT);
        var setupB = new Setup(ToolSettings.DEFAULT.withForm(Form.HOE), Map.of(), Map.of(), RailgunSettings.DEFAULT);
        assertTrue(profile.save(new Preset("Mine", Gear.TOOL, Map.of(Gear.TOOL, setupA1)), -1, false));
        profile.groups.put("Loot", List.of("TOOL:minecraft:fortune"));

        var incoming = new PhaseExchange(
                List.of(
                        new Preset("Mine", Gear.TOOL, Map.of(Gear.TOOL, setupA2)),
                        new Preset("Farm", Gear.TOOL, Map.of(Gear.TOOL, setupB))
                ),
                Map.of("Loot", List.of("TOOL:minecraft:looting")),
                List.of("p:Mine", "g:Loot"));

        // Without explicit resolution, conflicting phase and group reject merge without modifying profile.
        assertFalse(incoming.merge(profile));
        assertEquals(1, profile.presets.size());
        assertEquals(setupA1, profile.presets.get(0).targets().get(Gear.TOOL));
        assertEquals(List.of("TOOL:minecraft:fortune"), profile.groups.get("Loot"));

        // Overwrite phase only still rejects because group conflicts.
        var overwritePhase = incoming.toggleOverwritePhase("Mine");
        assertFalse(overwritePhase.merge(profile));

        // Rename conflicting group, overwrite conflicting phase -> succeeds cleanly!
        var resolved = overwritePhase.reviseGroup("Loot", "LootNew");
        assertTrue(resolved.wheel().contains("g:LootNew"));
        assertFalse(resolved.wheel().contains("g:Loot"));
        assertTrue(resolved.merge(profile));
        assertEquals(2, profile.presets.size());
        assertEquals(setupA2, profile.presets.get(0).targets().get(Gear.TOOL));
        assertEquals("Farm", profile.presets.get(1).name());
        assertEquals(List.of("TOOL:minecraft:fortune"), profile.groups.get("Loot"));
        assertEquals(List.of("TOOL:minecraft:looting"), profile.groups.get("LootNew"));

        // Overwrite group explicitly also works.
        var overwriteGroup = new PhaseExchange(
                List.of(),
                Map.of("Loot", List.of("TOOL:minecraft:silk_touch")),
                List.of()).toggleOverwriteGroup("Loot");
        assertTrue(overwriteGroup.merge(profile));
        assertEquals(List.of("TOOL:minecraft:silk_touch"), profile.groups.get("Loot"));

        // Overwriting an existing preset at the 16-preset cap does NOT exceed the limit.
        for (int i = profile.presets.size(); i < PhaseProfile.LIMIT; i++) {
            assertTrue(profile.save(new Preset("Fill" + i, Gear.TOOL, Map.of(Gear.TOOL, setupB)), -1, false));
        }
        assertEquals(PhaseProfile.LIMIT, profile.presets.size());
        var replaceAtCap = new PhaseExchange(
                List.of(new Preset("Mine", Gear.TOOL, Map.of(Gear.TOOL, setupA1))),
                Map.of(), List.of()).toggleOverwritePhase("Mine");
        assertTrue(replaceAtCap.merge(profile), "Overwriting an existing preset at 16/16 cap must succeed");
        assertEquals(PhaseProfile.LIMIT, profile.presets.size());
        assertEquals(setupA1, profile.presets.get(0).targets().get(Gear.TOOL));
    }

    @Test
    void phaseOrdersRemainingAndMiningTimeFormulaEdgeCases() {
        assertEquals(2, PhaseOrders.remaining(6, 2, 1, 1));
        assertEquals(0, PhaseOrders.remaining(6, 2, 1, 3));
        assertEquals(0, PhaseOrders.remaining(1, 5, 0, 0));

        var fast = ToolSettings.DEFAULT.withTime(0, 0);
        assertEquals(1, fast.ticks(50.0), "Minimum tick floor is 1");
        assertEquals(200, fast.withTime(0, 1200).ticks(50.0));
        var normal = ToolSettings.DEFAULT;
        assertEquals(0.1, normal.a());
        assertEquals(5, normal.ticks(1.5));
        assertEquals(9, normal.ticks(3.0));
        assertEquals(150, normal.ticks(50.0));
        assertEquals(165, normal.ticks(55.0));
        assertEquals(16, normal.withTime(.25, 4).ticks(1.5));
        assertEquals(1700, normal.withTime(1, 200).ticks(50.0));
        assertEquals(2, ToolSettings.ticks(0.03, 0, 1.5));
        assertEquals(45, ToolSettings.ticks(0.03, 0, 50));
        assertEquals(7, ToolSettings.ticks(.14, 0, 5.0 / 3));
        assertEquals(7, ToolSettings.ticks(0.11, 6, .3f));
        assertEquals(0.14, ToolSettings.DEFAULT.withTime(.1400000001, 0).a());
    }

    @Test
    void miningRangeAndDecimalInputUseTheExactEffectiveLowerBound() {
        var tool = ToolSettings.DEFAULT;
        assertEquals(tool.a(), ToolSettings.minimumA(0, false));
        assertEquals(0.091, ToolSettings.minimumA(1, false));
        assertEquals(0.071, ToolSettings.minimumA(2, false));
        assertEquals(0.053, ToolSettings.minimumA(3, false));
        assertEquals(0.038, ToolSettings.minimumA(4, false));
        assertEquals(0, ToolSettings.minimumA(5, true));
        double lower = ToolSettings.minimumA(5, false);
        assertEquals(0.029, lower);
        assertEquals(0.022, ToolSettings.minimumA(6, false));
        assertEquals(0.014, ToolSettings.minimumA(8, false));
        assertEquals(0.011, ToolSettings.minimumA(9, false));
        assertEquals(0.008, ToolSettings.minimumA(11, false));
        assertEquals(0.001, ToolSettings.minimumA(255, false));
        assertEquals("0.1", ToolSettings.formatA(tool.a()));
        assertEquals("0.126", ToolSettings.formatA(.1255));
        assertEquals(tool.withTime(.125, 0), tool.parseTime("0.125,0", lower));
        assertEquals(tool.withTime(.001, 0), tool.parseTime(".001,0", 0));
        assertEquals("0.25", ToolSettings.formatA(.25));
        assertEquals("0.1", ToolSettings.formatA(.10));
        assertEquals(tool.withTime(.25, 200), tool.parseTime(".25,200", lower));
        assertEquals(tool.withTime(1, 0), tool.parseTime("1.0,0", lower));
        assertEquals(tool.withTime(0, 7), tool.parseTime("0,7", 0));
        assertEquals(tool.withTime(lower, 3), tool.parseTime(lower + ",3", lower));
        assertNull(tool.parseTime("0.02,3", lower));
        for (String bad : List.of("", ".,0", "-1,0", "0,0", "0.01,0", "0.028,0", "0.1251,0", "1.01,3", "2,0", "1e-1,0",
                "NaN,0", "Infinity,0", ".2,-1", "0.25,1.5", "0.25,201", "0.25,0,", "0.25,,0", "0x1.0p0,0")) {
            assertNull(tool.parseTime(bad, lower), bad);
        }
        var requested = tool.withTime(lower, 3);
        assertEquals(tool.a(), requested.forMining(tool.a()).a());
        assertEquals(lower, requested.parseTime(tool.a() + ",12", tool.a()).a(),
                "Editing b during suspension must preserve the requested coefficient");
        assertEquals(requested, requested.forMining(lower));
    }

    @Test
    void miningPersistenceAndExchangeKeepDoublesAndMigrateOnlyLegacyIntegers() {
        for (double coefficient : List.of(0.0, 0.001, 0.029, 0.1, 0.11, 0.125, 0.25, 1.0)) {
            var tool = ToolSettings.DEFAULT.withTime(coefficient, 200);
            var setup = Setup.DEFAULT.tool(tool);
            var preset = new Preset("Mining", Gear.TOOL, Map.of(Gear.TOOL, setup));
            var profile = new PhaseProfile();
            profile.edit(preset.targets());
            assertTrue(profile.save(preset, -1, true));
            var tag = PhaseProfile.CODEC.encodeStart(NbtOps.INSTANCE, profile).result().orElseThrow();
            var loaded = PhaseProfile.CODEC.parse(NbtOps.INSTANCE, tag).result().orElseThrow();
            assertEquals(setup, loaded.get(Gear.TOOL));
            assertEquals(setup, loaded.custom.get(Gear.TOOL));
            assertEquals(preset, loaded.presets.get(0));
            var bundle = new PhaseExchange(List.of(preset), Map.of(), List.of());
            assertEquals(bundle, PhaseExchange.parse(bundle.encode()));
        }
        var legacy = (CompoundTag) ToolSettings.CODEC.encodeStart(NbtOps.INSTANCE, ToolSettings.DEFAULT).result().orElseThrow();
        var json = ToolSettings.CODEC.encodeStart(JsonOps.INSTANCE, ToolSettings.DEFAULT).result().orElseThrow().getAsJsonObject();
        for (var entry : Map.of(0, 0.0, 1, 0.1, 2, 0.1, 6, .2, 100, 1.0).entrySet()) {
            legacy.putInt("a", entry.getKey());
            json.addProperty("a", entry.getKey());
            assertEquals(entry.getValue(), ToolSettings.CODEC.parse(NbtOps.INSTANCE, legacy).result().orElseThrow().a());
            assertEquals(entry.getValue(), ToolSettings.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow().a());
        }
        for (var entry : Map.of(1.0 / 9, 0.111, 1.0 / 35, 0.029, 1.0 / 65035, 0.001, .123456789012345, 0.123).entrySet()) {
            legacy.putDouble("a", entry.getKey());
            json.addProperty("a", entry.getKey());
            assertEquals(entry.getValue(), ToolSettings.CODEC.parse(NbtOps.INSTANCE, legacy).result().orElseThrow().a());
            assertEquals(entry.getValue(), ToolSettings.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow().a());
        }
        for (double invalid : List.of(-.1, 1.01, 2.0, 101.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            json.addProperty("a", invalid);
            assertTrue(ToolSettings.CODEC.parse(JsonOps.INSTANCE, json).error().isPresent());
        }
        json.addProperty("a", .25);
        for (int previous : List.of(201, 1200)) {
            legacy.putInt("b", previous);
            json.addProperty("b", previous);
            assertEquals(200, ToolSettings.CODEC.parse(NbtOps.INSTANCE, legacy).result().orElseThrow().b());
            assertEquals(200, ToolSettings.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow().b());
        }
        for (double invalid : List.of(-1.0, 3.5, 1201.0, 4294967296.0)) {
            json.addProperty("b", invalid);
            assertTrue(ToolSettings.CODEC.parse(JsonOps.INSTANCE, json).error().isPresent());
        }
    }

    @Test
    void miningProgressMatchesPreviewForBothFloatAccumulationAndMultiplication() {
        for (float hardness : new float[]{.3f, 1.5f, 3f, 50f}) {
            for (int ticks = 1; ticks <= 2700; ticks++) {
                float progress = MiningTime.speedFor(hardness, ticks) / hardness / 30;
                float total = 0;
                for (int elapsed = 1; elapsed < ticks; elapsed++) total += progress;
                assertTrue(total < 1 && total + progress >= 1, "client: " + hardness + "/" + ticks);
                assertTrue(progress * (ticks - 1) < 1 && progress * ticks >= 1, "server: " + hardness + "/" + ticks);
            }
        }
    }

    @Test
    void mixinCompatibilityContractsAreEnforced() throws Exception {
        // Optional Apotheosis mixins live in their own plugin-gated config, not in core ae2lt.mixins.json.
        String coreMixins = Files.readString(Path.of("src/main/resources/ae2lt.mixins.json"));
        assertFalse(coreMixins.contains("MythicWorkbenchSlotMixin"),
                "Fragile anonymous-class MythicWorkbenchSlotMixin must be removed");
        for (String forbidden : List.of("FirmamentAffixMixin", "FirmamentRarityMixin", "MythicSmithingMixin",
                "MythicSalvagingMixin", "MythicLootCategoryMixin", "MythicGemCacheMixin", "MythicLootWeaponMixin",
                "MythicEnchantLootMixin", "MythicTelepathicMixin")) {
            assertFalse(coreMixins.contains(forbidden),
                    "Optional Apotheosis mixin " + forbidden + " must be isolated into ae2lt.apotheosis.mixins.json");
        }

        String apothMixins = Files.readString(Path.of("src/main/resources/ae2lt.apotheosis.mixins.json"));
        assertTrue(apothMixins.contains("\"required\": false"));
        assertTrue(apothMixins.contains("ApotheosisMixinPlugin"));
        var expectedApoth = List.of(
                "FirmamentAffixMixin",
                "FirmamentRarityMixin",
                "MythicSmithingMixin",
                "MythicSalvagingMixin",
                "MythicLootCategoryMixin",
                "MythicGemCacheMixin",
                "MythicLootWeaponMixin",
                "MythicEnchantLootMixin",
                "MythicTelepathicMixin",
                "MythicAugmentingMenuMixin",
                "MythicReforgingMenuMixin",
                "MythicReforgingResultSlotMixin");
        for (String name : expectedApoth) {
            assertTrue(apothMixins.contains(name), "ae2lt.apotheosis.mixins.json must declare " + name);
            String src = Files.readString(Path.of("src/main/java/com/moakiee/ae2lt/mixin/apotheosis/" + name + ".java"));
            assertTrue(src.contains("@Pseudo"), name + " must declare @Pseudo");
            assertTrue(src.contains("require = 0"), name + " must declare require = 0");
            assertFalse(src.contains("$1"), name + " must not target fragile anonymous $1 subclass");
        }

        // Verify build.gradle and dev MANIFEST.MF register ae2lt.apotheosis.mixins.json in MixinConfigs
        String buildGradle = Files.readString(Path.of("build.gradle"));
        assertTrue(buildGradle.contains("ae2lt.apotheosis.mixins.json"));
        String manifest = Files.readString(Path.of("src/main/resources/META-INF/MANIFEST.MF"));
        assertTrue(manifest.contains("ae2lt.apotheosis.mixins.json"));
    }

    @Test
    void unifiedWorkbenchLayoutAndPersonalGearRoutingContractsHold() throws Exception {
        var root = Path.of("src/main/java/com/moakiee/ae2lt");
        String screen = Files.readString(root.resolve("client/machine/OverloadDeviceWorkbenchScreen.java"));
        String orders = Files.readString(root.resolve("client/machine/WorkbenchOrders.java"));
        String menu = Files.readString(root.resolve("menu/OverloadDeviceWorkbenchMenu.java"));
        String keys = Files.readString(root.resolve("client/hub/DeviceHubKeyMappings.java"));
        String host = Files.readString(root.resolve("menu/hub/DeviceHubHost.java"));
        String hub = Files.readString(root.resolve("client/hub/DeviceHubScreen.java"));
        String phaseScreen = Files.readString(root.resolve("client/phase/PhaseScreen.java"));

        assertTrue(screen.contains("GUI_WIDTH = 256"));
        assertTrue(screen.contains("GUI_HEIGHT = 219"));
        assertTrue(screen.contains("ui.frame("));
        assertTrue(screen.contains("ui.tabButton("));
        assertTrue(screen.contains("GuiSprite.COMMON_SLOT.draw("));
        assertFalse(screen.contains("graphics.fill("));
        assertFalse(screen.contains("graphics.renderOutline("));
        assertFalse(screen.contains("SideButtonBar"));
        assertFalse(screen.contains("setScreen("));

        assertTrue(orders.contains("AETextField"));
        assertTrue(orders.contains("Scrollbar.SMALL"));
        assertTrue(orders.contains("ui.panel("));
        assertTrue(orders.contains("ui.button("));
        assertTrue(orders.contains("ui.checkbox("));
        assertFalse(orders.contains("graphics.fill("));
        assertFalse(orders.contains("graphics.renderOutline("));
        assertFalse(orders.contains("new EditBox("));

        assertFalse(menu.contains("closeContainer("));
        assertTrue(menu.contains("GRID_START = 39, PAGE_SIZE = 36"));
        assertTrue(menu.contains("GRID_X = 87, GRID_Y = 57"));
        assertTrue(menu.contains("INVENTORY_X = 87"));
        assertTrue(menu.contains("INVENTORY_Y = 140"));
        assertTrue(menu.contains("HOTBAR_Y = 198"));

        assertTrue(keys.contains("ArmorWearer.isOwnedBy(wearer, player)"));
        assertTrue(keys.contains("new OpenEntityDeviceHubPacket(wearer.getId())"));
        assertTrue(keys.contains("PhaseKeys.open()"));
        assertTrue(host.contains("PhaseSession.open(player, null, false)"));
        assertTrue(host.contains("new DeviceHubHost(tab, wearer)"));
        assertFalse(hub.contains("PhaseKeys::open"));
        assertFalse(phaseScreen.contains("to_hub"));

        for (String lang : List.of("en_us.json", "zh_cn.json", "ja_jp.json")) {
            var json = com.google.gson.JsonParser.parseString(
                    Files.readString(Path.of("src/main/resources/assets/ae2lt/lang/" + lang))).getAsJsonObject();
            assertTrue(json.has("ae2lt.phase.station.restored"), lang);
            assertTrue(json.has("ae2lt.phase.todo.buy"), lang);
            assertTrue(json.has("ae2lt.phase.nav_gear"), lang);
            assertTrue(json.has("ae2lt.phase.mythic"), lang);
            assertTrue(json.has("ae2lt.phase.footer_mythic"), lang);
            assertTrue(json.has("ae2lt.phase.station.gem_capacity"), lang);
            assertTrue(json.has("ae2lt.phase.sealed_book"), lang);
            assertTrue(json.has("ae2lt.phase.sealed_mythic"), lang);
            assertTrue(json.has("ae2lt.phase.affix_slots"), lang);
        }
        assertTrue(menu.contains("ARMOR_START = GRID_START + PAGE_SIZE"));
        assertTrue(menu.contains("isGridSlot("));
        assertTrue(menu.contains("mythicAvailable"));
        assertTrue(screen.contains("isGridSlot("));
        assertTrue(screen.contains("ui.panel(graphics, left, top + 18, rowWidth, height)"));
    }
}
