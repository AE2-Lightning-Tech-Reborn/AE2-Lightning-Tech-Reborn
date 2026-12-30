package com.moakiee.ae2lt.ui;

import static com.moakiee.ae2lt.client.ldlib.LdlibScreens.at;
import static com.moakiee.ae2lt.client.ldlib.LdlibScreens.either;

import appeng.client.gui.style.PaletteColor;
import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.factory.IContainerUIHolder;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollDisplay;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.UISoundUtils;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.celestweave.BaseCelestweaveArmorItem;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.module.FlightSpeedOption;
import com.moakiee.ae2lt.celestweave.module.PhaseFlightSubmodule;
import com.moakiee.ae2lt.celestweave.module.PhaseLockSubmodule;
import com.moakiee.ae2lt.celestweave.phase.CelestweaveEquipmentAccess;
import com.moakiee.ae2lt.celestweave.phase.PhaseLockService;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.FittingText;
import com.moakiee.ae2lt.client.hub.DeviceHubList;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.config.AE2LTCommonConfig;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.item.railgun.RailgunExecutionMode;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.logic.railgun.OverloadExecutionService;
import com.moakiee.ae2lt.menu.hub.DeviceHubDisplayRules;
import com.moakiee.ae2lt.menu.hub.DeviceHubHost;
import com.moakiee.ae2lt.menu.hub.DeviceStatusModel;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Native LDLib unified Device Hub (Celestweave armor pieces and railgun).
 * Replaces the custom AbstractContainerMenu, AbstractContainerScreen, ContainerData and sync/action packets.
 */
public final class DeviceHubUi implements IContainerUIHolder {
    public static final int TAB_HELMET = 0;
    public static final int TAB_CHESTPLATE = 1;
    public static final int TAB_LEGGINGS = 2;
    public static final int TAB_BOOTS = 3;
    public static final int TAB_RAILGUN = 4;
    public static final int TAB_COUNT = 5;

    public static final int ACTION_SELECT_TAB = 0;
    public static final int ACTION_TOGGLE_MODULE = 1;
    public static final int ACTION_TOGGLE_TERRAIN = 2;
    public static final int ACTION_TOGGLE_PVP = 3;
    public static final int ACTION_SELECT_MODULE = 4;
    public static final int ACTION_CYCLE_MODULE_CONFIG = 5;
    public static final int ACTION_TOGGLE_SOUND = 6;
    public static final int ACTION_TOGGLE_CHAIN_DAMAGE = 7;
    public static final int ACTION_CYCLE_EXECUTION_MODE = 8;
    public static final int ACTION_TOGGLE_CHARGED_SPLASH = 9;
    public static final int ACTION_TOGGLE_EHV_BEAM = 10;

    public static final MenuType<ModularUIContainerMenu> TYPE = IMenuTypeExtension.create((id, inventory, buf) -> {
        int defaultTab = buf.readVarInt();
        int targetEntityId = buf.isReadable() ? buf.readVarInt() : -1;
        return new DeviceHubUi(defaultTab, null, targetEntityId).createMenu(id, inventory);
    });

    private static final WeakHashMap<ModularUI, Client> CLIENT_VIEWS = new WeakHashMap<>();

    private final int initialTab;
    private final @Nullable LivingEntity serverWearer;
    private final int targetEntityId;
    private @Nullable Session session;

    private DeviceHubUi(int initialTab, @Nullable LivingEntity serverWearer, int targetEntityId) {
        this.initialTab = initialTab;
        this.serverWearer = serverWearer;
        this.targetEntityId = targetEntityId;
    }

    public static void open(ServerPlayer player, int defaultTab, @Nullable LivingEntity wearer) {
        int entityId = wearer == null || wearer == player ? -1 : wearer.getId();
        var title = entityId < 0 ? Component.translatable("gui.ae2lt.device_hub")
                : Component.translatable("gui.ae2lt.device_hub.entity", wearer.getDisplayName());
        var holder = new DeviceHubUi(defaultTab, wearer == null ? player : wearer, entityId);
        player.openMenu(new SimpleMenuProvider((id, inv, ignored) -> holder.createMenu(id, inv), title), buf -> {
            buf.writeVarInt(defaultTab);
            if (entityId >= 0) {
                buf.writeVarInt(entityId);
            }
        });
    }

    /** Creates a server-side container menu directly for GameTests without network transport. */
    public static ModularUIContainerMenu createServerMenu(int id, Inventory inv, int defaultTab, LivingEntity wearer) {
        int entityId = wearer == inv.player ? -1 : wearer.getId();
        return new DeviceHubUi(defaultTab, wearer, entityId).createMenu(id, inv);
    }

    public static Session session(ModularUIContainerMenu menu) {
        if (menu.uiHolder instanceof DeviceHubUi hub && hub.session != null) {
            return hub.session;
        }
        throw new IllegalStateException("Menu is not backed by a server DeviceHubUi session");
    }

    public static @Nullable ClientSnapshot clientSnapshot(ModularUI ui) {
        synchronized (CLIENT_VIEWS) {
            var view = CLIENT_VIEWS.get(ui);
            return view == null ? null : view.snapshot();
        }
    }

    private ModularUIContainerMenu createMenu(int id, Inventory inventory) {
        return new ModularUIContainerMenu(TYPE, id, inventory, this);
    }

    @Override
    public boolean isStillValid(Player player) {
        return serverWearer == null || DeviceHubHost.canConfigure(player, serverWearer);
    }

    @Override
    public ModularUI createUI(Player player) {
        var ui = new MachineUiBuilder(player, Client.GUI_WIDTH, Client.GUI_HEIGHT);
        var serverSession = ui.isClient() ? null
                : new Session(player, serverWearer == null ? player : serverWearer, initialTab);
        this.session = serverSession;

        if (serverSession != null) {
            ui.onServerLifecycle(serverSession::serverTick, null);
            ui.root().onMessage("action", data -> {
                if (!isStillValid(player)) {
                    player.closeContainer();
                    return;
                }
                serverSession.handleAction(data.getInt("action"), data.getInt("value"));
            });
        }

        var syncedState = ui.syncTag(() -> serverSession == null ? new CompoundTag() : serverSession.writeState());

        Client clientView = null;
        if (ui.isClient()) {
            clientView = new Client(ui, player, targetEntityId, syncedState);
        }
        var modular = ui.build();
        if (clientView != null) {
            synchronized (CLIENT_VIEWS) {
                CLIENT_VIEWS.put(modular, clientView);
            }
        }
        return modular;
    }

