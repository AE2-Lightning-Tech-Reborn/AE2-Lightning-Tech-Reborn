package com.moakiee.ae2lt.gametest;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import dev.shadowsoffire.apotheosis.adventure.affix.AffixRegistry;
import dev.shadowsoffire.apotheosis.adventure.loot.LootCategory;
import dev.shadowsoffire.apotheosis.adventure.loot.LootRarity;
import dev.shadowsoffire.apotheosis.adventure.loot.RarityRegistry;
import dev.shadowsoffire.placebo.reload.DynamicRegistry;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.FirmamentRarities;

/**
 * Runtime verification for {@code ae2lt:firmament} isolation inside Apotheosis 7.x's
 * {@link RarityRegistry} when Apotheosis is present.
 */
@GameTestHolder(AE2LightningTech.MODID)
@PrefixGameTestTemplate(false)
public final class FirmamentRarityGameTests {
    private static final String EMPTY_TEMPLATE = "bastion/mobs/empty";

    private FirmamentRarityGameTests() {
    }

    @GameTest(templateNamespace = "minecraft", template = EMPTY_TEMPLATE, timeoutTicks = 20)
    public static void firmamentRarityIsolatedAndCoexistsWithAddonRarities(GameTestHelper helper) {
        if (!ModList.get().isLoaded("apotheosis")) {
            helper.succeed();
            return;
        }
        ApotheosisChecks.verifyIsolation(helper);
        ApotheosisChecks.verifyAddonCoexistence(helper);
        helper.succeed();
    }

    private static final class ApotheosisChecks {
        private static void verifyIsolation(GameTestHelper helper) {
            var firmament = RarityRegistry.INSTANCE.holder(FirmamentRarities.ID);
            helper.assertTrue(firmament.isBound(), "ae2lt:firmament must remain bound in RarityRegistry");
            helper.assertTrue(firmament.get().ordinal() >= FirmamentRarities.DEFAULT_ORDINAL,
                    "ae2lt:firmament ordinal must stay at or above " + FirmamentRarities.DEFAULT_ORDINAL);

            var ordered = RarityRegistry.INSTANCE.getOrderedRarities();
            helper.assertFalse(ordered.stream().anyMatch(h -> FirmamentRarities.ID.equals(h.getId())),
                    "ae2lt:firmament must be excluded from RarityRegistry.ordered");

            var maxRarity = RarityRegistry.getMaxRarity();
            helper.assertFalse(FirmamentRarities.ID.equals(maxRarity.getId()),
                    "RarityRegistry.getMaxRarity() must not resolve to ae2lt:firmament");
            helper.assertFalse(RarityRegistry.isMaterial(ModItems.FIRMAMENT_MARROW.get()),
                    "ae2lt:firmament_marrow must not enter RarityRegistry.materialMap");

            helper.assertTrue(RarityRegistry.byOrdinal(firmament.get().ordinal()) == firmament,
                    "RarityRegistry.byOrdinal(firmament.ordinal()) must resolve safely");
            helper.assertTrue(RarityRegistry.next(firmament) == firmament,
                    "RarityRegistry.next(firmament) must stay on firmament without OOB");
            helper.assertTrue(RarityRegistry.prev(firmament) == maxRarity,
                    "RarityRegistry.prev(firmament) must resolve to the top ordered rarity");

            var violent = AffixRegistry.INSTANCE.holder(new ResourceLocation("apotheosis", "sword/attribute/violent"));
            helper.assertTrue(violent.isBound()
                    && violent.get().canApplyTo(Items.NETHERITE_SWORD.getDefaultInstance(),
                            LootCategory.SWORD, firmament.get()),
                    "Firmament affixes must remain usable on ae2lt:firmament");
        }

