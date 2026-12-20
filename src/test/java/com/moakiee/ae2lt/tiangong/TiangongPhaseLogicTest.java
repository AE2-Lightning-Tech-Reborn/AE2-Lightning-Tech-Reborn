package com.moakiee.ae2lt.tiangong;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Preset;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

/**
 * Pure JUnit coverage for ToolSettings cross-version degradation, PhaseExchange
 * conflict resolution (overwrite / rename / omit for phases and groups),
 * PhaseOrders remaining math, and Mixin compatibility contracts.
 */
final class TiangongPhaseLogicTest {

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
    void phaseExchangeSupportsCrossVersionSpearAndFiltersUnknownWheelForm() {
        String payload = PhaseExchange.PREFIX + """
                {
                  "phases": [
                    {
                      "name": "SpearBuild",
                      "icon": "TOOL",
                      "targets": {
                        "TOOL": {
                          "tool": {
                            "form": "spear",
                            "mining": ["pick", "spear"],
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
                  "wheel": ["f:spear", "p:SpearBuild", "f:pick"]
                }
                """;
        var bundle = PhaseExchange.parse(payload);
        assertNotNull(bundle, "Cross-version payload with spear must parse cleanly");
        assertEquals(1, bundle.phases().size());
        var spearTool = bundle.phases().getFirst().targets().get(Gear.TOOL).tool();
        assertTrue(spearTool.hasUnsupportedForm());
        assertEquals("spear", spearTool.unsupportedForm());
        assertFalse(bundle.wheel().contains("f:spear"), "Unknown form wheel shortcut must be stripped");
        assertTrue(bundle.wheel().contains("p:SpearBuild"));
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
        assertEquals(setupA1, profile.presets.getFirst().targets().get(Gear.TOOL));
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
        assertEquals(setupA2, profile.presets.getFirst().targets().get(Gear.TOOL));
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
        assertEquals(setupA1, profile.presets.getFirst().targets().get(Gear.TOOL));
    }

    @Test
    void phaseOrdersRemainingAndMiningTimeFormulaEdgeCases() {
        assertEquals(2, PhaseOrders.remaining(6, 2, 1, 1));
        assertEquals(0, PhaseOrders.remaining(6, 2, 1, 3));
        assertEquals(0, PhaseOrders.remaining(1, 5, 0, 0));

        var fast = new ToolSettings(Form.AUTO, ToolSettings.MINING, ToolSettings.USE, 0, 0, List.of());
        assertEquals(1, fast.ticks(50.0), "Minimum tick floor is 1");
        var normal = new ToolSettings(Form.AUTO, ToolSettings.MINING, ToolSettings.USE, 2, 4, List.of());
        assertEquals(7, normal.ticks(1.5));
        assertEquals(10, normal.ticks(3.0));
        assertEquals(104, normal.ticks(50.0));
    }

    @Test
    void mixinCompatibilityContractsAreEnforced() throws Exception {
        // Optional Apotheosis mixins live in their own plugin-gated config, not in core ae2lt.mixins.json.
        String coreMixins = Files.readString(Path.of("src/main/resources/ae2lt.mixins.json"));
        assertFalse(coreMixins.contains("MythicWorkbenchSlotMixin"),
                "Fragile anonymous-class MythicWorkbenchSlotMixin must be removed");
        for (String forbidden : List.of("MythicSmithingMixin", "MythicSalvagingMixin",
                "MythicLootCategoryMixin", "MythicGemCacheMixin")) {
            assertFalse(coreMixins.contains(forbidden),
                    "Optional Apotheosis mixin " + forbidden + " must be isolated into ae2lt.apotheosis.mixins.json");
        }

        String apothMixins = Files.readString(Path.of("src/main/resources/ae2lt.apotheosis.mixins.json"));
        assertTrue(apothMixins.contains("\"required\": false"));
        assertTrue(apothMixins.contains("ApotheosisMixinPlugin"));
        var expectedApoth = List.of(
                "MythicSmithingMixin",
                "MythicSalvagingMixin",
                "MythicLootCategoryMixin",
                "MythicGemCacheMixin",
                "MythicAugmentingMenuMixin",
                "MythicReforgingMenuMixin",
                "MythicReforgingResultSlotMixin");
        for (String name : expectedApoth) {
            assertTrue(apothMixins.contains(name), "ae2lt.apotheosis.mixins.json must declare " + name);
            String src = Files.readString(Path.of("src/main/java/com/moakiee/ae2lt/mixin/apotheosis/" + name + ".java"));
            assertTrue(src.contains("@Pseudo"), name + " must declare @Pseudo");
            assertTrue(src.contains("remap = false"), name + " must declare remap = false");
            assertTrue(src.contains("require = 0"), name + " must declare require = 0");
            assertFalse(src.contains("$1"), name + " must not target fragile anonymous $1 subclass");
        }

        // Verify mods.toml registers ae2lt.apotheosis.mixins.json
        String modsToml = Files.readString(Path.of("src/main/templates/META-INF/neoforge.mods.toml"));
        assertTrue(modsToml.contains("apotheosis.mixins.json"));
    }
}