    public record SyncedState(
            int selectedTab,
            int tabAvailability,
            String deviceName,
            boolean hasCore,
            boolean powered,
            boolean terrainDestruction,
            boolean pvp,
            boolean soundEnabled,
            boolean chainDamage,
            RailgunExecutionMode executionMode,
            boolean chargedSplash,
            boolean ehvBeamEnabled,
            List<String> moduleNameKeys,
            List<Integer> moduleCounts,
            List<Boolean> moduleEnabled,
            int selectedModuleIndex,
            List<String> moduleConfigKeys,
            List<String> moduleConfigLabels,
            List<String> moduleConfigValues,
            List<Boolean> moduleConfigEditable) {
        public static final SyncedState EMPTY = new SyncedState(0, 0, "", false, false, false, false, false, false,
                RailgunExecutionMode.NORMAL, false, false, List.of(), List.of(), List.of(), -1,
                List.of(), List.of(), List.of(), List.of());

        public boolean hasEhvBeamModule() {
            return moduleNameKeys.contains("ae2lt.device_hub.module.railgun.ehv_beam");
        }
    }

    public record ClientSnapshot(boolean entityEquipment, @Nullable LivingEntity equipmentWearer,
            SyncedState state) {
    }

    public static CompoundTag writeStatusTag(int selectedTab, int tabMask, DeviceStatusModel status) {
        var tag = new CompoundTag();
        tag.putInt("tab", selectedTab);
        tag.putInt("mask", tabMask);
        tag.putString("name", status.displayName());
        tag.putBoolean("core", status.hasCore());
        tag.putBoolean("powered", status.powered());
        tag.putBoolean("terrain", status.terrainDestruction());
        tag.putBoolean("pvp", status.pvp());
        tag.putBoolean("sound", status.soundEnabled());
        tag.putBoolean("chain", status.chainDamage());
        tag.putInt("exec", status.executionMode().ordinal());
        tag.putBoolean("splash", status.chargedSplash());
        tag.putBoolean("ehv", status.ehvBeamEnabled());
        tag.putInt("selMod", status.selectedModuleIndex());

        var modules = new ListTag();
        for (var m : status.modules()) {
            var entry = new CompoundTag();
            entry.putString("k", m.nameKey());
            entry.putInt("c", m.count());
            entry.putBoolean("e", m.enabled());
            modules.add(entry);
        }
        tag.put("modules", modules);

        var configs = new ListTag();
        for (var c : status.moduleConfigs()) {
            var entry = new CompoundTag();
            entry.putString("k", c.key());
            entry.putString("l", c.label());
            entry.putString("v", c.value());
            entry.putBoolean("e", c.editable());
            configs.add(entry);
        }
        tag.put("configs", configs);
        return tag;
    }

    public static SyncedState readStatusTag(@Nullable Tag raw) {
        if (!(raw instanceof CompoundTag tag) || tag.isEmpty()) {
            return SyncedState.EMPTY;
        }
        var modes = RailgunExecutionMode.values();
        int execOrd = Math.clamp(tag.getInt("exec"), 0, modes.length - 1);

        var modList = tag.getList("modules", Tag.TAG_COMPOUND);
        var nameKeys = new ArrayList<String>(modList.size());
        var counts = new ArrayList<Integer>(modList.size());
        var enabled = new ArrayList<Boolean>(modList.size());
        for (int i = 0; i < modList.size(); i++) {
            var e = modList.getCompound(i);
            nameKeys.add(e.getString("k"));
            counts.add(e.getInt("c"));
            enabled.add(e.getBoolean("e"));
        }

        var cfgList = tag.getList("configs", Tag.TAG_COMPOUND);
        var cfgKeys = new ArrayList<String>(cfgList.size());
        var cfgLabels = new ArrayList<String>(cfgList.size());
        var cfgValues = new ArrayList<String>(cfgList.size());
        var cfgEditable = new ArrayList<Boolean>(cfgList.size());
        for (int i = 0; i < cfgList.size(); i++) {
            var e = cfgList.getCompound(i);
            cfgKeys.add(e.getString("k"));
            cfgLabels.add(e.getString("l"));
            cfgValues.add(e.getString("v"));
            cfgEditable.add(e.getBoolean("e"));
        }

        return new SyncedState(
                tag.getInt("tab"),
                tag.getInt("mask"),
                tag.getString("name"),
                tag.getBoolean("core"),
                tag.getBoolean("powered"),
                tag.getBoolean("terrain"),
                tag.getBoolean("pvp"),
                tag.getBoolean("sound"),
                tag.getBoolean("chain"),
                modes[execOrd],
                tag.getBoolean("splash"),
                tag.getBoolean("ehv"),
                List.copyOf(nameKeys),
                List.copyOf(counts),
                List.copyOf(enabled),
                tag.getInt("selMod"),
                List.copyOf(cfgKeys),
                List.copyOf(cfgLabels),
                List.copyOf(cfgValues),
                List.copyOf(cfgEditable));
    }

    /** Server-side state and validated configuration actions. */
    public static final class Session {
        private final Player viewer;
        private final LivingEntity wearer;
        private int selectedTab;
        private int tabMask;
        private int selectedModuleIndex = -1;
        private DeviceStatusModel status = DeviceStatusModel.EMPTY;

        private Session(Player viewer, LivingEntity wearer, int defaultTab) {
            this.viewer = viewer;
            this.wearer = wearer;
            this.selectedTab = defaultTab;
            refreshSnapshot();
        }

        private void serverTick() {
            if (!DeviceHubHost.canConfigure(viewer, wearer)) {
                viewer.closeContainer();
                return;
            }
            refreshSnapshot();
        }

        private void refreshSnapshot() {
            if (!(viewer instanceof ServerPlayer serverPlayer)) return;
            int mask = 0;
            for (int t = 0; t < TAB_COUNT; t++) {
                if (!findDevice(t).isEmpty()) mask |= (1 << t);
            }
            if ((mask & (1 << selectedTab)) == 0) {
                for (int t = 0; t < TAB_COUNT; t++) {
                    if ((mask & (1 << t)) != 0) {
                        selectedTab = t;
                        break;
                    }
                }
            }
            tabMask = mask;
            var deviceStack = findDevice(selectedTab);
            if (deviceStack.isEmpty()) {
                status = DeviceStatusModel.EMPTY;
            } else if (selectedTab == TAB_RAILGUN) {
                status = DeviceStatusModel.fromRailgunStack(deviceStack, serverPlayer, selectedModuleIndex);
            } else {
                status = DeviceStatusModel.fromArmorStack(deviceStack, wearer, selectedModuleIndex);
            }
            selectedModuleIndex = status.selectedModuleIndex();
        }

        private CompoundTag writeState() {
            refreshSnapshot();
            return writeStatusTag(selectedTab, tabMask, status);
        }