        private static void verifyAddonCoexistence(GameTestHelper helper) {
            var originalEntries = snapshotRarities();
            var serverResources = helper.getLevel().getServer().getResourceManager();
            try {
                var simulated = new LinkedHashMap<>(originalEntries);
                var baseRules = originalEntries.get(new ResourceLocation("apotheosis", "mythic"))
                        .getAsJsonObject().getAsJsonArray("rules");

                simulated.put(new ResourceLocation("apotheotic_additions", "artifact"),
                        rarityJson(6, "minecraft:emerald", baseRules));
                simulated.put(new ResourceLocation("apotheotic_additions", "heirloom"),
                        rarityJson(7, "minecraft:diamond", baseRules));
                simulated.put(new ResourceLocation("apotheotic_additions", "esoteric"),
                        rarityJson(8, "minecraft:nether_star", baseRules));
                simulated.put(new ResourceLocation("beyond_reforging", "radiant"),
                        rarityJson(9, "minecraft:amethyst_shard", baseRules));

                // Simulate a worst-case datapack override pinning ae2lt:firmament back to ordinal 6.
                var collidingFirmament = originalEntries.get(FirmamentRarities.ID).deepCopy().getAsJsonObject();
                collidingFirmament.addProperty("ordinal", 6);
                simulated.put(FirmamentRarities.ID, collidingFirmament);

                invokeApply(simulated, serverResources);

                var firmament = RarityRegistry.INSTANCE.holder(FirmamentRarities.ID);
                helper.assertTrue(firmament.isBound(),
                        "ae2lt:firmament must stay bound alongside addon rarities 6..9");
                helper.assertTrue(firmament.get().ordinal() >= FirmamentRarities.DEFAULT_ORDINAL,
                        "colliding firmament ordinal must be lifted above addon rarities");

                var radiant = RarityRegistry.INSTANCE.holder(new ResourceLocation("beyond_reforging", "radiant"));
                helper.assertTrue(radiant.isBound(), "simulated addon rarity must load");
                helper.assertTrue(RarityRegistry.getMaxRarity() == radiant,
                        "getMaxRarity() must stay on the highest ordered addon rarity");
                helper.assertTrue(RarityRegistry.INSTANCE.getOrderedRarities().size() == 10,
                        "ordered rarities must remain contiguous 0..9 without ae2lt:firmament");
                helper.assertTrue(RarityRegistry.byOrdinal(firmament.get().ordinal()) == firmament,
                        "byOrdinal must still resolve firmament after addon reload");
                helper.assertTrue(RarityRegistry.next(firmament) == firmament,
                        "next(firmament) must stay safe after addon reload");
                helper.assertTrue(RarityRegistry.prev(firmament) == radiant,
                        "prev(firmament) must point to the highest ordered addon rarity");
            } catch (Exception e) {
                helper.fail("RarityRegistry reload failed with addon rarities: " + e);
            } finally {
                try {
                    invokeApply(originalEntries, serverResources);
                } catch (Exception restoreError) {
                    throw new RuntimeException("Failed to restore RarityRegistry after test", restoreError);
                }
            }
        }

        private static Map<ResourceLocation, JsonElement> snapshotRarities() {
            var snapshot = new LinkedHashMap<ResourceLocation, JsonElement>();
            for (var key : RarityRegistry.INSTANCE.getKeys()) {
                var rarity = RarityRegistry.INSTANCE.getValue(key);
                var encoded = LootRarity.LOAD_CODEC.encodeStart(JsonOps.INSTANCE, rarity)
                        .getOrThrow(false, msg -> {
                            throw new IllegalStateException("Failed encoding rarity " + key + ": " + msg);
                        });
                snapshot.put(key, encoded);
            }
            return snapshot;
        }

        private static JsonObject rarityJson(int ordinal, String material, JsonElement rules) {
            var obj = new JsonObject();
            obj.addProperty("ordinal", ordinal);
            obj.addProperty("color", "#FFFFFF");
            obj.addProperty("material", material);
            obj.addProperty("weight", 0);
            obj.addProperty("quality", 0);
            obj.add("rules", rules.deepCopy());
            return obj;
        }

        private static void invokeApply(Map<ResourceLocation, JsonElement> entries, ResourceManager resources)
                throws Exception {
            Method apply = DynamicRegistry.class.getDeclaredMethod(
                    "apply", Map.class, ResourceManager.class, ProfilerFiller.class);
            apply.setAccessible(true);
            apply.invoke(RarityRegistry.INSTANCE, entries, resources, InactiveProfiler.INSTANCE);
        }
    }
}
