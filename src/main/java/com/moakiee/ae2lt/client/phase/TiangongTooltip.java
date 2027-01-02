package com.moakiee.ae2lt.client.phase;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.celestweave.BaseCelestweaveArmorItem;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.logic.railgun.RailgunEnergyBuffer;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.Form;
import com.moakiee.ae2lt.tiangong.Gear;
import com.moakiee.ae2lt.tiangong.ModuleInventory;
import com.moakiee.ae2lt.tiangong.MythicIntegration;
import com.moakiee.ae2lt.tiangong.PhaseEnchantments;
import com.moakiee.ae2lt.tiangong.PhaseStorage;
import com.moakiee.ae2lt.tiangong.PhaseTooltip;
import com.moakiee.ae2lt.tiangong.TiangongItem;
import com.moakiee.ae2lt.tiangong.TiangongModuleStorage;
import com.moakiee.ae2lt.tiangong.ToolSettings;
import com.moakiee.ae2lt.util.EnergyText;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.event.GatherSkippedAttributeTooltipsEvent;

@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class TiangongTooltip implements TooltipComponent, ClientTooltipComponent {
    private static final String PREFIX = "tooltip.ae2lt.tiangong.";

    private static final int PHASE = 0x76E6DF;
    private static final int PURPLE = 0xC8AEFF;
    private static final int GOLD = 0xFFD187;
    private static final int GREEN = 0x87F4BC;
    private static final int WARN = 0xFF9E94;
    private static final int TITLE = 0xDED9ED;
    private static final int LABEL = 0xC6C3D4;
    private static final int MUTED = 0xACA8BC;
    private static final int DIM = 0x80778F;
    private static final int KEY = 0xB6C9EF;
    private static final int ACTION = 0xB2ABC4;

    private static final int COLLAPSED_ENCHANT_LIMIT = 4;

    private final List<Row> rows;
    private final int minWidth;

    private TiangongTooltip(List<Row> rows, int minWidth) {
        this.rows = rows;
        this.minWidth = minWidth;
    }

    @SubscribeEvent
    public static void register(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(TiangongTooltip.class, tooltip -> tooltip);
    }

    @SubscribeEvent
    public static void skipFiniteDamage(GatherSkippedAttributeTooltipsEvent event) {
        if (TiangongItem.infiniteMelee(event.getStack())) event.skipId(Item.BASE_ATTACK_DAMAGE_ID);
    }

    /** Keep the text version for consumers without support for custom tooltip components. */
    @SubscribeEvent
    public static void gather(RenderTooltipEvent.GatherComponents event) {
        var stack = event.getItemStack();
        var lines = event.getTooltipElements();
        boolean details = Minecraft.getInstance().hasShiftDown();

        if (stack.getItem() instanceof TiangongItem) {
            replaceRange(lines,
                    line -> keyStartsWith(line, "ae2lt.tiangong.form."),
                    line -> isKey(line, "ae2lt.tiangong.install_core") || isKey(line, "ae2lt.tiangong.reset"),
                    buildTiangong(stack, details, advancedTooltips()));
        } else if (stack.is(ModItems.MODULE_ENCHANTMENT)) {
            replaceRange(lines,
                    line -> isKey(line, "ae2lt.phase.workbench.books"),
                    line -> isKey(line, "ae2lt.phase.tip.module_enchantment"),
                    buildEnchantmentModule(stack, details));
        } else if (ModuleInventory.mythic(stack)) {
            replaceRange(lines,
                    line -> isKey(line, "ae2lt.phase.tip.mythic_stats"),
                    line -> isKey(line, "ae2lt.phase.tip.module_mythic_enhancement") || isKey(line, "ae2lt.phase.tip.firmament_unique"),
                    buildMythicModule(stack));
        } else if (stack.is(ModItems.MODULE_PHASE)) {
            replaceSingle(lines, "ae2lt.phase.tip.module_phase",
                    buildSimpleLine(ItemStack.EMPTY, true, PHASE, Component.translatable("ae2lt.phase.tip.module_phase")));
        } else if (stack.is(ModItems.MODULE_CONSTANT_MINING)) {
            replaceSingle(lines, "ae2lt.phase.tip.constant_mining",
                    buildSimpleLine(Items.NETHERITE_PICKAXE.getDefaultInstance(), false, PHASE,
                            Component.translatable("ae2lt.phase.tip.constant_mining")));
        } else if (stack.is(ModItems.MODULE_TRIDENT_FORM)) {
            replaceSingle(lines, "ae2lt.phase.tip.trident_form",
                    buildSimpleLine(Form.TRIDENT.item().getDefaultInstance(), false, PHASE,
                            Component.translatable("ae2lt.phase.tip.trident_form")));
        } else if (stack.is(ModItems.MODULE_MACE_FORM)) {
            replaceSingle(lines, "ae2lt.phase.tip.mace_form",
                    buildSimpleLine(Form.MACE.item().getDefaultInstance(), false, PHASE,
                            Component.translatable("ae2lt.phase.tip.mace_form")));
        } else if (stack.is(ModItems.MODULE_RAILGUN_FORM)) {
            replaceSingle(lines, "ae2lt.phase.tip.railgun_form",
                    buildSimpleLine(Form.RAILGUN.item().getDefaultInstance(), false, PHASE,
                            Component.translatable("ae2lt.phase.tip.railgun_form")));
        } else if (stack.getItem() instanceof BaseCelestweaveArmorItem
                || stack.getItem() instanceof ElectromagneticRailgunItem) {
            replaceEquipmentPhaseSection(stack, lines, details);
        }
    }

    private static boolean advancedTooltips() {
        var mc = Minecraft.getInstance();
        return mc.options != null && mc.options.advancedItemTooltips;
    }

    private static void replaceSingle(
            List<Either<FormattedText, TooltipComponent>> lines, String key, TiangongTooltip panel) {
        for (int i = 0; i < lines.size(); i++) {
            if (isKey(lines.get(i).left().orElse(null), key)) {
                lines.set(i, Either.right(panel));
                return;
            }
        }
    }

    private static void replaceRange(
            List<Either<FormattedText, TooltipComponent>> lines,
            Predicate<Object> startMatch,
            Predicate<Object> endMatch,
            TiangongTooltip panel) {
        int start = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (startMatch.test(lines.get(i).left().orElse(null))) {
                start = i;
                break;
            }
        }
        if (start < 0) return;
        int end = -1;
        for (int i = start; i < lines.size(); i++) {
            if (endMatch.test(lines.get(i).left().orElse(null))) {
                end = i;
                break;
            }
        }
        if (end < start) return;
        lines.set(start, Either.right(panel));
        if (end > start) {
            lines.subList(start + 1, end + 1).clear();
        }
    }

    private static void replaceEquipmentPhaseSection(
            ItemStack stack, List<Either<FormattedText, TooltipComponent>> lines, boolean details) {
        var snapshot = PhaseTooltip.inspect(stack);
        if (snapshot == null || (!snapshot.bound() && !snapshot.hasDetails() && snapshot.presetName().isEmpty())) {
            return;
        }
        int start = -1;
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i).left().orElse(null);
            if (isKey(line, "ae2lt.phase.tooltip.owned") || isKey(line, "ae2lt.phase.tooltip.shared")) {
                start = i;
                break;
            }
        }
        if (start < 0) return;
        int end = lines.size() - 1;
        for (int i = start; i < lines.size(); i++) {
            var line = lines.get(i).left().orElse(null);
            if (isKey(line, "ae2lt.celestweave.tooltip.workbench")
                    || isKey(line, "ae2lt.tooltip.open_device_hub")) {
                end = i - 1;
                break;
            }
        }
        if (end < start) return;
        var panel = buildEquipmentPhase(snapshot, details);
        lines.set(start, Either.right(panel));
        if (end > start) {
            lines.subList(start + 1, end + 1).clear();
        }
    }

    private static boolean isKey(Object line, String key) {
        return line instanceof Component text
                && text.getContents() instanceof TranslatableContents translation
                && translation.getKey().equals(key);
    }

    private static boolean keyStartsWith(Object line, String prefix) {
        return line instanceof Component text
                && text.getContents() instanceof TranslatableContents translation
                && translation.getKey().startsWith(prefix);
    }

    private static Component tr(String suffix, Object... args) {
        return Component.translatable(PREFIX + suffix, args);
    }

    // ── Builders ───────────────────────────────────────────────────────────────

    private static TiangongTooltip buildSimpleLine(ItemStack icon, boolean signal, int tint, Component text) {
        return new TiangongTooltip(List.of(new SimpleIconRow(icon, signal, tint, text)), 0);
    }

    private static TiangongTooltip buildTiangong(ItemStack stack, boolean details, boolean advanced) {
        var rows = new ArrayList<Row>();
        var settings = TiangongItem.settings(stack);
        var form = settings.form();
        boolean hasCore = Gear.TOOL.hasCore(stack);
        var snapshot = PhaseTooltip.inspect(stack);

        Chip statusChip = !hasCore
                ? new Chip(tr("chip.no_core"), ChipTone.WARN, ChipIcon.CROSS)
                : snapshot != null && snapshot.bound()
                        ? new Chip(Component.translatable("ae2lt.phase.tooltip.shared"), ChipTone.PHASE, ChipIcon.CHECK)
                        : null;
        rows.add(new HeaderRow(form.item().getDefaultInstance(), false, PHASE,
                tr("label.form"), form.title(), PHASE, statusChip));

        var infoRows = new ArrayList<Row>();
        if (TiangongItem.infiniteMelee(stack)) {
            infoRows.add(new NoteRow(Component.translatable("ae2lt.phase.melee.infinite"), PURPLE, false));
        }
        if (form == Form.RAILGUN || TiangongModuleStorage.effective(stack).hasOverloadExecution()) {
            infoRows.add(new EnergyRow(tr("label.energy"),
                    RailgunEnergyBuffer.read(stack), RailgunEnergyBuffer.capacity(stack)));
        }
        if (form == Form.TRIDENT) {
            infoRows.add(new NoteRow(Component.translatable("ae2lt.tiangong.thrown"), MUTED, false));
        }
        if (snapshot != null) {
            if (snapshot.bound()) {
                infoRows.add(new KeyValueRow(tr("label.bank"), Component.literal(snapshot.baseName()), LABEL, PHASE));
                var phaseName = snapshot.presetName().isEmpty()
                        ? Component.translatable("ae2lt.phase.custom")
                        : Component.literal(snapshot.presetName());
                if (snapshot.partial()) {
                    infoRows.add(new ValueWithChipRow(tr("label.phase"), phaseName, PHASE,
                            new Chip(Component.translatable("ae2lt.phase.tooltip.partial_tag"),
                                    ChipTone.GOLD, ChipIcon.DASH)));
                } else {
                    infoRows.add(new KeyValueRow(tr("label.phase"), phaseName, LABEL, TITLE));
                }
            } else if (!snapshot.presetName().isEmpty()) {
                var phaseName = Component.literal(snapshot.presetName());
                if (snapshot.partial()) {
                    infoRows.add(new ValueWithChipRow(tr("label.phase"), phaseName, TITLE,
                            new Chip(Component.translatable("ae2lt.phase.tooltip.partial_tag"),
                                    ChipTone.GOLD, ChipIcon.DASH)));
                } else {
                    infoRows.add(new KeyValueRow(tr("label.phase"), phaseName, LABEL, TITLE));
                }
            }
        }
        if (advanced) {
            infoRows.add(new KeyValueRow(tr("label.mining"),
                    Component.literal("a=" + ToolSettings.formatA(settings.a()) + "  b=" + settings.b()),
                    LABEL, MUTED));
        }
        if (!infoRows.isEmpty()) {
            rows.add(DividerRow.INSTANCE);
            rows.addAll(infoRows);
        }

        boolean hasExpandable = snapshot != null && snapshot.hasDetails();
        if (hasExpandable) {
            rows.add(DividerRow.INSTANCE);
            appendPhaseSummaryRows(rows, snapshot, details);
        }

        rows.add(DividerRow.INSTANCE);
        if (!hasCore) {
            rows.add(new NoteRow(Component.translatable("ae2lt.tiangong.install_core"), GOLD, true));
        } else {
            var controls = new ArrayList<ControlRow>();
            var configKey = Component.keybind("key.ae2lt.open_config");
            var wheelKey = Component.keybind("key.ae2lt.phase_wheel");
            controls.add(new ControlRow(configKey, tr("action.config")));
            controls.add(new ControlRow(tr("key.hold", wheelKey), tr("action.wheel")));
            if (details) {
                controls.add(new ControlRow(tr("key.tap", wheelKey), tr("action.reset")));
            } else if (hasExpandable) {
                controls.add(new ControlRow(tr("key.shift"), tr("action.details")));
            }
            controls.sort(Comparator.comparingInt(c -> widthOf(c.input)));
            rows.addAll(controls);
        }

        return new TiangongTooltip(rows, 146);
    }

    private static TiangongTooltip buildEquipmentPhase(PhaseTooltip.Snapshot snapshot, boolean details) {
        var rows = new ArrayList<Row>();
        if (snapshot.bound()) {
            var phaseName = snapshot.presetName().isEmpty()
                    ? Component.translatable("ae2lt.phase.custom")
                    : Component.literal(snapshot.presetName());
            Chip badge = snapshot.partial()
                    ? new Chip(Component.translatable("ae2lt.phase.tooltip.partial_tag"), ChipTone.GOLD, ChipIcon.DASH)
                    : new Chip(phaseName, ChipTone.PHASE, ChipIcon.CHECK);
            rows.add(new HeaderRow(ItemStack.EMPTY, true, PHASE,
                    tr("label.bank"), Component.literal(snapshot.baseName()), PHASE, badge));
            if (snapshot.partial()) {
                rows.add(new KeyValueRow(tr("label.phase"), phaseName, LABEL, TITLE));
            }
        } else if (!snapshot.presetName().isEmpty()) {
            Chip badge = snapshot.partial()
                    ? new Chip(Component.translatable("ae2lt.phase.tooltip.partial_tag"), ChipTone.GOLD, ChipIcon.DASH)
                    : null;
            rows.add(new HeaderRow(ItemStack.EMPTY, true, GOLD,
                    tr("label.phase"), Component.literal(snapshot.presetName()), TITLE, badge));
        }

        if (snapshot.hasDetails()) {
            if (!rows.isEmpty()) rows.add(DividerRow.INSTANCE);
            appendPhaseSummaryRows(rows, snapshot, details);
            if (!details) {
                rows.add(DividerRow.INSTANCE);
                rows.add(new ControlRow(tr("key.shift"), tr("action.details")));
            }
        } else if (snapshot.bound()) {
            rows.add(DividerRow.INSTANCE);
            rows.add(new NoteRow(Component.translatable("ae2lt.phase.tooltip.station_only"), DIM, false));
        }

        return new TiangongTooltip(rows, 142);
    }

    private static void appendPhaseSummaryRows(
            List<Row> rows, PhaseTooltip.Snapshot snapshot, boolean details) {
        boolean ownedMythic = !snapshot.bound() && snapshot.hasMythic();
        boolean hasOwnedBlock = snapshot.hasOwned() || ownedMythic;
        if (hasOwnedBlock) {
            var chips = new ArrayList<Chip>();
            if (!snapshot.ownedModules().isEmpty()) {
                chips.add(new Chip(tr("chip.modules", totalCount(snapshot.ownedModules())),
                        ChipTone.GOLD, ChipIcon.NONE));
            }
            if (!snapshot.ownedEnchants().isEmpty()) {
                chips.add(new Chip(tr("chip.enchants", snapshot.ownedEnchants().size()),
                        ChipTone.PURPLE, ChipIcon.NONE));
            }
            if (ownedMythic) {
                chips.add(new Chip(mythicLabel(snapshot), snapshot.firmament() ? ChipTone.PHASE : ChipTone.PURPLE, ChipIcon.NONE));
            }
            rows.add(new ChipRow(Component.translatable("ae2lt.phase.tooltip.owned"), GOLD, chips));
            if (snapshot.equipmentBook()) {
                rows.add(new NoteRow(Component.translatable("ae2lt.phase.sealed_book"), GOLD, false));
            }
            if (snapshot.sealedMythic()) {
                rows.add(new NoteRow(Component.translatable("ae2lt.phase.sealed_mythic"), MUTED, false));
            }
            if (details) {
                appendEnchantEntries(rows, snapshot.ownedEnchants(), MUTED);
                appendModuleEntries(rows, snapshot.ownedModules(), TITLE);
                if (ownedMythic) {
                    appendMythicEntries(rows, snapshot);
                }
            }
        }

        if (snapshot.bound() && snapshot.hasShared()) {
            if (hasOwnedBlock && details) {
                rows.add(SpacerRow.SMALL);
            }
            var chips = new ArrayList<Chip>();
            if (!snapshot.sharedModules().isEmpty()) {
                chips.add(new Chip(tr("chip.modules", totalCount(snapshot.sharedModules())),
                        ChipTone.PHASE, ChipIcon.NONE));
            }
            if (!snapshot.sharedEnchants().isEmpty()) {
                chips.add(new Chip(tr("chip.enchants", snapshot.sharedEnchants().size()),
                        ChipTone.PURPLE, ChipIcon.NONE));
            }
            if (snapshot.hasMythic()) {
                chips.add(new Chip(mythicLabel(snapshot), snapshot.firmament() ? ChipTone.PHASE : ChipTone.PURPLE, ChipIcon.NONE));
            }
            rows.add(new ChipRow(Component.translatable("ae2lt.phase.tooltip.shared"), PHASE, chips));
            if (details) {
                appendEnchantEntries(rows, snapshot.sharedEnchants(), PHASE);
                appendModuleEntries(rows, snapshot.sharedModules(), PHASE);
                if (snapshot.hasMythic()) {
                    appendMythicEntries(rows, snapshot);
                }
                rows.add(new NoteRow(Component.translatable("ae2lt.phase.tooltip.station_only"), DIM, false));
            }
        }
    }

    private static int totalCount(List<PhaseTooltip.ModuleEntry> modules) {
        int sum = 0;
        for (var entry : modules) sum += entry.count();
        return sum;
    }

    private static void appendEnchantEntries(
            List<Row> rows, List<PhaseTooltip.EnchantEntry> enchants, int textColor) {
        for (var entry : enchants) {
            Component suffix = entry.bonus() > 0 ? Component.literal("+" + entry.bonus()) : Component.empty();
            rows.add(new EntryRow(entry.name(), textColor, suffix, GREEN));
        }
    }

    private static void appendModuleEntries(
            List<Row> rows, List<PhaseTooltip.ModuleEntry> modules, int textColor) {
        for (var entry : modules) {
            StringBuilder suffix = new StringBuilder();
            if (entry.count() > 1) suffix.append("×").append(entry.count());
            if (entry.storedBooks() > 0) {
                if (!suffix.isEmpty()) suffix.append(" · ");
                suffix.append(entry.storedBooks()).append('/').append(PhaseStorage.CAPACITY);
            }
            rows.add(new EntryRow(entry.name(), textColor,
                    suffix.isEmpty() ? Component.empty() : Component.literal(suffix.toString()), MUTED));
        }
    }

    private static Component mythicLabel(PhaseTooltip.Snapshot snapshot) {
        return tr(snapshot.firmament() ? "chip.firmament" : "chip.mythic", snapshot.mythicStrength());
    }

    private static void appendMythicEntries(List<Row> rows, PhaseTooltip.Snapshot snapshot) {
        var meta = Component.literal(snapshot.mythicActiveGems() + "/" + snapshot.mythicSockets());
        int color = snapshot.firmament() ? 0x94DCFF : PURPLE;
        rows.add(new SectionRow(mythicLabel(snapshot), color, meta, color));
        for (var gem : snapshot.mythicGems()) {
            rows.add(new EntryRow(gem, PHASE, Component.empty(), MUTED));
        }
        for (var affix : snapshot.mythicAffixes()) {
            rows.add(new EntryRow(affix, PURPLE, Component.empty(), MUTED));
        }
    }

    private static TiangongTooltip buildEnchantmentModule(ItemStack stack, boolean details) {
        var rows = new ArrayList<Row>();
        int books = ModuleInventory.contents(stack).size();
        var countChip = new Chip(
                Component.literal(books + " / " + PhaseStorage.CAPACITY),
                books > 0 ? ChipTone.PURPLE : ChipTone.OFF,
                books > 0 ? ChipIcon.CHECK : ChipIcon.DASH);
        rows.add(new HeaderRow(Items.ENCHANTED_BOOK.getDefaultInstance(), false, PURPLE,
                tr("label.books"), Component.empty(), PURPLE, countChip));

        var enchants = PhaseEnchantments.books(List.of(stack));
        int total = enchants.size();
        if (total > 0) {
            rows.add(DividerRow.INSTANCE);
            int limit = details ? total : COLLAPSED_ENCHANT_LIMIT;
            int shown = 0;
            for (var entry : enchants.entrySet()) {
                if (shown >= limit) break;
                rows.add(new EntryRow(Enchantment.getFullname(entry.getKey(), entry.getIntValue()),
                        TITLE, Component.empty(), MUTED));
                shown++;
            }
            if (total > limit) {
                rows.add(SpacerRow.SMALL);
                rows.add(new ControlRow(tr("key.shift"), tr("more", total - limit)));
            }
        }

        rows.add(DividerRow.INSTANCE);
        rows.add(new NoteRow(Component.translatable("ae2lt.phase.tip.module_enchantment"), MUTED, false));
        return new TiangongTooltip(rows, 134);
    }

    private static TiangongTooltip buildMythicModule(ItemStack stack) {
        var info = MythicIntegration.moduleInfo(stack);
        boolean ascended = stack.getOrDefault(ModDataComponents.FIRMAMENT_ASCENDED, false);
        int color = ascended ? 0x94DCFF : PURPLE;
        var rows = new ArrayList<Row>();
        rows.add(new HeaderRow(ItemStack.EMPTY, true, color,
                ascended ? Component.translatable("ae2lt.phase.firmament") : tr("label.strength"), Component.literal(info.strengthPercent() + "%"), color,
                new Chip(Component.literal(info.sockets() + " / " + info.maxSockets()),
                        ascended ? ChipTone.PHASE : ChipTone.PURPLE, ChipIcon.CHECK)));
        rows.add(DividerRow.INSTANCE);
        rows.add(new ChipRow(tr("label.gems"), TITLE, List.of(
                new Chip(Component.literal(info.gems() + " / " + info.capacity()),
                        info.gems() > 0 ? ChipTone.PHASE : ChipTone.OFF,
                        info.gems() > 0 ? ChipIcon.CHECK : ChipIcon.DASH))));
        var sigils = info.sigils();
        rows.add(new ChipRow(tr("label.sigils"), TITLE, List.of(
                new Chip(tr("chip.supremacy"),
                        sigils.supremacy() ? ChipTone.PURPLE : ChipTone.OFF,
                        sigils.supremacy() ? ChipIcon.CHECK : ChipIcon.DASH),
                new Chip(tr("chip.malice", sigils.malice()),
                        sigils.malice() > 0 ? ChipTone.GOLD : ChipTone.OFF,
                        sigils.malice() > 0 ? ChipIcon.CHECK : ChipIcon.DASH))));
        rows.add(DividerRow.INSTANCE);
        for (var tip : MythicIntegration.moduleTips(stack)) rows.add(new NoteRow(tip, MUTED, false));
        return new TiangongTooltip(rows, 146);
    }

    private static int widthOf(Component text) {
        var mc = Minecraft.getInstance();
        return mc.font == null ? text.getString().length() * 6 : mc.font.width(text);
    }

    // ── ClientTooltipComponent ─────────────────────────────────────────────────

    @Override
    public int getHeight(Font font) {
        int height = 2;
        for (var row : rows) height += row.height();
        return height;
    }

    @Override
    public int getWidth(Font font) {
        int width = minWidth;
        for (var row : rows) width = Math.max(width, row.minWidth(font));
        return width;
    }

    @Override
    public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor g) {
        int w = getWidth(font);
        int top = y + 1;
        for (var row : rows) {
            row.render(g, font, x, top, w);
            top += row.height();
        }
    }

    // ── Primitives ─────────────────────────────────────────────────────────────

    private enum ChipTone {
        PHASE(GuiSprite.PHASE_TOOLTIP_CHIP, TiangongTooltip.PHASE),
        PURPLE(GuiSprite.FREQUENCY_TOOLTIP_CHIP_ME, TiangongTooltip.PURPLE),
        GOLD(GuiSprite.FREQUENCY_TOOLTIP_CHIP_FE, TiangongTooltip.GOLD),
        OFF(GuiSprite.FREQUENCY_TOOLTIP_CHIP_OFF, 0xACA6BD),
        WARN(GuiSprite.FREQUENCY_TOOLTIP_CHIP_FE, TiangongTooltip.WARN);

        final GuiSprite sprite;
        final int ink;

        ChipTone(GuiSprite sprite, int ink) {
            this.sprite = sprite;
            this.ink = ink;
        }
    }

    private enum ChipIcon {
        NONE(0),
        CHECK(10),
        CROSS(9),
        DASH(9);

        final int advance;

        ChipIcon(int advance) {
            this.advance = advance;
        }
    }

    private record Chip(Component text, ChipTone tone, ChipIcon icon) {
        int width(Font font) {
            return Math.max(26, 8 + icon.advance + font.width(text));
        }

        void draw(GuiGraphicsExtractor g, Font font, int x, int y) {
            int w = width(font);
            tone.sprite.draw(g, x, y, w, 12);
            int textX = x + 4 + icon.advance;
            switch (icon) {
                case CHECK -> GuiSprite.FREQUENCY_TOOLTIP_CHECK.overlayTinted(g, x + 4, y + 3, 7, 6, tone.ink);
                case CROSS -> GuiSprite.FREQUENCY_TOOLTIP_CROSS.overlayTinted(g, x + 4, y + 4, 5, 5, tone.ink);
                case DASH -> GuiSprite.FREQUENCY_TOOLTIP_DASH.overlayTinted(g, x + 4, y + 5, 5, 2, tone.ink);
                case NONE -> textX = x + (w - font.width(text)) / 2;
            }
            g.text(font, text, textX, y + 2, tone.ink, false);
        }
    }

    private sealed interface Row {
        int height();
        int minWidth(Font font);
        void render(GuiGraphicsExtractor g, Font font, int x, int y, int width);
    }

    private record SimpleIconRow(ItemStack icon, boolean signal, int iconTint, Component text) implements Row {
        @Override
        public int height() {
            return 12;
        }

        @Override
        public int minWidth(Font font) {
            return 14 + font.width(text);
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, int width) {
            if (signal) {
                GuiSprite.FREQUENCY_TOOLTIP_SIGNAL.overlayTinted(g, x + 1, y + 1, 8, 9, iconTint);
            } else if (!icon.isEmpty()) {
                g.pose().pushMatrix();
                g.pose().translate(x + 1, y + 1);
                g.pose().scale(0.5F, 0.5F);
                g.item(icon, 0, 0);
                g.pose().popMatrix();
            }
            g.text(font, text, x + 13, y + 2, TITLE, false);
        }
    }

    private record HeaderRow(
            ItemStack icon, boolean signal, int iconTint,
            Component label, Component value, int valueColor, Chip badge) implements Row {
        @Override
        public int height() {
            return 14;
        }

        @Override
        public int minWidth(Font font) {
            int left = 14 + font.width(label);
            if (!value.getString().isEmpty()) left += 6 + font.width(value);
            if (badge != null) left += 10 + badge.width(font);
            return left;
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, int width) {
            if (signal) {
                GuiSprite.FREQUENCY_TOOLTIP_SIGNAL.overlayTinted(g, x + 1, y + 2, 8, 9, iconTint);
            } else if (!icon.isEmpty()) {
                g.pose().pushMatrix();
                g.pose().translate(x + 1, y + 2);
                g.pose().scale(0.5F, 0.5F);
                g.item(icon, 0, 0);
                g.pose().popMatrix();
            }
            g.text(font, label, x + 13, y + 3, LABEL, false);
            if (!value.getString().isEmpty()) {
                g.text(font, value, x + 19 + font.width(label), y + 3, valueColor, false);
            }
            if (badge != null) {
                badge.draw(g, font, x + width - badge.width(font), y + 1);
            }
        }
    }

    private enum DividerRow implements Row {
        INSTANCE;

        @Override
        public int height() {
            return 5;
        }

        @Override
        public int minWidth(Font font) {
            return 0;
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, int width) {
            GuiSprite.FREQUENCY_TOOLTIP_DIVIDER.draw(g, x, y + 2, width, 1);
        }
    }

    private enum SpacerRow implements Row {
        SMALL(3);

        private final int h;

        SpacerRow(int h) {
            this.h = h;
        }

        @Override
        public int height() {
            return h;
        }

        @Override
        public int minWidth(Font font) {
            return 0;
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, int width) {}
    }

    private record ChipRow(Component title, int titleColor, List<Chip> chips) implements Row {
        @Override
        public int height() {
            return 14;
        }

        @Override
        public int minWidth(Font font) {
            int chipSum = 0;
            for (int i = 0; i < chips.size(); i++) {
                if (i > 0) chipSum += 3;
                chipSum += chips.get(i).width(font);
            }
            return font.width(title) + 12 + chipSum;
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, int width) {
            g.text(font, title, x + 1, y + 2, titleColor, false);
            int right = x + width;
            for (int i = chips.size() - 1; i >= 0; i--) {
                var chip = chips.get(i);
                int w = chip.width(font);
                right -= w;
                chip.draw(g, font, right, y);
                right -= 3;
            }
        }
    }

    private record KeyValueRow(Component label, Component value, int labelColor, int valueColor) implements Row {
        @Override
        public int height() {
            return 12;
        }

        @Override
        public int minWidth(Font font) {
            return font.width(label) + 14 + font.width(value);
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, int width) {
            g.text(font, label, x + 1, y + 1, labelColor, false);
            g.text(font, value, x + width - 1 - font.width(value), y + 1, valueColor, false);
        }
    }

    private record ValueWithChipRow(Component label, Component value, int valueColor, Chip chip) implements Row {
        @Override
        public int height() {
            return 14;
        }

        @Override
        public int minWidth(Font font) {
            return font.width(label) + 8 + font.width(value) + 8 + chip.width(font);
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, int width) {
            g.text(font, label, x + 1, y + 2, LABEL, false);
            int chipW = chip.width(font);
            int chipX = x + width - chipW;
            chip.draw(g, font, chipX, y);
            int valueX = chipX - 6 - font.width(value);
            g.text(font, value, valueX, y + 2, valueColor, false);
        }
    }

    private record EnergyRow(Component label, long stored, long capacity) implements Row {
        private Component valueText() {
            return Component.literal(EnergyText.formatFe(stored) + " / " + EnergyText.formatFe(capacity));
        }

        @Override
        public int height() {
            return 17;
        }

        @Override
        public int minWidth(Font font) {
            return font.width(label) + 12 + font.width(valueText());
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, int width) {
            var text = valueText();
            g.text(font, label, x + 1, y + 1, TITLE, false);
            g.text(font, text, x + width - 1 - font.width(text), y + 1, GOLD, false);
            int barX = x + 1;
            int barY = y + 11;
            int barW = Math.max(8, width - 2);
            g.fill(barX, barY, barX + barW, barY + 2, 0xFF251E30);
            if (capacity > 0L && stored > 0L) {
                double ratio = Mth.clamp((double) stored / (double) capacity, 0.0, 1.0);
                int filled = Math.max(1, (int) Math.round(barW * ratio));
                g.fill(barX, barY, barX + filled, barY + 2, 0xFF000000 | GOLD);
            }
        }
    }

    private record SectionRow(Component title, int accentColor, Component meta, int metaColor) implements Row {
        @Override
        public int height() {
            return 12;
        }

        @Override
        public int minWidth(Font font) {
            int w = 8 + font.width(title);
            if (!meta.getString().isEmpty()) w += 10 + font.width(meta);
            return w;
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, int width) {
            g.fill(x + 2, y + 2, x + 4, y + 9, 0xFF000000 | accentColor);
            g.text(font, title, x + 7, y + 1, accentColor, false);
            if (!meta.getString().isEmpty()) {
                g.text(font, meta, x + width - 1 - font.width(meta), y + 1, metaColor, false);
            }
        }
    }

    private record EntryRow(Component name, int nameColor, Component suffix, int suffixColor) implements Row {
        @Override
        public int height() {
            return 11;
        }

        @Override
        public int minWidth(Font font) {
            int w = 10 + font.width(name);
            if (!suffix.getString().isEmpty()) w += 10 + font.width(suffix);
            return w;
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, int width) {
            g.fill(x + 3, y + 4, x + 5, y + 6, 0x99000000 | nameColor);
            g.text(font, name, x + 8, y + 1, nameColor, false);
            if (!suffix.getString().isEmpty()) {
                g.text(font, suffix, x + width - 1 - font.width(suffix), y + 1, suffixColor, false);
            }
        }
    }

    private record NoteRow(Component text, int color, boolean alertIcon) implements Row {
        @Override
        public int height() {
            return 12;
        }

        @Override
        public int minWidth(Font font) {
            return (alertIcon ? 11 : 2) + font.width(text);
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, int width) {
            int textX = x + 1;
            if (alertIcon) {
                GuiSprite.FREQUENCY_TOOLTIP_CROSS.overlayTinted(g, x + 2, y + 3, 5, 5, color);
                textX = x + 10;
            }
            g.text(font, text, textX, y + 1, color, false);
        }
    }

    private record ControlRow(Component input, Component action) implements Row {
        @Override
        public int height() {
            return 12;
        }

        @Override
        public int minWidth(Font font) {
            return font.width(input) + 14 + font.width(action);
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, int width) {
            g.text(font, input, x + 1, y + 1, KEY, false);
            g.text(font, action, x + width - 1 - font.width(action), y + 1, ACTION, false);
        }
    }
}