        private void handleAction(int action, int value) {
            switch (action) {
                case ACTION_SELECT_TAB -> selectTab(value);
                case ACTION_TOGGLE_MODULE -> toggleModule(value);
                case ACTION_TOGGLE_TERRAIN -> toggleRailgunTerrain();
                case ACTION_TOGGLE_PVP -> toggleRailgunPvp();
                case ACTION_SELECT_MODULE -> selectModule(value);
                case ACTION_CYCLE_MODULE_CONFIG -> cycleSelectedModuleConfig(value);
                case ACTION_TOGGLE_SOUND -> toggleRailgunSound();
                case ACTION_TOGGLE_CHAIN_DAMAGE -> toggleRailgunChainDamage();
                case ACTION_CYCLE_EXECUTION_MODE -> cycleRailgunExecutionMode();
                case ACTION_TOGGLE_CHARGED_SPLASH -> toggleRailgunChargedSplash();
                case ACTION_TOGGLE_EHV_BEAM -> toggleRailgunEhvBeam();
            }
        }

        public void selectTab(int tab) {
            if (tab >= 0 && tab < TAB_COUNT) {
                if (selectedTab != tab) selectedModuleIndex = -1;
                selectedTab = tab;
            }
        }

        public void selectModule(int moduleIndex) {
            if (moduleIndex >= 0) {
                selectedModuleIndex = selectedTab == TAB_RAILGUN && selectedModuleIndex == moduleIndex
                        ? -1 : moduleIndex;
            }
        }

        public void toggleModule(int moduleIndex) {
            if (!(viewer instanceof ServerPlayer player)) return;
            var deviceStack = findDevice(selectedTab);
            if (deviceStack.isEmpty() || selectedTab == TAB_RAILGUN) return;
            var submodules = CelestweaveArmorState.collectSubmodules(deviceStack, player.registryAccess());
            if (moduleIndex < 0 || moduleIndex >= submodules.size()) return;
            var sub = submodules.get(moduleIndex);
            boolean current = CelestweaveArmorState.isSubmoduleEnabled(deviceStack, sub);
            CelestweaveArmorState.setSubmoduleEnabled(deviceStack, sub, !current);
            if (current && PhaseLockSubmodule.INSTANCE.id().equals(sub.id())
                    && wearer instanceof ServerPlayer wearerPlayer) {
                PhaseLockService.release(wearerPlayer);
            }
        }

        public void toggleRailgunTerrain() {
            if (!AE2LTCommonConfig.railgunTerrainDestructionEnabled()) return;
            var railgun = findDevice(TAB_RAILGUN);
            if (railgun.isEmpty()) return;
            var s = railgun.getOrDefault(ModDataComponents.RAILGUN_SETTINGS.get(), RailgunSettings.DEFAULT);
            railgun.set(ModDataComponents.RAILGUN_SETTINGS.get(), s.withTerrain(!s.terrainDestruction()));
        }

        public void toggleRailgunPvp() {
            var railgun = findDevice(TAB_RAILGUN);
            if (railgun.isEmpty()) return;
            var s = railgun.getOrDefault(ModDataComponents.RAILGUN_SETTINGS.get(), RailgunSettings.DEFAULT);
            railgun.set(ModDataComponents.RAILGUN_SETTINGS.get(), s.withPvp(!s.pvp()));
        }

        public void toggleRailgunSound() {
            var railgun = findDevice(TAB_RAILGUN);
            if (railgun.isEmpty()) return;
            var s = railgun.getOrDefault(ModDataComponents.RAILGUN_SETTINGS.get(), RailgunSettings.DEFAULT);
            railgun.set(ModDataComponents.RAILGUN_SETTINGS.get(), s.withSound(!s.soundEnabled()));
        }

        public void toggleRailgunChainDamage() {
            var railgun = findDevice(TAB_RAILGUN);
            if (railgun.isEmpty()) return;
            var s = railgun.getOrDefault(ModDataComponents.RAILGUN_SETTINGS.get(), RailgunSettings.DEFAULT);
            railgun.set(ModDataComponents.RAILGUN_SETTINGS.get(), s.withChainDamage(!s.chainDamage()));
        }

        public void cycleRailgunExecutionMode() {
            var railgun = findDevice(TAB_RAILGUN);
            if (railgun.isEmpty()) return;
            var s = railgun.getOrDefault(ModDataComponents.RAILGUN_SETTINGS.get(), RailgunSettings.DEFAULT);
            var modules = RailgunModuleStorage.entryData(railgun);
            var mode = modules.hasMultidimensionalExecution()
                    ? s.executionMode().forMultidimensional() : s.executionMode();
            var next = mode.next(modules.hasOverloadExecution() && !modules.hasMultidimensionalExecution());
            railgun.set(ModDataComponents.RAILGUN_SETTINGS.get(), s.withExecutionMode(next));
            if (s.executionMode() == RailgunExecutionMode.PERCENTAGE || next == RailgunExecutionMode.PERCENTAGE) {
                OverloadExecutionService.clearTrackedTargets(railgun);
            }
        }

        public void toggleRailgunEhvBeam() {
            var railgun = findDevice(TAB_RAILGUN);
            if (railgun.isEmpty() || !RailgunModuleStorage.entryData(railgun).hasEhvBeam()) return;
            var settings = railgun.getOrDefault(ModDataComponents.RAILGUN_SETTINGS.get(), RailgunSettings.DEFAULT);
            railgun.set(ModDataComponents.RAILGUN_SETTINGS.get(), settings.withEhvBeam(!settings.ehvBeamEnabled()));
        }

        public void toggleRailgunChargedSplash() {
            var railgun = findDevice(TAB_RAILGUN);
            if (railgun.isEmpty()) return;
            var s = railgun.getOrDefault(ModDataComponents.RAILGUN_SETTINGS.get(), RailgunSettings.DEFAULT);
            railgun.set(ModDataComponents.RAILGUN_SETTINGS.get(), s.withChargedSplash(!s.chargedSplash()));
        }

        public void cycleSelectedModuleConfig(int optionIndex) {
            if (!(viewer instanceof ServerPlayer player)) return;
            var deviceStack = findDevice(selectedTab);
            if (deviceStack.isEmpty() || selectedTab == TAB_RAILGUN) return;
            var submodules = CelestweaveArmorState.collectSubmodules(deviceStack, player.registryAccess());
            if (selectedModuleIndex < 0 || selectedModuleIndex >= submodules.size()) return;
            var submodule = submodules.get(selectedModuleIndex);
            var configs = submodule.getConfigs(deviceStack);
            if (optionIndex < 0 || optionIndex >= configs.size()) return;
            var config = configs.get(optionIndex);
            var next = config.nextValue();
            if (next == null) return;
            submodule.setConfig(deviceStack, config.key(), next);
            if (!(wearer instanceof ServerPlayer wearerPlayer)) return;
            if ("flight_inertia".equals(config.key())
                    || FlightSpeedOption.CONFIG_KEY.equals(config.key())
                    || PhaseFlightSubmodule.PHASE_MODE_CONFIG_KEY.equals(config.key())
                    || PhaseLockSubmodule.FLIGHT_LOCK_CONFIG_KEY.equals(config.key())) {
                CelestweaveArmorState.syncFlightSettingsToClient(wearerPlayer);
            }
            if (PhaseLockSubmodule.BLOCK_EXTERNAL_FORCES_CONFIG_KEY.equals(config.key())
                    || PhaseLockSubmodule.BLOCK_EXTERNAL_TELEPORTS_CONFIG_KEY.equals(config.key())) {
                CelestweaveArmorState.syncPhaseLockProtectionToClient(wearerPlayer, deviceStack);
            }
            if (PhaseLockSubmodule.ARMOR_LOCK_CONFIG_KEY.equals(config.key())
                    && !PhaseLockSubmodule.isArmorLockEnabled(deviceStack)) {
                PhaseLockService.release(wearerPlayer);
            }
        }

        private ItemStack findDevice(int tab) {
            if (!DeviceHubHost.canConfigure(viewer, wearer)) return ItemStack.EMPTY;
            return switch (tab) {
                case TAB_HELMET -> CelestweaveEquipmentAccess.findArmor(wearer, EquipmentSlot.HEAD);
                case TAB_CHESTPLATE -> CelestweaveEquipmentAccess.findArmor(wearer, EquipmentSlot.CHEST);
                case TAB_LEGGINGS -> CelestweaveEquipmentAccess.findArmor(wearer, EquipmentSlot.LEGS);
                case TAB_BOOTS -> CelestweaveEquipmentAccess.findArmor(wearer, EquipmentSlot.FEET);
                case TAB_RAILGUN -> findRailgun(wearer);
                default -> ItemStack.EMPTY;
            };
        }

        private static ItemStack findRailgun(LivingEntity entity) {
            var main = entity.getMainHandItem();
            if (main.getItem() instanceof ElectromagneticRailgunItem) return main;
            var off = entity.getOffhandItem();
            return off.getItem() instanceof ElectromagneticRailgunItem ? off : ItemStack.EMPTY;
        }
    }

    /** Client-only LDLib tree; never loaded on a dedicated server. */
    private static final class Client {
        private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
                AE2LightningTech.MODID, "textures/gui/armor_settings_gui.png");
        private static final ResourceLocation CHECKBOX_TEXTURE = ResourceLocation.fromNamespaceAndPath(
                "ae2", "textures/guis/checkbox.png");
        private static final LdlibStyleSprite ATLAS = new LdlibStyleSprite(TEXTURE, 256, 256);
        private static final LdlibStyleSprite CHECKBOX_ATLAS = new LdlibStyleSprite(CHECKBOX_TEXTURE, 64, 64);

        private static final int GUI_WIDTH = 176;
        private static final int GUI_HEIGHT = 223;
        private static final int TEXT_ON_DARK_BG = 0xFFFFFFFF;
        private static final int ROW_HOVER = 0x304D4D67;
        private static final int ROW_SELECTED = 0x404D4D67;
        private static final int ROW_DIVIDER = 0xFF878DA4;
        private static final int BUTTON_BORDER = 0xFF4D5268;
        private static final int BUTTON_BORDER_HOVER = 0xFF8C96B3;
        private static final int BUTTON_DISABLED = 0xFF6B7086;
        private static final int BUTTON_FILL = 0xFF69708A;
        private static final int BUTTON_FILL_HOVER = 0xFF7B849F;
        private static final int BUTTON_FILL_DISABLED = 0xFF7D839B;
        private static final int BUTTON_TEXT = TEXT_ON_DARK_BG;

        private static final int TAB_WIDTH = 31;
        private static final int TAB_HEIGHT = 25;
        private static final int TAB_ICON_SIZE = 16;
        private static final int TAB_ACTIVE_SRC_Y = 225;
        private static final int TAB_ACTIVE_H = 26;
        private static final int[] TAB_X = {0, 31, 62, 93, 145};
        private static final int[] TAB_ACTIVE_SRC_X = {0, 31, 62, 93, 145};

        private static final int STATUS_X = 12;
        private static final int STATUS_Y = 36;
        private static final int STATUS_ICON_X = 13;
        private static final int STATUS_ICON_Y = 42;
        private static final int STATUS_TEXT_X = 34;
        private static final int STATUS_NAME_Y = 40;
        private static final int STATUS_LINE_Y = 53;
        private static final int STATUS_RIGHT = 166;

        private static final int MODULE_HEADER_X = 12;
        private static final int MODULE_HEADER_Y = 69;
        private static final int MODULE_LIST_X = 19;
        private static final int MODULE_LIST_Y = 83;
        private static final int MODULE_LIST_RIGHT = 166;
        private static final int MODULE_ROW_H = 14;
        private static final int MODULE_VISIBLE_ROWS = 4;
        private static final int MODULE_CHECKBOX_X = 142;

        private static final int SCROLL_X = 10;
        private static final int SCROLL_Y = 83;
        private static final int SCROLL_H = 56;
        private static final int SCROLL_SRC_X = 180;
        private static final int SCROLL_SRC_Y = 0;
        private static final int SCROLL_HOVER_SRC_Y = 17;
        private static final int SCROLL_SRC_W = 7;
        private static final int SCROLL_SRC_H = 15;
        private static final int SCROLL_HOVER_SRC_H = 14;

        private static final int CONFIG_X = 12;
        private static final int CONFIG_ROW_X = MODULE_LIST_X;
        private static final int CONFIG_HEADER_Y = 144;
        private static final int CONFIG_Y = 160;
        private static final int CONFIG_BUTTON_X = 124;
        private static final int CONFIG_BUTTON_W = 40;
        private static final int CONFIG_BUTTON_H = 12;
        private static final int CONFIG_ROW_H = 16;
        private static final int CONFIG_VISIBLE_ROWS = 3;
        private static final int CONFIG_SCROLL_Y = CONFIG_Y;
        private static final int CONFIG_SCROLL_H = 46;

        private static final int RAILGUN_SETTING_COUNT = 7;
        private static final int RAILGUN_SETTING_TERRAIN = 0;
        private static final int RAILGUN_SETTING_PVP = 1;
        private static final int RAILGUN_SETTING_SOUND = 2;
        private static final int RAILGUN_SETTING_CHAIN_DAMAGE = 3;
        private static final int RAILGUN_SETTING_CHARGED_SPLASH = 4;
        private static final int RAILGUN_SETTING_EXECUTION_MODE = 5;
        private static final int RAILGUN_SETTING_EHV_BEAM = 6;

        private static final int CHECKBOX_WIDTH = 22;
        private static final int CHECKBOX_HEIGHT = 12;
        private static final int CHECKBOX_OFF_SRC_Y = 28;
        private static final int CHECKBOX_ON_SRC_Y = 40;

        private static final IGuiTexture CHECKBOX_OFF = CHECKBOX_ATLAS.slice(0, CHECKBOX_OFF_SRC_Y,
                CHECKBOX_WIDTH, CHECKBOX_HEIGHT);
        private static final IGuiTexture CHECKBOX_ON = CHECKBOX_ATLAS.slice(0, CHECKBOX_ON_SRC_Y,
                CHECKBOX_WIDTH, CHECKBOX_HEIGHT);
        private static final IGuiTexture THUMB = ATLAS.slice(SCROLL_SRC_X, SCROLL_SRC_Y, SCROLL_SRC_W, SCROLL_SRC_H);
        private static final IGuiTexture THUMB_HOVER = ATLAS.fixedSlice(
                SCROLL_SRC_X, SCROLL_HOVER_SRC_Y, SCROLL_SRC_W, SCROLL_HOVER_SRC_H);

        private static final String[] TAB_LABEL_KEYS = {
                "ae2lt.device_hub.tab.helmet",
                "ae2lt.device_hub.tab.chestplate",
                "ae2lt.device_hub.tab.leggings",
                "ae2lt.device_hub.tab.boots",
                "ae2lt.device_hub.tab.railgun"
        };
        private static final String[] TAB_REQUIRED_KEYS = {
                "ae2lt.device_hub.tab.required.helmet",
                "ae2lt.device_hub.tab.required.chestplate",
                "ae2lt.device_hub.tab.required.leggings",
                "ae2lt.device_hub.tab.required.boots",
                "ae2lt.device_hub.tab.required.railgun"
        };

        private final MachineUiBuilder ui;
        private final Player viewer;
        private final int targetEntityId;
        private final SyncedValue<Tag> syncedState;
        private final List<Button> tabButtons = new ArrayList<>(TAB_COUNT);
        private final DeviceHubList<ModuleEntry> moduleRows;
        private final DeviceHubList<ConfigEntry> configRows;
        private final Label noDevice;
        private final UIElement devicePanel;
        private final Label deviceName;
        private final Label statusLine;
        private final Label moduleHeader;
        private final Label configHeader;
        private SyncedState state = SyncedState.EMPTY;
        private Tag lastTag;
        private List<ModuleEntry> moduleEntries = List.of();
        private List<ConfigEntry> configEntries = List.of();
        private int lastConfigTab = -1;
        private int lastConfigModule = -1;

        private Client(MachineUiBuilder ui, Player viewer, int targetEntityId, SyncedValue<Tag> syncedState) {
            this.ui = ui;
            this.viewer = viewer;
            this.targetEntityId = targetEntityId;
            this.syncedState = syncedState;

            var page = ui.mainPage();
            page.style(s -> s.background(ATLAS.slice(0, 0, GUI_WIDTH, GUI_HEIGHT)));
            ui.root().setFocusable(true);
            ui.root().addEventListener(UIEvents.KEY_DOWN, event -> {
                switch (event.keyCode) {
                    case GLFW.GLFW_KEY_TAB -> cycleTab(event.isShiftDown() ? -1 : 1);
                    case GLFW.GLFW_KEY_LEFT -> cycleTab(-1);
                    case GLFW.GLFW_KEY_RIGHT -> cycleTab(1);
                    default -> { return; }
                }
                event.stopPropagation();
            }, true);

            if (targetEntityId >= 0) {
                var wearer = equipmentWearer();
                var title = wearer == null ? Component.translatable("gui.ae2lt.device_hub")
                        : Component.translatable("gui.ae2lt.device_hub.entity", wearer.getDisplayName());
                var font = Minecraft.getInstance().font;
                var entityTitle = label(Component.literal(FittingText.withEllipsis(font, title.getString(), GUI_WIDTH)),
                        TEXT_ON_DARK_BG);
                entityTitle.textStyle(s -> s.textShadow(true));
                ui.place(entityTitle, 0, -12, GUI_WIDTH, 9);
            }

            for (int i = 0; i < TAB_COUNT; i++) {
                ui.place(buildTab(i), TAB_X[i], 0, TAB_WIDTH, TAB_HEIGHT);
            }

            noDevice = label(Component.translatable("ae2lt.device_hub.no_device"), TEXT_ON_DARK_BG);
            ui.place(noDevice, STATUS_X, STATUS_Y + 9, STATUS_RIGHT - STATUS_X, 9);

            devicePanel = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
            ui.place(devicePanel, 0, 0, GUI_WIDTH, GUI_HEIGHT);
            devicePanel.addChild(at(LdlibScreens.unadornedItemIcon(this::selectedDeviceStack),
                    STATUS_ICON_X, STATUS_ICON_Y, 16, 16));
            deviceName = at(label(Component.empty(), TEXT_ON_DARK_BG),
                    STATUS_TEXT_X, STATUS_NAME_Y, STATUS_RIGHT - STATUS_TEXT_X, 9);
            statusLine = at(label(Component.empty(), TEXT_ON_DARK_BG),
                    STATUS_TEXT_X, STATUS_LINE_Y, STATUS_RIGHT - STATUS_TEXT_X, 9);
            devicePanel.addChildren(deviceName, statusLine);

            moduleHeader = at(label(Component.translatable("ae2lt.device_hub.modules"),
                            AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR)),
                    MODULE_HEADER_X, MODULE_HEADER_Y, STATUS_RIGHT - MODULE_HEADER_X, 9);
            devicePanel.addChild(moduleHeader);

            moduleRows = new DeviceHubList<>(MODULE_ROW_H, MODULE_VISIBLE_ROWS,
                    new Rect2i(MODULE_LIST_X - 1 - 8, MODULE_LIST_Y - 1 - 78,
                            MODULE_LIST_RIGHT - MODULE_LIST_X + 1, MODULE_ROW_H * MODULE_VISIBLE_ROWS),
                    new Rect2i(SCROLL_X - 8, SCROLL_Y - 78, SCROLL_SRC_W, SCROLL_H),
                    SCROLL_SRC_H, THUMB, THUMB_HOVER, this::moduleRow);
            configRows = new DeviceHubList<>(CONFIG_ROW_H, CONFIG_VISIBLE_ROWS,
                    new Rect2i(CONFIG_ROW_X - 8, CONFIG_Y - 2 - CONFIG_HEADER_Y,
                            CONFIG_BUTTON_X + CONFIG_BUTTON_W + 1 - CONFIG_ROW_X,
                            CONFIG_ROW_H * CONFIG_VISIBLE_ROWS),
                    new Rect2i(SCROLL_X - 8, CONFIG_SCROLL_Y - CONFIG_HEADER_Y, SCROLL_SRC_W, CONFIG_SCROLL_H),
                    SCROLL_SRC_H, THUMB, THUMB_HOVER, this::configRow);
            configHeader = at(label(Component.empty(), AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR)),
                    CONFIG_X - 8, 0, STATUS_RIGHT - CONFIG_X, 9);
            configRows.addChild(configHeader);

            devicePanel.addChild(at(moduleRows, 8, 78, 161, 65));
            devicePanel.addChild(at(configRows, 8, CONFIG_HEADER_Y, 168, GUI_HEIGHT - CONFIG_HEADER_Y + 1));

            ui.onFrame(this::refresh);
        }

        private ClientSnapshot snapshot() {
            return new ClientSnapshot(targetEntityId >= 0, equipmentWearer(), state);
        }

        private UIElement buildTab(int tab) {
            var element = new UIElement().setOverflowVisible(true);
            element.style(style -> style.background(either(() -> tab == state.selectedTab(),
                    ATLAS.fixedSlice(TAB_ACTIVE_SRC_X[tab], TAB_ACTIVE_SRC_Y, TAB_WIDTH, TAB_ACTIVE_H),
                    IGuiTexture.EMPTY)));
            var button = new Button().noText();
            tabButtons.add(button);
            button.buttonStyle(style -> style.baseTexture(IGuiTexture.EMPTY)
                    .hoverTexture(IGuiTexture.EMPTY).pressedTexture(IGuiTexture.EMPTY));
            button.addChild(at(LdlibScreens.unadornedItemIcon(() -> tabDisplayStack(tab)),
                    (TAB_WIDTH - TAB_ICON_SIZE) / 2, 5, TAB_ICON_SIZE, TAB_ICON_SIZE));
            button.setOnClick(event -> sendAction(ACTION_SELECT_TAB, tab));
            element.addChild(at(button, 0, 0, TAB_WIDTH, TAB_HEIGHT));
            LdlibScreens.itemTooltip(element, () -> (state.tabAvailability() & (1 << tab)) != 0
                    ? tabStack(tab) : ItemStack.EMPTY);
            LdlibScreens.tooltip(element, () -> {
                boolean available = (state.tabAvailability() & (1 << tab)) != 0;
                return !available || tabStack(tab).isEmpty()
                        ? List.of(Component.translatable(available ? TAB_LABEL_KEYS[tab] : TAB_REQUIRED_KEYS[tab]))
                        : List.of();
            });
            return element;
        }

        private void refresh() {
            Tag raw = syncedState.get();
            if (raw != null && raw.equals(lastTag)) return;
            lastTag = raw == null ? null : raw.copy();
            state = readStatusTag(raw);

            int selectedTab = state.selectedTab();
            int availability = state.tabAvailability();
            for (int i = 0; i < TAB_COUNT; i++) {
                tabButtons.get(i).setActive((availability & (1 << i)) != 0 && i != selectedTab);
            }

            boolean railgunTab = selectedTab == TAB_RAILGUN;
            resetConfigScrollWhenSelectionChanges(selectedTab, railgunTab ? -1 : state.selectedModuleIndex());

            boolean hasDevice = (availability & (1 << selectedTab)) != 0;
            noDevice.setDisplay(!hasDevice);
            devicePanel.setDisplay(hasDevice);
            if (!hasDevice) return;

            var font = Minecraft.getInstance().font;
            int headerColor = AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
            moduleHeader.textStyle(style -> style.textColor(headerColor));
            configHeader.textStyle(style -> style.textColor(headerColor));
            String name = state.deviceName();
            deviceName.setText(Component.literal(FittingText.withEllipsis(font, name, STATUS_RIGHT - STATUS_TEXT_X)));
            deviceName.setDisplay(!name.isEmpty());
            statusLine.setText(Component.translatable("ae2lt.device_hub.status.line", statusText(railgunTab)));

            updateModuleRows(railgunTab);
            configHeader.setText(Component.translatable(railgunTab
                    ? "ae2lt.device_hub.settings"
                    : "ae2lt.celestweave.screen.module_options"));
            updateConfigRows(railgunTab);
        }

        private void updateModuleRows(boolean railgunTab) {
            var keys = state.moduleNameKeys();
            var counts = state.moduleCounts();
            var flags = state.moduleEnabled();
            var items = new ArrayList<ModuleEntry>(keys.size());
            for (int index = 0; index < keys.size(); index++) {
                int count = index < counts.size() ? counts.get(index) : 1;
                boolean enabled = index < flags.size() && flags.get(index);
                items.add(new ModuleEntry(index, keys.get(index), count, enabled, !railgunTab));
            }
            if (!items.equals(moduleEntries)) {
                moduleEntries = List.copyOf(items);
                moduleRows.setItems(moduleEntries);
            }
        }

        private void updateConfigRows(boolean railgunTab) {
            int count = configCount();
            var items = new ArrayList<ConfigEntry>(count);
            for (int index = 0; index < count; index++) {
                if (railgunTab) {
                    boolean checkbox = index != RAILGUN_SETTING_EXECUTION_MODE;
                    var value = checkbox ? Component.empty()
                            : Component.translatable(state.executionMode().translationKey());
                    items.add(new ConfigEntry(index, railgunSettingLabel(index), value, checkbox,
                            railgunSettingEnabled(index), true));
                } else {
                    items.add(new ConfigEntry(index, moduleConfigLabel(index),
                            Component.literal(state.moduleConfigValues().get(index)),
                            false, false, state.moduleConfigEditable().get(index)));
                }
            }
            if (!items.equals(configEntries)) {
                configEntries = List.copyOf(items);
                configRows.setItems(configEntries);
            }
            configRows.scrollerStyle(style -> style.verticalScrollDisplay(
                    railgunTab ? ScrollDisplay.ALWAYS : ScrollDisplay.AUTO));
        }

        private void bindRowAction(UIElement element, boolean config, int index, Runnable action) {
            element.setAllowHitTest(true);
            element.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                int tab = state.selectedTab();
                if (event.button != GLFW.GLFW_MOUSE_BUTTON_LEFT || tab != lastConfigTab
                        || (state.tabAvailability() & (1 << tab)) == 0
                        || index >= (config ? configCount() : state.moduleNameKeys().size())) return;
                if (config && tab != TAB_RAILGUN
                        && (lastConfigModule != state.selectedModuleIndex()
                                || !state.moduleConfigEditable().get(index))) return;
                action.run();
                UISoundUtils.playButtonClickSound();
                event.stopPropagation();
            });
        }

        private int configCount() {
            return state.selectedTab() == TAB_RAILGUN ? railgunSettingCount() : moduleConfigCount();
        }

        private int railgunSettingCount() {
            return state.hasEhvBeamModule() ? RAILGUN_SETTING_COUNT : RAILGUN_SETTING_COUNT - 1;
        }

        private int moduleConfigCount() {
            return Math.min(
                    Math.min(Math.min(state.moduleConfigKeys().size(), state.moduleConfigLabels().size()),
                            state.moduleConfigValues().size()),
                    state.moduleConfigEditable().size());
        }

        private Component statusText(boolean railgunTab) {
            if (!railgunTab) {
                return Component.translatable(DeviceHubDisplayRules.armorStatusKey(state.hasCore(), state.powered()));
            }
            return Component.translatable(state.powered()
                    ? "ae2lt.device_hub.status.normal" : "ae2lt.device_hub.status.unpowered");
        }

        private Component railgunSettingLabel(int settingIndex) {
            return switch (settingIndex) {
                case RAILGUN_SETTING_EHV_BEAM -> Component.translatable("ae2lt.railgun.config.ehv_beam");
                case RAILGUN_SETTING_TERRAIN -> Component.translatable("ae2lt.device_hub.setting.terrain");
                case RAILGUN_SETTING_PVP -> Component.translatable("ae2lt.device_hub.setting.pvp");
                case RAILGUN_SETTING_SOUND -> Component.translatable("ae2lt.device_hub.setting.sound");
                case RAILGUN_SETTING_CHAIN_DAMAGE -> Component.translatable("ae2lt.device_hub.setting.chain_damage");
                case RAILGUN_SETTING_CHARGED_SPLASH -> Component.translatable("ae2lt.railgun.config.charged_splash");
                case RAILGUN_SETTING_EXECUTION_MODE -> Component.translatable("ae2lt.railgun.config.overload_execution_mode");
                default -> Component.empty();
            };
        }

        private boolean railgunSettingEnabled(int settingIndex) {
            return switch (settingIndex) {
                case RAILGUN_SETTING_EHV_BEAM -> state.ehvBeamEnabled();
                case RAILGUN_SETTING_TERRAIN -> state.terrainDestruction();
                case RAILGUN_SETTING_PVP -> state.pvp();
                case RAILGUN_SETTING_SOUND -> state.soundEnabled();
                case RAILGUN_SETTING_CHAIN_DAMAGE -> state.chainDamage();
                case RAILGUN_SETTING_CHARGED_SPLASH -> state.chargedSplash();
                default -> false;
            };
        }

        private static int railgunSettingAction(int settingIndex) {
            return switch (settingIndex) {
                case RAILGUN_SETTING_EHV_BEAM -> ACTION_TOGGLE_EHV_BEAM;
                case RAILGUN_SETTING_TERRAIN -> ACTION_TOGGLE_TERRAIN;
                case RAILGUN_SETTING_PVP -> ACTION_TOGGLE_PVP;
                case RAILGUN_SETTING_SOUND -> ACTION_TOGGLE_SOUND;
                case RAILGUN_SETTING_CHAIN_DAMAGE -> ACTION_TOGGLE_CHAIN_DAMAGE;
                case RAILGUN_SETTING_CHARGED_SPLASH -> ACTION_TOGGLE_CHARGED_SPLASH;
                case RAILGUN_SETTING_EXECUTION_MODE -> ACTION_CYCLE_EXECUTION_MODE;
                default -> -1;
            };
        }

        private Component moduleConfigLabel(int index) {
            String key = state.moduleConfigKeys().get(index);
            if (key != null && !key.isBlank()) {
                return Component.translatable("ae2lt.celestweave.config." + key);
            }
            return Component.literal(state.moduleConfigLabels().get(index));
        }

        private static Component moduleName(String nameKey, int count) {
            var name = Component.translatable(nameKey);
            return count > 1 ? Component.translatable("ae2lt.device_hub.module.counted", name, count) : name;
        }

        private void resetConfigScrollWhenSelectionChanges(int selectedTab, int selectedModule) {
            if (selectedTab == lastConfigTab && selectedModule == lastConfigModule) return;
            lastConfigTab = selectedTab;
            lastConfigModule = selectedModule;
            configRows.scrollToTop();
        }

        private void cycleTab(int dir) {
            int current = state.selectedTab();
            int tabMask = state.tabAvailability();
            for (int attempt = 0; attempt < TAB_COUNT; attempt++) {
                current = (current + dir + TAB_COUNT) % TAB_COUNT;
                if ((tabMask & (1 << current)) != 0) {
                    sendAction(ACTION_SELECT_TAB, current);
                    UISoundUtils.playButtonClickSound();
                    return;
                }
            }
        }

        private void sendAction(int action, int value) {
            var data = new CompoundTag();
            data.putInt("action", action);
            data.putInt("value", value);
            ui.root().sendMessage("action", data);
        }

        private @Nullable LivingEntity equipmentWearer() {
            if (targetEntityId < 0) return viewer;
            return viewer.level().getEntity(targetEntityId) instanceof LivingEntity target ? target : null;
        }

        private ItemStack selectedDeviceStack() {
            return tabStack(state.selectedTab());
        }

        private ItemStack tabDisplayStack(int tab) {
            var equipped = tabStack(tab);
            return equipped.isEmpty() ? defaultTabStack(tab) : equipped;
        }

        private static ItemStack defaultTabStack(int tab) {
            return switch (tab) {
                case TAB_HELMET -> new ItemStack(ModItems.CELESTWEAVE_OCULUS.get());
                case TAB_CHESTPLATE -> new ItemStack(ModItems.CELESTWEAVE_CORE.get());
                case TAB_LEGGINGS -> new ItemStack(ModItems.CELESTWEAVE_CONDUIT.get());
                case TAB_BOOTS -> new ItemStack(ModItems.CELESTWEAVE_STRIDE.get());
                case TAB_RAILGUN -> new ItemStack(ModItems.ELECTROMAGNETIC_RAILGUN.get());
                default -> ItemStack.EMPTY;
            };
        }

        private ItemStack tabStack(int tab) {
            var entity = equipmentWearer();
            if (entity == null) return ItemStack.EMPTY;
            return switch (tab) {
                case TAB_HELMET -> armorStack(entity, EquipmentSlot.HEAD);
                case TAB_CHESTPLATE -> armorStack(entity, EquipmentSlot.CHEST);
                case TAB_LEGGINGS -> armorStack(entity, EquipmentSlot.LEGS);
                case TAB_BOOTS -> armorStack(entity, EquipmentSlot.FEET);
                case TAB_RAILGUN -> railgunStack(entity);
                default -> ItemStack.EMPTY;
            };
        }

        private static ItemStack armorStack(LivingEntity entity, EquipmentSlot slot) {
            var stack = entity.getItemBySlot(slot);
            return stack.getItem() instanceof BaseCelestweaveArmorItem ? stack : ItemStack.EMPTY;
        }

        private static ItemStack railgunStack(LivingEntity entity) {
            var main = entity.getMainHandItem();
            if (main.getItem() instanceof ElectromagneticRailgunItem) return main;
            var off = entity.getOffhandItem();
            return off.getItem() instanceof ElectromagneticRailgunItem ? off : ItemStack.EMPTY;
        }

        private static Label label(Component text, int color) {
            var label = LdlibScreens.label(text, color);
            label.setAllowHitTest(false);
            label.textStyle(style -> style.textWrap(TextWrap.NONE));
            return label;
        }

        private static UIElement checkbox(boolean on) {
            return new UIElement().setAllowHitTest(false)
                    .style(style -> style.background(on ? CHECKBOX_ON : CHECKBOX_OFF));
        }

        private static IGuiTexture valueButton(int border, int fill) {
            return (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                int buttonX = (int) x;
                int buttonY = (int) y;
                graphics.fill(buttonX - 1, buttonY - 1,
                        buttonX + CONFIG_BUTTON_W + 1, buttonY + CONFIG_BUTTON_H + 1, border);
                graphics.fill(buttonX, buttonY, buttonX + CONFIG_BUTTON_W, buttonY + CONFIG_BUTTON_H, fill);
            };
        }

        private static UIElement unboundedLabel(Component text) {
            return new UIElement().setAllowHitTest(false).style(style -> style.overflowVisible(true).background(
                    (graphics, mouseX, mouseY, x, y, width, height, ticks) ->
                            LDLibFonts.drawText(graphics, Minecraft.getInstance().font,
                                    text.getVisualOrderText(), x, y, TEXT_ON_DARK_BG, false)));
        }

        private UIElement moduleRow(ModuleEntry entry) {
            var font = Minecraft.getInstance().font;
            var element = new UIElement();
            element.layout(l -> l.widthPercent(100).height(MODULE_ROW_H + 1));
            element.style(style -> style.overflowVisible(true));
            var toggle = entry.showToggle() ? checkbox(entry.enabled()) : null;
            var band = new UIElement().setAllowHitTest(false);
            band.style(style -> style.background(either(() -> entry.index() == state.selectedModuleIndex(),
                    LdlibScreens.solid(() -> ROW_SELECTED),
                    either(() -> element.isHover() || toggle != null && toggle.isHover(),
                            LdlibScreens.solid(() -> ROW_HOVER), IGuiTexture.EMPTY))));
            int rowWidth = MODULE_LIST_RIGHT - MODULE_LIST_X + 1;
            element.addChild(at(band, 0, 0, rowWidth, MODULE_ROW_H));
            int nameWidth = entry.showToggle() ? MODULE_CHECKBOX_X - MODULE_LIST_X - 6 : MODULE_LIST_RIGHT - MODULE_LIST_X;
            var name = unboundedLabel(Component.literal(FittingText.withEllipsis(
                    font, moduleName(entry.nameKey(), entry.count()).getString(), nameWidth)));
            element.addChild(at(name, 1, 3, nameWidth, 9));
            if (toggle != null) {
                bindRowAction(element, false, entry.index(), () -> sendAction(ACTION_SELECT_MODULE, entry.index()));
                bindRowAction(toggle, false, entry.index(), () -> sendAction(ACTION_TOGGLE_MODULE, entry.index()));
                element.addChild(at(toggle, MODULE_CHECKBOX_X - MODULE_LIST_X + 1, 2, CHECKBOX_WIDTH, CHECKBOX_HEIGHT));
            }
            var divider = new UIElement().setAllowHitTest(false);
            divider.style(style -> style.background(either(
                    () -> entry.index() + 1 < Math.min(moduleRows.getItemCount(), moduleRows.rowAtTop() + MODULE_VISIBLE_ROWS),
                    LdlibScreens.solid(() -> ROW_DIVIDER), IGuiTexture.EMPTY)));
            element.addChild(at(divider, 1, MODULE_ROW_H, rowWidth - 1, 1));
            return element;
        }

        private UIElement configRow(ConfigEntry entry) {
            var font = Minecraft.getInstance().font;
            var row = new UIElement();
            row.layout(l -> l.widthPercent(100).height(CONFIG_ROW_H));
            row.style(style -> style.overflowVisible(true));
            row.addChild(at(unboundedLabel(entry.label()), 0, 3, CONFIG_BUTTON_X - CONFIG_ROW_X - 2, 9));
            boolean railgun = state.selectedTab() == TAB_RAILGUN;
            Runnable configure = () -> sendAction(railgun ? railgunSettingAction(entry.index())
                    : ACTION_CYCLE_MODULE_CONFIG, railgun ? 0 : entry.index());

            if (entry.checkbox()) {
                var toggle = checkbox(entry.enabled());
                bindRowAction(toggle, true, entry.index(), configure);
                row.addChild(at(toggle, MODULE_CHECKBOX_X - CONFIG_ROW_X, 2, CHECKBOX_WIDTH, CHECKBOX_HEIGHT));
            } else {
                var button = new UIElement();
                if (entry.editable()) bindRowAction(button, true, entry.index(), configure);
                var idle = entry.editable() ? valueButton(BUTTON_BORDER, BUTTON_FILL)
                        : valueButton(BUTTON_DISABLED, BUTTON_FILL_DISABLED);
                var hover = entry.editable() ? valueButton(BUTTON_BORDER_HOVER, BUTTON_FILL_HOVER) : idle;
                button.style(style -> style.background(either(button::isHover, hover, idle)));
                String fitted = FittingText.withEllipsis(font, entry.value().getString(), CONFIG_BUTTON_W - 4);
                var valueText = Component.literal(fitted).getVisualOrderText();
                int textOffset = (CONFIG_BUTTON_W - font.width(fitted)) / 2;
                var value = new UIElement().setAllowHitTest(false).style(s -> s.background(
                        (graphics, mouseX, mouseY, x, y, width, height, ticks) ->
                                LDLibFonts.drawText(graphics, font, valueText,
                                        x + textOffset, y + 2,
                                        entry.editable() ? BUTTON_TEXT : TEXT_ON_DARK_BG, false)));
                button.addChild(at(value, 0, 0, CONFIG_BUTTON_W, CONFIG_BUTTON_H));
                row.addChild(at(button, CONFIG_BUTTON_X - CONFIG_ROW_X, 1,
                        CONFIG_BUTTON_W + 1, CONFIG_BUTTON_H + 1));
            }
            return row;
        }

        private record ModuleEntry(int index, String nameKey, int count, boolean enabled, boolean showToggle) {
        }

        private record ConfigEntry(int index, Component label, Component value, boolean checkbox, boolean enabled,
                boolean editable) {
        }
    }
}
