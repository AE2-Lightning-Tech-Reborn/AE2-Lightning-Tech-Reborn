package com.moakiee.ae2lt.client.tianshu;

import appeng.api.ids.AEComponents;
import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.me.common.TerminalSettingsScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEParts;
import appeng.menu.MenuOpener;
import appeng.menu.SlotSemantics;
import appeng.menu.locator.MenuLocators;
import com.moakiee.ae2lt.config.AE2LTClientConfig;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import com.moakiee.ae2lt.registry.ModItems;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Opt-in native UI probe in an isolated run directory; never packaged in the release jar. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class TianshuUploadAliasClientProbe {
    private static final BlockPos CABLE = new BlockPos(0, 100, 0);
    private static final String FIRST = "alias_probe:first", SECOND = "alias_probe:second";
    private static int phase, ticks, startupTicks;
    private static boolean done, wireless;
    private static volatile boolean pending;
    private static volatile Throwable serverFailure;
    private static TianshuUploadAliasEditScreen<?> editor;
    private static List<String> originalAliases;
    private static com.moakiee.ae2lt.config.TianshuUploadMatchMode originalMode;
    private static com.moakiee.ae2lt.config.TianshuUploadTrigger originalTrigger;
    private static TianshuPatternEncodingTermScreen<?> encodingScreen;
    private static int encodingPickerOpenings;
    private static boolean watchingEncoding, staleSnapshotInjected;
    private static String originalClipboard;
    private static net.minecraft.client.gui.screens.Screen heldRecipe;
    private static long craftingFailureMessages;
    private static ItemStack retainedFailurePattern = ItemStack.EMPTY;
    private static final StringBuilder report = new StringBuilder();

    @SubscribeEvent
    public static void screenOpening(ScreenEvent.Opening event) {
        if (watchingEncoding && event.getNewScreen() instanceof TianshuUploadTargetScreen<?>) {
            encodingPickerOpenings++;
        }
    }

    @SubscribeEvent
    public static void beforeRender(ScreenEvent.Render.Pre event) {
        if (!Boolean.getBoolean("ae2lt.uploadAliasClientProbe") || done) return;
        // Reproduce a late response to an older lookup between encoding and the fresh lookup.
        if (watchingEncoding && !staleSnapshotInjected && event.getScreen() == encodingScreen
                && encodingScreen.getMenu().tianshuMode == com.moakiee.ae2lt.logic.tianshu.terminal.TianshuEncodingMode.PROCESSING) {
            var menu = encodingScreen.getMenu();
            if (menu.hasTriggeredUploadAck()) {
                TianshuRecipeTransferContext.acceptEncodedPattern(menu, encodingScreen.firstEncodedPattern());
            }
            if (menu.hasTriggeredUploadAck()
                    && TianshuRecipeTransferContext.isEncodingResultReady(menu, encodingScreen.firstEncodedPattern())
                    && menu.requestUploadTargetsAfterEncoding() && !menu.hasFreshUploadTargetsAfterEncoding()) {
                menu.receiveUploadTargets(List.of(), menu.getUploadTargetRequestRevision());
                require(!menu.hasFreshUploadTargetsAfterEncoding(), "unsolicited snapshot cannot complete encoding lookup");
                staleSnapshotInjected = true;
            }
        }
    }

    private static boolean worldRequested;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.uploadAliasClientProbe") || done) return;
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        if (Boolean.getBoolean("ae2lt.uploadAliasGenerateWorld") && !worldRequested
                && mc.getOverlay() == null && (mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen
                    || mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen)) {
            worldRequested = true;
            var rules = new net.minecraft.world.level.GameRules();
            rules.getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("UploadAliases-" + System.currentTimeMillis(),
                    new net.minecraft.world.level.LevelSettings("Upload alias validation",
                            net.minecraft.world.level.GameType.CREATIVE, false, net.minecraft.world.Difficulty.PEACEFUL,
                            true, rules, net.minecraft.world.level.WorldDataConfiguration.DEFAULT),
                    new net.minecraft.world.level.levelgen.WorldOptions(0, false, false),
                    access -> access.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                            .getOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT).createWorldDimensions(),
                    mc.screen);
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) {
            if (++startupTicks % 100 == 0) System.out.println("ALIAS_QA_WAITING screen=" + (mc.screen == null ? "null" : mc.screen.getClass().getName()));
            if (startupTicks > 1800) finish(false, "Timed out before entering isolated QA world");
            return;
        }
        if (pending || ++ticks % 30 != 0) return;
        try {
            if (serverFailure != null) throw new AssertionError(serverFailure);
            switch (phase) {
                case 0 -> {
                    require(mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith("tianshu-upload-alias-client"), "isolated game directory");
                    Files.writeString(Path.of("upload-alias-probe.txt"), "TIANSHU_ALIAS_QA RUNNING\n");
                    originalAliases = List.copyOf(config().get());
                    originalMode = AE2LTClientConfig.uploadMatchMode();
                    originalTrigger = AE2LTClientConfig.uploadTrigger();
                    originalClipboard = mc.keyboardHandler.getClipboard();
                    AE2LTClientConfig.setUploadMatchMode(com.moakiee.ae2lt.config.TianshuUploadMatchMode.OFF);
                    mc.getWindow().setWindowed(1100, 800);
                    mc.options.guiScale().set(3);
                    mc.resizeDisplay();
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var level = player.serverLevel();
                        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                        player.getAbilities().flying = true;
                        player.onUpdateAbilities();
                        player.teleportTo(.5, 101, 2.5);
                        player.getInventory().setItem(0, ItemStack.EMPTY);
                        PartHelper.setPart(level, CABLE, null, player, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
                        PartHelper.setPart(level, CABLE, Direction.SOUTH, player, ModItems.TIANSHU_PATTERN_ENCODING_TERMINAL.get());
                        level.setBlockAndUpdate(CABLE.below(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
                        level.setBlockAndUpdate(CABLE.east(), AEBlocks.PATTERN_PROVIDER.block().defaultBlockState());
                        level.setBlockAndUpdate(CABLE.east(2), net.minecraft.world.level.block.Blocks.FURNACE.defaultBlockState());
                        var provider = (appeng.blockentity.crafting.PatternProviderBlockEntity) level.getBlockEntity(CABLE.east());
                        provider.getLogic().getPatternInv().clear();
                        level.setBlockAndUpdate(CABLE.north(), AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState());
                    });
                }
                case 1 -> server(TianshuUploadAliasClientProbe::openTerminal);
                case 2 -> exerciseEditor();
                case 3 -> exerciseAliasPicker();
                case 4 -> {
                    net.minecraft.client.Screenshot.grab(mc.gameDirectory, (wireless ? "wireless" : "wired") + "-alias-editor.png", mc.getMainRenderTarget(), ignored -> {});
                    var menu = (TianshuPatternEncodingTermMenu) editor.getMenu();
                    press(editor, "save");
                    require(mc.screen instanceof TianshuUploadAliasManagementScreen<?>, "save returns to list");
                    require(AE2LTClientConfig.findUploadAlias(FIRST) != null, "save persists alias");
                    exerciseClipboardAndMode();
                    exerciseRecords();
                    mc.screen.onClose();
                    require(mc.screen instanceof TianshuTerminalSettingsScreen<?>, "settings return path");
                    mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
                    mc.screen.children().stream().filter(c -> c instanceof appeng.client.gui.widgets.TabButton)
                            .map(c -> (Button) c).findFirst().orElseThrow().onPress();
                    require(mc.screen instanceof TianshuPatternEncodingTermScreen<?>, "terminal restored");
                    require(menu.slots.stream().anyMatch(s -> s.x >= 0), "terminal slots restored");
                    exerciseUploadReturn((TianshuPatternEncodingTermScreen<?>) mc.screen);
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var serverMenu = (TianshuPatternEncodingTermMenu) player.containerMenu;
                        require(serverMenu.uploadState == 0, "management never changes server upload state");
                        require(serverMenu.getSlots(SlotSemantics.ENCODED_PATTERN).stream().allMatch(s -> s.getItem().isEmpty()), "empty encoded slot unchanged");
                        var provider = (appeng.blockentity.crafting.PatternProviderBlockEntity) player.serverLevel().getBlockEntity(CABLE.east());
                        require(provider.getLogic().getPatternInv().isEmpty(), "management leaves provider empty");
                    });
                }
                case 5 -> server(() -> {
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    var menu = (TianshuPatternEncodingTermMenu) player.containerMenu;
                    var pattern = appeng.api.crafting.PatternDetailsHelper.encodeProcessingPattern(
                            List.of(new appeng.api.stacks.GenericStack(appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.IRON_INGOT), 1)),
                            List.of(new appeng.api.stacks.GenericStack(appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.GOLD_INGOT), 1)));
                    menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().set(pattern);
                    menu.broadcastChanges();
                });
                case 6 -> {
                    var terminal = (TianshuPatternEncodingTermScreen<?>) mc.screen;
                    require(!terminal.getMenu().getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().getItem().isEmpty(), "encoded pattern synchronized");
                    exerciseUploadReturn(terminal);
                }
                case 7 -> server(() -> {
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    var menu = (TianshuPatternEncodingTermMenu) player.containerMenu;
                    require(menu.uploadState == 0, "encoded pattern management never uploads");
                    require(!menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().getItem().isEmpty(), "encoded pattern retained after return");
                    var provider = (appeng.blockentity.crafting.PatternProviderBlockEntity) player.serverLevel().getBlockEntity(CABLE.east());
                    require(provider.getLogic().getPatternInv().isEmpty(), "provider untouched with encoded pattern");
                    menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().set(ItemStack.EMPTY);
                    menu.broadcastChanges();
                });
                case 8 -> server(() -> {
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    var menu = (TianshuPatternEncodingTermMenu) player.containerMenu;
                    var pattern = appeng.api.crafting.PatternDetailsHelper.encodeProcessingPattern(
                            List.of(new appeng.api.stacks.GenericStack(appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.IRON_INGOT), 1)),
                            List.of(new appeng.api.stacks.GenericStack(appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.GOLD_INGOT), 1)));
                    menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().set(pattern);
                    menu.sendUploadTargets(player);
                    menu.uploadTianshuPatternToTarget(player, menu.getUploadTargets().getFirst().group(), menu.getUploadTargetRequestRevision());
                    require(menu.uploadState == 1 && menu.canUndoUpload, "server upload creates player receipt");
                });
                case 9 -> {
                    var terminal = (TianshuPatternEncodingTermScreen<?>) mc.screen;
                    var button = terminal.terminalUi.getElementById("encodePattern");
                    require(button != null, "encodePattern LDLib element missing");
                    require(terminal.mouseClicked(button.getPositionX() + 2, button.getPositionY() + 2, 1),
                            "screen dispatches encode right click without re-encoding");
                    terminal.mouseReleased(button.getPositionX() + 2, button.getPositionY() + 2, 1);
                }
                case 10 -> server(() -> {
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    var menu = (TianshuPatternEncodingTermMenu) player.containerMenu;
                    var provider = (appeng.blockentity.crafting.PatternProviderBlockEntity) player.serverLevel().getBlockEntity(CABLE.east());
                    require(!menu.canUndoUpload && provider.getLogic().getPatternInv().isEmpty(), "right click undoes uploaded pattern");
                    require(!menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().getItem().isEmpty(), "paid pattern returned to terminal");
                    menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().set(ItemStack.EMPTY);
                    menu.broadcastChanges();
                });
                case 11 -> {
                    var terminal = (TianshuPatternEncodingTermScreen<?>) mc.screen;
                    switchScreen(terminal, new TianshuUploadAliasManagementScreen<>(terminal, "", ""));
                }
                case 12 -> {
                    net.minecraft.client.Screenshot.grab(mc.gameDirectory, (wireless ? "wireless" : "wired") + "-alias-management.png", mc.getMainRenderTarget(), ignored -> {});
                    var list = (TianshuUploadAliasManagementScreen<?>) mc.screen;
                    exerciseManagementScroll(list);
                    list.init(mc, 270, 190);
                    require((int) field(list, "listTop") + (int) field(list, "rows") * (int) field(list, "rowHeight") <= 170 - 105,
                            "narrow management list does not overlap footer");
                    require(control(list, "exportAliases").getPositionY() + 20 <= 190, "narrow clipboard controls remain reachable");
                    list.init(mc, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
                    list.onClose();
                    exerciseNormalViewerTransfer();
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var menu = (TianshuPatternEncodingTermMenu) player.containerMenu;
                        var pattern = appeng.api.crafting.PatternDetailsHelper.encodeProcessingPattern(
                                List.of(new appeng.api.stacks.GenericStack(appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.IRON_INGOT), 1)),
                                List.of(new appeng.api.stacks.GenericStack(appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.GOLD_INGOT), 1)));
                        menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().set(pattern);
                        menu.setMode(appeng.parts.encoding.EncodingMode.PROCESSING);
                        menu.getSlots(SlotSemantics.PROCESSING_INPUTS).forEach(slot -> slot.set(ItemStack.EMPTY));
                        menu.getSlots(SlotSemantics.PROCESSING_OUTPUTS).forEach(slot -> slot.set(ItemStack.EMPTY));
                        menu.getSlots(SlotSemantics.PROCESSING_INPUTS).getFirst().set(new ItemStack(net.minecraft.world.item.Items.IRON_INGOT));
                        menu.getSlots(SlotSemantics.PROCESSING_OUTPUTS).getFirst().set(new ItemStack(net.minecraft.world.item.Items.GOLD_INGOT));
                        menu.encode();
                        require(menu.triggeredUploadAck > 0, "real server encoding establishes automatic-upload ownership");
                        menu.broadcastChanges();
                    });
                }
                case 13 -> {
                    AE2LTClientConfig.setUploadMatchMode(com.moakiee.ae2lt.config.TianshuUploadMatchMode.SAVED_ALIAS);
                    openManualPicker();
                }
                case 14 -> {
                    require(mc.screen instanceof TianshuUploadTargetScreen<?>, "saved-only mode retains picker without explicit alias");
                    var picker = (TianshuUploadTargetScreen<?>) mc.screen;
                    net.minecraft.client.Screenshot.grab(mc.gameDirectory, (wireless ? "wireless" : "wired")
                            + "-upload-target.png", mc.getMainRenderTarget(), ignored -> {});
                    var source = control(picker, "field_search");
                    var alias = control(picker, "field_alias");
                    require(source.getPositionX() == picker.getGuiLeft() + 7 && source.getPositionY() == picker.getGuiTop() + 16
                            && alias.getPositionX() == picker.getGuiLeft() + 90 && alias.getPositionY() == picker.getGuiTop() + 16,
                            "upload target fields retain GUI-local coordinates");
                    require(!(boolean) field(picker, "awaitingUpload"), "machine guess alone does not auto upload in saved mode");
                    require(!picker.getMenu().getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().getItem().isEmpty(), "saved-only mode retains physical pattern");
                    picker.onClose();
                    AE2LTClientConfig.setUploadAlias(FIRST, "minecraft:furnace");
                    openManualPicker();
                }
                case 15 -> {
                    require(mc.screen instanceof TianshuUploadTargetScreen<?>, "visible fallback picker stays manual even with a saved match");
                    var picker = (TianshuUploadTargetScreen<?>) mc.screen;
                    require(!(boolean) field(picker, "awaitingUpload"), "visible picker never starts automatic uploads");
                    picker.onClose();
                    AE2LTClientConfig.removeUploadAlias(FIRST);
                    AE2LTClientConfig.setUploadMatchMode(com.moakiee.ae2lt.config.TianshuUploadMatchMode.ANY_MATCH);
                    openManualPicker();
                }
                case 16 -> {
                    require(mc.screen instanceof TianshuUploadTargetScreen<?>, "visible picker remains manual with a machine match");
                    mc.screen.onClose();
                    AE2LTClientConfig.setUploadMatchMode(com.moakiee.ae2lt.config.TianshuUploadMatchMode.OFF);
                }
                case 17 -> { }
                case 18 -> server(TianshuUploadAliasClientProbe::prepareEncoding);
                case 19 -> {
                    AE2LTClientConfig.setUploadAlias(FIRST, "minecraft:furnace");
                    clickEncode(com.moakiee.ae2lt.config.TianshuUploadMatchMode.SAVED_ALIAS);
                }
                case 20 -> {
                    assertSilentEncodingUpload();
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        ((TianshuPatternEncodingTermMenu) player.containerMenu).undoLastUpload();
                    });
                }
                case 21 -> {
                    AE2LTClientConfig.removeUploadAlias(FIRST);
                    clickEncode(com.moakiee.ae2lt.config.TianshuUploadMatchMode.ANY_MATCH);
                }
                case 22 -> {
                    assertSilentEncodingUpload();
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        ((TianshuPatternEncodingTermMenu) player.containerMenu).undoLastUpload();
                    });
                }
                case 23 -> clickEncode(com.moakiee.ae2lt.config.TianshuUploadMatchMode.SAVED_ALIAS);
                case 24 -> {
                    watchingEncoding = false;
                    require(mc.screen instanceof TianshuUploadTargetScreen<?>, "unmatched encoding opens manual picker");
                    require(encodingPickerOpenings == 1, "unmatched encoding opens picker once");
                    var picker = (TianshuUploadTargetScreen<?>) mc.screen;
                    require(!picker.getMenu().getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().getItem().isEmpty(),
                            "manual selection retains encoded pattern");
                    require(!(boolean) field(picker, "awaitingUpload"), "manual selection does not upload automatically");
                    picker.onClose();
                    AE2LTClientConfig.setUploadMatchMode(com.moakiee.ae2lt.config.TianshuUploadMatchMode.OFF);
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var menu = (TianshuPatternEncodingTermMenu) player.containerMenu;
                        menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().set(ItemStack.EMPTY);
                        menu.broadcastChanges();
                    });
                }
                case 25 -> exerciseNormalViewerTransfer();
                case 26 -> {
                    var terminal = (TianshuPatternEncodingTermScreen<?>) mc.screen;
                    require(TianshuRecipeTransferContext.snapshotFor(terminal.getMenu()).sourceKey().equals("minecraft:smelting"),
                            "actual viewer metadata is present before closing");
                    terminal.onClose();
                }
                case 27 -> server(TianshuUploadAliasClientProbe::openTerminal);
                case 28 -> {
                    var terminal = (TianshuPatternEncodingTermScreen<?>) mc.screen;
                    var restored = TianshuRecipeTransferContext.snapshotFor(terminal.getMenu());
                    require(restored.sourceKey().equals("minecraft:smelting"), "recipe source survives reopening");
                    require(restored.machineIds().contains("minecraft:furnace"), "machine metadata survives reopening");
                    terminal.getMenu().clear();
                }
                case 29 -> mc.screen.onClose();
                case 30 -> server(TianshuUploadAliasClientProbe::openTerminal);
                case 31 -> {
                    var terminal = (TianshuPatternEncodingTermScreen<?>) mc.screen;
                    require(TianshuRecipeTransferContext.snapshotFor(terminal.getMenu()).sourceKey().isEmpty(),
                            "cleared recipe metadata does not return after reopening");
                }
                case 32 -> server(() -> {
                    prepareEncoding();
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    var menu = (TianshuPatternEncodingTermMenu) player.containerMenu;
                    menu.setMode(appeng.parts.encoding.EncodingMode.CRAFTING);
                    menu.getSlots(SlotSemantics.CRAFTING_GRID).forEach(slot -> slot.set(ItemStack.EMPTY));
                    menu.getSlots(SlotSemantics.CRAFTING_GRID).getFirst().set(new ItemStack(net.minecraft.world.item.Items.OAK_LOG));
                    menu.broadcastChanges();
                });
                case 33 -> {
                    craftingFailureMessages = failureMessageCount();
                    clickEncode(com.moakiee.ae2lt.config.TianshuUploadMatchMode.OFF);
                }
                case 34 -> {
                    watchingEncoding = false;
                    require(mc.screen == encodingScreen && encodingPickerOpenings == 0, "crafting upload never opens provider picker");
                    require(encodingScreen.getMenu().uploadState == 3, "crafting upload without assembler fails");
                    require(!encodingScreen.firstEncodedPattern().isEmpty(), "failed crafting upload keeps encoded pattern");
                    require(failureMessageCount() == craftingFailureMessages + 1, "crafting failure appears once in chat");
                    report.append("Crafting upload failure -> chat + retained pattern: PASS\n");
                    server(TianshuUploadAliasClientProbe::prepareEncoding);
                }
                case 35 -> {
                    encodingScreen = (TianshuPatternEncodingTermScreen<?>) mc.screen;
                    var menu = encodingScreen.getMenu();
                    AE2LTClientConfig.removeUploadAlias(FIRST);
                    AE2LTClientConfig.setUploadMatchMode(com.moakiee.ae2lt.config.TianshuUploadMatchMode.ANY_MATCH);
                    TianshuRecipeTransferContext.publish(menu, FIRST, "", List.of(), List.of("minecraft:furnace"));
                    menu.encodeAndUploadDirectly();
                    heldRecipe = new net.minecraft.client.gui.screens.Screen(net.minecraft.network.chat.Component.literal("Upload QA")) {
                        @Override public void onClose() { Minecraft.getInstance().setScreen(encodingScreen); }
                    };
                    mc.setScreen(heldRecipe);
                    require(TianshuDirectUploadClient.holdRecipeScreen(menu, heldRecipe), "recipe page can hold direct upload");
                    watchingEncoding = true;
                    encodingPickerOpenings = 0;
                }
                case 36 -> {
                    watchingEncoding = false;
                    require(mc.screen == heldRecipe && encodingPickerOpenings == 0, "direct upload stays on recipe page without picker");
                    require(encodingScreen.getMenu().uploadState == 1 && encodingScreen.firstEncodedPattern().isEmpty(), "direct upload succeeds");
                    heldRecipe.onClose();
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var menu = (TianshuPatternEncodingTermMenu) player.containerMenu;
                        menu.undoLastUpload();
                        menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().set(ItemStack.EMPTY);
                        menu.broadcastChanges();
                    });
                }
                case 37 -> server(TianshuUploadAliasClientProbe::prepareEncoding);
                case 38 -> openManualPicker();
                case 39 -> server(() -> {
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    var provider = (appeng.blockentity.crafting.PatternProviderBlockEntity)
                            player.level().getBlockEntity(CABLE.east());
                    var menu = (TianshuPatternEncodingTermMenu) player.containerMenu;
                    var pattern = menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().getItem();
                    var inventory = provider.getLogic().getPatternInv();
                    for (int i = 0; i < inventory.size(); i++) inventory.setItemDirect(i, pattern.copy());
                });
                case 40 -> {
                    craftingFailureMessages = failureMessageCount();
                    retainedFailurePattern = encodingScreen.firstEncodedPattern().copy();
                    require(mc.screen instanceof TianshuUploadTargetScreen<?>, "manual picker stays open");
                    mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN, 0, 0);
                    mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
                }
                case 41 -> {
                    require(mc.screen instanceof TianshuUploadTargetScreen<?>, "failed manual upload stays in picker");
                    require(encodingScreen.getMenu().uploadState == 3, "provider filled after lookup rejects upload");
                    require(ItemStack.matches(retainedFailurePattern, encodingScreen.firstEncodedPattern()),
                            "failed manual upload keeps exact encoded pattern");
                    require(failureMessageCount() == craftingFailureMessages + 1, "manual failure appears once in chat");
                    craftingFailureMessages = failureMessageCount();
                    mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN, 0, 0);
                    mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
                }
                case 42 -> {
                    require(failureMessageCount() == craftingFailureMessages + 1, "selecting a known full provider reports once");
                    require(ItemStack.matches(retainedFailurePattern, encodingScreen.firstEncodedPattern()),
                            "full provider retry leaves pattern unchanged");
                    report.append("Manual processing upload race/full retry -> chat + exact retained pattern: PASS\n");
                    mc.screen.onClose();
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var provider = (appeng.blockentity.crafting.PatternProviderBlockEntity)
                                player.level().getBlockEntity(CABLE.east());
                        provider.getLogic().getPatternInv().clear();
                        prepareEncoding();
                        ((TianshuPatternEncodingTermMenu) player.containerMenu).encode();
                    });
                }
                case 43 -> encodingScreen.getMenu().requestUploadTargets();
                case 44 -> server(() -> {
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    var provider = (appeng.blockentity.crafting.PatternProviderBlockEntity)
                            player.level().getBlockEntity(CABLE.east());
                    var menu = (TianshuPatternEncodingTermMenu) player.containerMenu;
                    var pattern = menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().getItem();
                    var inventory = provider.getLogic().getPatternInv();
                    for (int i = 0; i < inventory.size(); i++) inventory.setItemDirect(i, pattern.copy());
                });
                case 45 -> {
                    craftingFailureMessages = failureMessageCount();
                    retainedFailurePattern = encodingScreen.firstEncodedPattern().copy();
                    var menu = encodingScreen.getMenu();
                    var target = menu.getUploadTargets().getFirst();
                    menu.uploadTianshuPatternToTarget(target.group(), true);
                    TianshuDirectUploadClient.awaitResult(menu, target.group().name());
                }
                case 46 -> {
                    require(mc.screen == encodingScreen, "failed automatic upload keeps terminal open");
                    require(encodingScreen.getMenu().uploadState == 3, "automatic processing upload reports failure");
                    require(ItemStack.matches(retainedFailurePattern, encodingScreen.firstEncodedPattern()),
                            "failed automatic processing upload retains exact pattern");
                    require(failureMessageCount() == craftingFailureMessages + 1, "automatic processing failure appears once in chat");
                    report.append("Automatic processing upload race -> chat + exact retained pattern: PASS\n");
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var provider = (appeng.blockentity.crafting.PatternProviderBlockEntity)
                                player.level().getBlockEntity(CABLE.east());
                        provider.getLogic().getPatternInv().clear();
                        prepareClosedLoopEncoding();
                    });
                }
                case 47 -> {
                    craftingFailureMessages = failureMessageCount();
                    clickEncode(com.moakiee.ae2lt.config.TianshuUploadMatchMode.OFF);
                }
                case 48 -> {
                    watchingEncoding = false;
                    require(mc.screen == encodingScreen && encodingPickerOpenings == 0,
                            "closed-loop failure keeps terminal open without a picker");
                    require(encodingScreen.getMenu().uploadState == 3, "closed-loop upload without target fails");
                    require(encodingScreen.firstEncodedPattern().getItem() instanceof com.moakiee.ae2lt.item.ClosedLoopPatternItem,
                            "closed-loop upload failure retains encoded pattern");
                    require(failureMessageCount() == craftingFailureMessages + 1, "closed-loop failure appears once in chat");
                    report.append("Closed-loop upload without target -> chat + retained pattern: PASS\n");
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var menu = (TianshuPatternEncodingTermMenu) player.containerMenu;
                        menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().set(ItemStack.EMPTY);
                        menu.broadcastChanges();
                    });
                }
                case 49 -> {
                    report.append(wireless ? "wireless" : "wired").append(": PASS native editor, clipboard merge, three modes + real automatic uploads, no picker openings during saved-alias and machine encoding uploads, unmatched encoding fallback, stale-response rejection, recipe context retained across reopen and cleared on demand, machine IDs, exact deletion, conflict, cancellation, return paths, right-click undo\n");
                    if (!wireless) {
                        AE2LTClientConfig.setUploadMatchMode(com.moakiee.ae2lt.config.TianshuUploadMatchMode.OFF);
                        wireless = true;
                        phase = 0;
                    } else {
                        restoreConfig();
                        finish(true, "Both terminal variants passed");
                    }
                }
                default -> throw new AssertionError("Unexpected phase " + phase);
            }
            phase++;
        } catch (Throwable failure) {
            failure.printStackTrace();
            try { restoreConfig(); } catch (Throwable restore) { failure.addSuppressed(restore); }
            finish(false, "phase=" + phase + ": " + failure);
        }
    }

    private static mezz.jei.gui.recipes.RecipeTransferButtonController jeiController(
            mezz.jei.api.gui.IRecipeLayoutDrawable<?> layout, mezz.jei.gui.recipes.RecipesGui recipesGui)
            throws Exception {
        // Test the actual production controller across both published constructor signatures.
        var type = mezz.jei.gui.recipes.RecipeTransferButtonController.class;
        for (var constructor : type.getConstructors()) {
            if (constructor.getParameterCount() == 2) {
                return (mezz.jei.gui.recipes.RecipeTransferButtonController) constructor.newInstance(layout, recipesGui);
            }
            if (constructor.getParameterCount() == 3) {
                var service = field(field(recipesGui, "logic"), "recipeTransferService");
                return (mezz.jei.gui.recipes.RecipeTransferButtonController) constructor.newInstance(layout, recipesGui, service);
            }
        }
        throw new AssertionError("Unknown JEI transfer controller constructor");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void exerciseNormalViewerTransfer() throws Exception {
        var mc = Minecraft.getInstance();
        var terminal = (TianshuPatternEncodingTermScreen<?>) mc.screen;
        TianshuRecipeTransferContext.clear(terminal.getMenu());
        if (net.neoforged.fml.ModList.get().isLoaded("emi")) {
            EmiSources.normalTransfer(terminal);
        } else {
            var runtime = mezz.jei.common.Internal.getJeiRuntime();
            var recipe = mc.level.getRecipeManager().getAllRecipesFor(net.minecraft.world.item.crafting.RecipeType.SMELTING).getFirst();
            var category = runtime.getRecipeManager().getRecipeCategory(mezz.jei.api.constants.RecipeTypes.SMELTING);
            var layout = (mezz.jei.api.gui.IRecipeLayoutDrawable<?>) runtime.getRecipeManager().createRecipeLayoutDrawable(category, recipe,
                    runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup()).orElseThrow();
            var recipesGui = (mezz.jei.gui.recipes.RecipesGui) runtime.getRecipesGui();
            recipesGui.showTypes(List.of(mezz.jei.api.constants.RecipeTypes.SMELTING));
            var controller = jeiController(layout, recipesGui);
            var input = (mezz.jei.api.gui.inputs.IJeiUserInput) Proxy.newProxyInstance(
                    mezz.jei.api.gui.inputs.IJeiUserInput.class.getClassLoader(),
                    new Class<?>[]{mezz.jei.api.gui.inputs.IJeiUserInput.class}, (proxy, method, args) ->
                            method.getReturnType() == boolean.class ? false : null);
            require(controller.onPress(input), "actual JEI transfer button handled");
            require(mc.screen == terminal, "JEI transfer succeeded and restored terminal");
        }
        var captured = TianshuRecipeTransferContext.snapshotFor(terminal.getMenu());
        require(captured.sourceKey().equals("minecraft:smelting"), "actual viewer transfer preserves recipe type");
        require(captured.machineIds().contains("minecraft:furnace"), "actual viewer transfer captures furnace registry ID");
        require(captured.defaultAliases().getFirst().equals("minecraft:furnace"), "machine ID precedes fuzzy candidates");
        report.append("Actual recipe transfer -> furnace ID: PASS\n");
    }

    private static long failureMessageCount() throws Exception {
        var messages = (List<?>) field(Minecraft.getInstance().gui.getChat(), "allMessages");
        var expected = net.minecraft.network.chat.Component.translatable("ae2lt.tianshu.upload.failed").getString();
        return messages.stream().filter(entry -> entry instanceof net.minecraft.client.GuiMessage message
                && message.content().getString().equals(expected)).count();
    }

    private static void openManualPicker() throws Exception {
        var terminal = (TianshuPatternEncodingTermScreen<?>) Minecraft.getInstance().screen;
        TianshuRecipeTransferContext.publish(terminal.getMenu(), FIRST, "", List.of("minecraft:*"), List.of("minecraft:furnace"));
        switchScreen(terminal, new TianshuUploadTargetScreen<>(terminal, false));
    }

    private static void prepareEncoding() {
        var mc = Minecraft.getInstance();
        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        var menu = (TianshuPatternEncodingTermMenu) player.containerMenu;
        var input = appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.IRON_INGOT);
        var output = appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.GOLD_INGOT);
        menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().set(
                appeng.api.crafting.PatternDetailsHelper.encodeProcessingPattern(
                        List.of(new appeng.api.stacks.GenericStack(input, 1)),
                        List.of(new appeng.api.stacks.GenericStack(output, 1))));
        menu.setMode(appeng.parts.encoding.EncodingMode.PROCESSING);
        menu.getSlots(SlotSemantics.PROCESSING_INPUTS).forEach(slot -> slot.set(ItemStack.EMPTY));
        menu.getSlots(SlotSemantics.PROCESSING_OUTPUTS).forEach(slot -> slot.set(ItemStack.EMPTY));
        menu.getSlots(SlotSemantics.PROCESSING_INPUTS).getFirst().set(input.toStack());
        menu.getSlots(SlotSemantics.PROCESSING_OUTPUTS).getFirst().set(output.toStack());
        menu.broadcastChanges();
    }

    private static void prepareClosedLoopEncoding() {
        var mc = Minecraft.getInstance();
        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        var menu = (TianshuPatternEncodingTermMenu) player.containerMenu;
        var seed = appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.DIAMOND);
        var raw = appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.REDSTONE);
        var output = appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.PAPER);
        var member = appeng.api.crafting.PatternDetailsHelper.encodeProcessingPattern(
                List.of(new appeng.api.stacks.GenericStack(seed, 1), new appeng.api.stacks.GenericStack(raw, 1)),
                List.of(new appeng.api.stacks.GenericStack(seed, 1), new appeng.api.stacks.GenericStack(output, 1)));
        var payload = new com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternPayload(
                List.of(new com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopMemberPattern(
                        com.moakiee.ae2lt.overload.runtime.pattern.SourcePatternSnapshot.fromItemStack(member, player.registryAccess()), 1)),
                List.of(new appeng.api.stacks.GenericStack(seed, 1)),
                List.of(new appeng.api.stacks.GenericStack(raw, 1)),
                List.of(new appeng.api.stacks.GenericStack(output, 1)), 1, 1, true);
        var pattern = ((com.moakiee.ae2lt.item.ClosedLoopPatternItem) ModItems.CLOSED_LOOP_PATTERN.get())
                .createStack(payload, player.registryAccess());
        menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().set(pattern);
        menu.broadcastChanges();
    }

    private static void clickEncode(com.moakiee.ae2lt.config.TianshuUploadMatchMode mode) {
        var mc = Minecraft.getInstance();
        encodingScreen = (TianshuPatternEncodingTermScreen<?>) mc.screen;
        var menu = encodingScreen.getMenu();
        require(!menu.getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().getItem().isEmpty(), "encoding starts with physical pattern");
        AE2LTClientConfig.setUploadTrigger(com.moakiee.ae2lt.config.TianshuUploadTrigger.NO_SHIFT);
        AE2LTClientConfig.setUploadMatchMode(mode);
        TianshuRecipeTransferContext.publish(menu, FIRST, "", List.of("minecraft:*"), List.of("minecraft:furnace"));
        // An old empty snapshot must not prevent a fresh availability request for this encoding.
        menu.receiveUploadTargets(List.of(), 0);
        encodingPickerOpenings = 0;
        watchingEncoding = true;
        staleSnapshotInjected = false;
        var button = encodingScreen.terminalUi.getElementById("encodePattern");
        require(button != null, "encodePattern LDLib element missing");
        require(encodingScreen.mouseClicked(button.getPositionX() + 2, button.getPositionY() + 2, 0), "normal encode click handled");
        encodingScreen.mouseReleased(button.getPositionX() + 2, button.getPositionY() + 2, 0);
    }

    private static void assertSilentEncodingUpload() {
        watchingEncoding = false;
        var mc = Minecraft.getInstance();
        require(mc.screen == encodingScreen, "automatic encoding upload keeps original terminal screen");
        require(encodingPickerOpenings == 0, "automatic encoding upload never opens picker");
        require(staleSnapshotInjected, "automatic upload ignored an injected stale snapshot");
        require(encodingScreen.getMenu().uploadState == 1, "automatic encoding upload succeeds");
        require(encodingScreen.getMenu().getSlots(SlotSemantics.ENCODED_PATTERN).getFirst().getItem().isEmpty(),
                "automatic encoding upload transfers physical pattern");
    }

    private static void openTerminal() {
        var mc = Minecraft.getInstance();
        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        player.closeContainer();
        player.teleportTo(.5, 101, 2.5);
        if (wireless) {
            var item = ModItems.TIANSHU_WIRELESS_PATTERN_ENCODING_TERMINAL.get();
            var stack = player.getInventory().getItem(0);
            if (!stack.is(item)) {
                stack = new ItemStack(item);
                stack.set(AEComponents.WIRELESS_LINK_TARGET, GlobalPos.of(player.level().dimension(), CABLE.north()));
                stack.set(AEComponents.STORED_ENERGY, 1000000.0);
                player.getInventory().setItem(0, stack);
            }
            player.inventoryMenu.broadcastChanges();
            item.open(player, MenuLocators.forInventorySlot(0), false);
        } else {
            var terminal = PartHelper.getPart(player.serverLevel(), CABLE, Direction.SOUTH);
            MenuOpener.open(TianshuPatternEncodingTermMenu.TYPE, player, MenuLocators.forPart((appeng.parts.AEBasePart) terminal));
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void exerciseEditor() throws Exception {
        var mc = Minecraft.getInstance();
        require(mc.screen instanceof TianshuPatternEncodingTermScreen<?>, "native terminal opened");
        var terminal = (TianshuPatternEncodingTermScreen) mc.screen;
        var menu = (TianshuPatternEncodingTermMenu) terminal.getMenu();
        TianshuRecipeTransferContext.clear(menu);
        require(TianshuUploadSourceSelection.collect(menu).sourceKey().isEmpty(), "no invented recipe source");
        var nativeSettings = new TerminalSettingsScreen(terminal);
        switchScreen(terminal, nativeSettings);
        var settings = new TianshuTerminalSettingsScreen(nativeSettings);
        switchScreen(nativeSettings, settings);
        pressLabel(settings, TianshuUploadAliasScreen.text("title").getString());
        var management = (TianshuUploadAliasManagementScreen<?>) mc.screen;
        require(!control(management, "edit").isActive(), "settings entry does not select first record");
        TianshuRecipeTransferContext.publish(menu, FIRST, "", List.of());
        press(management, "add");
        editor = (TianshuUploadAliasEditScreen<?>) mc.screen;
        require(input(editor, "source").getValue().equals(FIRST), "new entry prefills current source");
        exerciseRecipeSources(editor);
        editor.onClose();
        require(mc.screen == management, "untouched prefill cancels without confirmation");
        press(management, "add");
        editor = (TianshuUploadAliasEditScreen<?>) mc.screen;
        press(editor, "field_search");
        var source = input(editor, "source");
        require(source.isFocused(), "source focused through LDLib hit testing");
        require(editor.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_TAB, 0, 0)
                && input(editor, "alias").isFocused(), "Tab focuses alias from source");
        require(editor.mouseClicked(source.getPositionX() + 3, source.getPositionY() + 3, 1)
                && source.getValue().isEmpty(), "right click clears source without dispatching a left press");
        input(editor, "source").setText("bad=key");
        input(editor, "alias").setText("*");
        require(!control(editor, "save").isActive(), "invalid source disables save");
        input(editor, "source").setText(FIRST);
        require(control(editor, "save").isActive(), "valid draft enables save");
        editor.onClose();
        require(mc.screen instanceof TianshuUploadAliasConfirmScreen<?>, "changed draft asks before discard");
        mc.screen.onClose();
        require(mc.screen == editor && input(editor, "alias").getValue().equals("*"), "cancel discard retains draft");
        // Exercise responsive layout against the actual initialized widgets, then restore native size.
        editor.init(mc, 270, 190);
        var save = control(editor, "save");
        var cancel = control(editor, "cancel");
        require(save.getPositionY() == editor.getGuiTop() + ModularUI.of(editor).getHeight() - 26
                        && cancel.getPositionY() == save.getPositionY()
                        && save.getPositionY() + save.getSizeHeight() <= 190,
                "save and cancel retain the original footer row in narrow layout");
        editor.init(mc, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
    }

    private static com.moakiee.ae2lt.logic.tianshu.terminal.TianshuUploadTargetData machineTarget(
            net.minecraft.world.item.Item item, String name, int slots) {
        return new com.moakiee.ae2lt.logic.tianshu.terminal.TianshuUploadTargetData(
                new appeng.api.implementations.blockentities.PatternContainerGroup(
                        appeng.api.stacks.AEItemKey.of(item), net.minecraft.network.chat.Component.literal(name), List.of()), 1, slots);
    }

    private static void exerciseAliasPicker() throws Exception {
        var mc = Minecraft.getInstance();
        var menu = (TianshuPatternEncodingTermMenu) editor.getMenu();
        var originalTargets = menu.getUploadTargets();
        require(!originalTargets.isEmpty(), "editor requests live network providers");
        String saved = AE2LTClientConfig.findUploadAlias(FIRST);
        int uploadState = menu.uploadState;
        var priorMode = AE2LTClientConfig.uploadMatchMode();
        AE2LTClientConfig.setUploadMatchMode(com.moakiee.ae2lt.config.TianshuUploadMatchMode.ANY_MATCH);
        var full = machineTarget(net.minecraft.world.item.Items.FURNACE, "Full furnace", 0);
        menu.receiveUploadTargets(List.of(full), 9000);
        input(editor, "alias").setText("");
        editor.containerTick();
        clickFirstAliasProvider();
        require(input(editor, "alias").getValue().equals("Full furnace"), "full provider custom name fills alias");
        require(java.util.Objects.equals(saved, AE2LTClientConfig.findUploadAlias(FIRST)), "selection does not save draft");
        require(menu.uploadState == uploadState, "selection does not start upload in automatic mode");
        press(editor, "cancel");
        require(mc.screen instanceof TianshuUploadAliasManagementScreen<?>, "cancel returns directly to management");
        require(java.util.Objects.equals(saved, AE2LTClientConfig.findUploadAlias(FIRST)), "cancel discards selected alias");
        var management = (TianshuUploadAliasManagementScreen<?>) mc.screen;
        press(management, "add");
        editor = (TianshuUploadAliasEditScreen<?>) mc.screen;
        var furnace = machineTarget(net.minecraft.world.item.Items.FURNACE,
                net.minecraft.world.item.Items.FURNACE.getDescription().getString(), 9);
        menu.receiveUploadTargets(List.of(furnace), 9001);
        input(editor, "source").setText(FIRST);
        input(editor, "alias").setText("");
        editor.containerTick();
        clickFirstAliasProvider();
        require(input(editor, "alias").getValue().equals("minecraft:furnace"), "default provider fills exact machine ID");
        require(java.util.Objects.equals(saved, AE2LTClientConfig.findUploadAlias(FIRST)), "new selection still waits for confirm");
        require(menu.uploadState == uploadState, "picker never uploads while editing");
        menu.receiveUploadTargets(originalTargets, 9002);
        menu.requestUploadTargets();
        AE2LTClientConfig.setUploadMatchMode(priorMode);
        report.append("Alias provider picker: PASS full providers, machine IDs, draft selection, explicit cancel, no automatic upload\n");
    }

    private static void clickFirstAliasProvider() throws Exception {
        var source = input(editor, "source");
        double x = source.getPositionX() + 25, y = source.getPositionY() + 22;
        require(editor.mouseClicked(x, y, 0), "provider left press handled");
        require(editor.mouseReleased(x, y, 0), "provider left release handled");
    }

    private static void exerciseClipboardAndMode() throws Exception {
        var mc = Minecraft.getInstance();
        var list = (TianshuUploadAliasManagementScreen<?>) mc.screen;
        var off = com.moakiee.ae2lt.config.TianshuUploadMatchMode.OFF;
        require(AE2LTClientConfig.uploadMatchMode() == off, "management starts with shared mode");
        press(list, "autoUpload");
        require(AE2LTClientConfig.uploadMatchMode() == off.next(), "management cycles shared mode");
        list.onClose();
        require(mc.screen instanceof TianshuTerminalSettingsScreen<?>, "management returns to terminal settings");
        var sharedSettings = (TianshuTerminalSettingsScreen<?>) mc.screen;
        require(((Button) field(sharedSettings, "autoUploadButton")).getMessage().getString().equals(
                TianshuUploadAliasScreen.text("auto_mode.saved_alias").getString()), "settings label reflects management changes");
        AE2LTClientConfig.setUploadMatchMode(off);
        var settings = (TianshuTerminalSettingsScreen<?>) mc.screen;
        require(AE2LTClientConfig.uploadMatchMode() == off, "automatic upload starts off");
        press(settings, "autoUploadButton");
        require(AE2LTClientConfig.uploadMatchMode() == off.next(), "cycle saved aliases");
        press(settings, "autoUploadButton");
        require(AE2LTClientConfig.uploadMatchMode() == off.next().next(), "cycle any match");
        press(settings, "autoUploadButton");
        require(AE2LTClientConfig.uploadMatchMode() == off, "cycle off");
        pressLabel(settings, TianshuUploadAliasScreen.text("title").getString());
        list = (TianshuUploadAliasManagementScreen<?>) mc.screen;
        press(list, "exportAliases");
        String exported = mc.keyboardHandler.getClipboard();
        require(com.moakiee.ae2lt.config.UploadAliasClipboard.parse(exported).stream().anyMatch(e -> e.source().equals(FIRST)), "clipboard export includes saved mapping");
        var before = List.copyOf(config().get());
        mc.keyboardHandler.setClipboard("{broken");
        press(list, "importAliases");
        require(before.equals(config().get()), "invalid clipboard leaves all records intact");
        mc.keyboardHandler.setClipboard(com.moakiee.ae2lt.config.UploadAliasClipboard.exportAliases(List.of(
                new com.moakiee.ae2lt.config.UploadAliasRecords.Entry(SECOND, "中文*", 1))));
        press(list, "importAliases");
        require("中文*".equals(AE2LTClientConfig.findUploadAlias(SECOND)), "valid clipboard merged");
        require(AE2LTClientConfig.findUploadAlias(FIRST) != null && AE2LTClientConfig.uploadMatchMode() == off,
                "import preserves unrelated mappings and mode");
        mc.keyboardHandler.setClipboard(com.moakiee.ae2lt.config.UploadAliasClipboard.exportAliases(List.of(
                new com.moakiee.ae2lt.config.UploadAliasRecords.Entry(SECOND, "changed", 1))));
        press(list, "importAliases");
        require(mc.screen instanceof TianshuUploadAliasConfirmScreen<?>, "conflicting import asks before replacing");
        mc.screen.onClose();
        require("中文*".equals(AE2LTClientConfig.findUploadAlias(SECOND)), "cancel import preserves existing mapping");
        press(list, "importAliases");
        press(mc.screen, "confirm");
        require("changed".equals(AE2LTClientConfig.findUploadAlias(SECOND)), "confirmed import replaces conflict");
        AE2LTClientConfig.removeUploadAlias(SECOND);
        invoke(list, "refresh");
        exerciseMachineMatching();
    }

    private static void exerciseMachineMatching() {
        var group1 = new appeng.api.implementations.blockentities.PatternContainerGroup(
                appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.FURNACE), net.minecraft.network.chat.Component.literal("Furnace"), List.of());
        var group2 = new appeng.api.implementations.blockentities.PatternContainerGroup(
                appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.BLAST_FURNACE), net.minecraft.network.chat.Component.literal("Blast Furnace"), List.of());
        var one = new com.moakiee.ae2lt.logic.tianshu.terminal.TianshuUploadTargetData(group1, 1, 3);
        var full = new com.moakiee.ae2lt.logic.tianshu.terminal.TianshuUploadTargetData(group2, 1, 0);
        var any = com.moakiee.ae2lt.config.TianshuUploadMatchMode.ANY_MATCH;
        var ids = List.of("minecraft:furnace", "minecraft:blast_furnace");
        require(TianshuUploadTargetMatcher.automaticCandidate(List.of(one), any, "", "minecraft:*", ids) == one,
                "exact catalyst ID selects unique machine");
        require(TianshuUploadTargetMatcher.automaticCandidate(List.of(one, full), any, "", "minecraft:furnace", ids) == null,
                "multiple catalyst matches remain ambiguous even if one is full");
        require(TianshuUploadTargetMatcher.automaticCandidate(List.of(one), any, "", "minecraft:*", List.of("minecraft:smoker")) == null,
                "machine metadata does not fall back to a broad namespace guess");
        require(TianshuUploadTargetMatcher.automaticCandidate(List.of(one), any, "no such alias", "minecraft:furnace", ids) == null,
                "saved alias overrides machine guess");
        require(TianshuUploadTargetMatcher.automaticCandidate(List.of(one), any.next().next(), "", "minecraft:furnace", ids) == null,
                "saved-only mode never auto uploads a machine guess");
        if (!net.neoforged.fml.ModList.get().isLoaded("emi")) {
            require(com.moakiee.ae2lt.client.compat.JeiRecipeTransferMetadata.machineIds(mezz.jei.api.constants.RecipeTypes.SMELTING)
                    .contains("minecraft:furnace"), "actual JEI catalyst API returns furnace registry ID");
        }
    }

    private static void exerciseManagementScroll(TianshuUploadAliasManagementScreen<?> page) throws Exception {
        var entries = page.getClass().getDeclaredField("all");
        entries.setAccessible(true);
        entries.set(page, java.util.stream.IntStream.range(0, 16)
                .mapToObj(i -> new com.moakiee.ae2lt.config.UploadAliasRecords.Entry("probe:" + i, "Alias " + i, 1))
                .toList());
        invoke(page, "filter");
        var scroll = (com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows) field(page, "scroll");
        scroll.setCurrentScroll(0);
        var track = control(page, "scrollbar");
        double x = track.getPositionX() + 2;
        double y = track.getPositionY() + 2;
        require(page.mouseScrolled(x - 24, y, 0, -1) && scroll.getCurrentScroll() == 1,
                "wheel advances the management list by one row");
        scroll.setCurrentScroll(0);
        require(page.mouseClicked(x, y, 0), "scroll thumb accepts the press");
        page.mouseDragged(x, y + track.getSizeHeight(), 0, 0, track.getSizeHeight());
        page.mouseReleased(x, y + track.getSizeHeight(), 0);
        require(scroll.getCurrentScroll() == 16 - (int) field(page, "rows")
                        && !scroll.isDragging(),
                "dragging the thumb reaches the last row and releases capture");
        invoke(page, "refresh");
    }

    private static void exerciseRecords() throws Exception {
        var mc = Minecraft.getInstance();
        var list = (TianshuUploadAliasManagementScreen<?>) mc.screen;
        String shared = AE2LTClientConfig.findUploadAlias(FIRST);
        require(AE2LTClientConfig.setUploadAlias(SECOND, shared), "seed same alias on second source");
        invoke(list, "refresh");
        var search = input(list, "search");
        press(list, "search");
        for (char character : FIRST.toCharArray()) {
            require(list.charTyped(character, 0), "search accepted typing");
        }
        require(((List<?>) field(list, "filtered")).size() == 1, "search filters by source");
        // Returning through settings creates a fresh management screen with no selection.
        require(list.mouseClicked(list.getGuiLeft() + 12,
                list.getGuiTop() + (int) field(list, "listTop") + 2, 0), "select filtered alias record");
        search.setText("");
        press(list, "edit");
        var edit = (TianshuUploadAliasEditScreen<?>) mc.screen;
        input(edit, "source").setText(SECOND);
        input(edit, "alias").setText("replacement");
        press(edit, "save");
        require(mc.screen instanceof TianshuUploadAliasConfirmScreen<?>,
                "migration collision asks confirmation: screen=" + mc.screen.getClass().getSimpleName()
                        + ", original=" + field(edit, "original") + ", records=" + AE2LTClientConfig.uploadAliases());
        mc.screen.onClose();
        require(AE2LTClientConfig.findUploadAlias(SECOND).equals(shared), "cancel conflict preserves destination");
        edit.onClose();
        press(mc.screen, "confirm");
        require(mc.screen == list, "discard returns to list");
        press(list, "delete");
        press(mc.screen, "confirm");
        require(AE2LTClientConfig.findUploadAlias(FIRST) == null, "delete removes selected source");
        require(AE2LTClientConfig.findUploadAlias(SECOND).equals(shared), "same alias on another source survives");
        require(AE2LTClientConfig.removeUploadAlias(SECOND), "clean probe source");
    }

    private static <M extends TianshuPatternEncodingTermMenu> void exerciseUploadReturn(TianshuPatternEncodingTermScreen<M> terminal) throws Exception {
        var mc = Minecraft.getInstance();
        var menu = terminal.getMenu();
        TianshuRecipeTransferContext.publish(menu, FIRST, "", List.of("default"));
        var upload = new TianshuUploadTargetScreen<>(terminal, true);
        switchScreen(terminal, upload);
        press(upload, "aliasManagement");
        var management = mc.screen;
        require(AE2LTClientConfig.findUploadAlias(FIRST) == null, "upload source has no saved alias");
        press(management, "add");
        var draft = (TianshuUploadAliasEditScreen<?>) mc.screen;
        require(input(draft, "source").getValue().equals(FIRST), "upload management add prefills current source");
        require(input(draft, "alias").getValue().equals(input(upload, "aliasField").getValue()), "upload filter prefills alias draft");
        input(draft, "alias").setText("new alias");
        press(draft, "save");
        require(mc.screen == management, "new source saves back to management");
        mc.screen.onClose();
        require(mc.screen == upload, "upload return path");
        require(input(upload, "aliasField").getValue().equals("new alias"), "return refreshes current source alias");
        upload.containerTick();
        require(!(boolean) field(upload, "awaitingUpload"), "return does not upload");
        upload.onClose();
        require(AE2LTClientConfig.removeUploadAlias(FIRST), "clean current source");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void exerciseRecipeSources(TianshuUploadAliasEditScreen<?> draft) throws Exception {
        var mc = Minecraft.getInstance();
        var menu = (TianshuPatternEncodingTermMenu) draft.getMenu();
        var previousContext = TianshuRecipeTransferContext.snapshotFor(menu);
        var previousRecords = List.copyOf(config().get());
        String previousSource = input(draft, "source").getValue();
        String previousAlias = input(draft, "alias").getValue();
        input(draft, "alias").setText("keep this alias");
        var vanilla = mc.player.level().getRecipeManager()
                .getAllRecipesFor(net.minecraft.world.item.crafting.RecipeType.SMELTING).getFirst();
        if (net.neoforged.fml.ModList.get().isLoaded("emi")) {
            EmiSources.exercise(draft, vanilla, previousSource);
            report.append("EMI source picker: PASS\n");
        } else {
            var recipesGui = (mezz.jei.gui.recipes.RecipesGui) mezz.jei.common.Internal.getJeiRuntime().getRecipesGui();
            for (boolean backed : List.of(false, true)) {
                recipesGui.showTypes(List.of(mezz.jei.api.constants.RecipeTypes.SMELTING));
                require(mc.screen == recipesGui, "JEI recipe page opens from editor");
                var runtime = mezz.jei.common.Internal.getJeiRuntime();
                var type = backed ? mezz.jei.api.constants.RecipeTypes.SMELTING
                        : com.moakiee.ae2lt.integration.jei.category.MultiblockStructureCategory.TYPE;
                var category = runtime.getRecipeManager().getRecipeCategory((mezz.jei.api.recipe.RecipeType) type);
                var recipe = backed ? vanilla : runtime.getRecipeManager()
                        .createRecipeLookup(com.moakiee.ae2lt.integration.jei.category.MultiblockStructureCategory.TYPE)
                        .get().findFirst().orElseThrow();
                var layout = (mezz.jei.api.gui.IRecipeLayoutDrawable<?>) runtime.getRecipeManager().createRecipeLayoutDrawable(category, recipe,
                        runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup()).orElseThrow();
                var controller = jeiController(layout, recipesGui);
                boolean[] state = new boolean[2];
                controller.updateState((mezz.jei.api.gui.buttons.IButtonState) Proxy.newProxyInstance(
                        mezz.jei.api.gui.buttons.IButtonState.class.getClassLoader(),
                        new Class<?>[]{mezz.jei.api.gui.buttons.IButtonState.class}, (proxy, method, args) -> {
                            if (method.getName().equals("setActive")) state[0] = (boolean) args[0];
                            if (method.getName().equals("setVisible")) state[1] = (boolean) args[0];
                            return null;
                        }));
                require(state[0] && state[1], "JEI source fill button enabled");
                for (boolean simulate : List.of(true, false)) {
                    var input = (mezz.jei.api.gui.inputs.IJeiUserInput) Proxy.newProxyInstance(
                            mezz.jei.api.gui.inputs.IJeiUserInput.class.getClassLoader(),
                            new Class<?>[]{mezz.jei.api.gui.inputs.IJeiUserInput.class}, (proxy, method, args) ->
                                    method.getName().equals("isSimulate") ? simulate : null);
                    require(controller.onPress(input), "JEI source click handled");
                    if (simulate) require(input(draft, "source").getValue().equals(previousSource), "JEI simulation does not change draft");
                }
                require(input(draft, "source").getValue().equals(backed ? "minecraft:smelting" : "ae2lt:multiblock_structure"),
                        "JEI prefers vanilla type and falls back to category");
                require(mc.screen == draft, "JEI source click returns to editor");
                input(draft, "source").setText(previousSource);
            }
            report.append("JEI source picker: PASS\n");
        }
        require(input(draft, "alias").getValue().equals("keep this alias"), "recipe source selection retains alias draft");
        require(previousContext.equals(TianshuRecipeTransferContext.snapshotFor(menu)), "source selection preserves terminal recipe context");
        require(previousRecords.equals(config().get()), "source selection does not save configuration");
        require(menu.uploadState == 0, "source selection does not upload");
        input(draft, "source").setText(previousSource);
        input(draft, "alias").setText(previousAlias);
    }

    // Keep optional EMI bytecode out of the subscriber class when testing a JEI-only installation.
    private static final class EmiSources {
        @SuppressWarnings({"rawtypes", "unchecked"})
        static void normalTransfer(TianshuPatternEncodingTermScreen<?> terminal) {
            var recipe = dev.emi.emi.api.EmiApi.getRecipeManager()
                    .getRecipes(dev.emi.emi.api.recipe.VanillaEmiRecipeCategories.SMELTING).getFirst();
            var handler = new com.moakiee.ae2lt.integration.emi.TianshuEmiEncodePatternHandler(TianshuPatternEncodingTermMenu.class);
            var context = new dev.emi.emi.api.recipe.handler.EmiCraftContext(terminal,
                    new dev.emi.emi.api.recipe.EmiPlayerInventory(List.of()),
                    dev.emi.emi.api.recipe.handler.EmiCraftContext.Type.FILL_BUTTON);
            require(handler.craft(recipe, context), "actual EMI transfer succeeds");
        }

        @SuppressWarnings({"rawtypes", "unchecked"})
        static void exercise(TianshuUploadAliasEditScreen<?> draft,
                net.minecraft.world.item.crafting.RecipeHolder<?> vanilla, String previousSource) throws Exception {
            var mc = Minecraft.getInstance();
            var handler = new com.moakiee.ae2lt.integration.emi.TianshuEmiEncodePatternHandler(TianshuPatternEncodingTermMenu.class);
            var context = new dev.emi.emi.api.recipe.handler.EmiCraftContext(draft,
                    new dev.emi.emi.api.recipe.EmiPlayerInventory(List.of()),
                    dev.emi.emi.api.recipe.handler.EmiCraftContext.Type.FILL_BUTTON);
            for (boolean backed : List.of(false, true)) {
                dev.emi.emi.api.EmiApi.displayRecipes(dev.emi.emi.api.stack.EmiStack.of(net.minecraft.world.item.Items.IRON_INGOT));
                require(mc.screen != draft && dev.emi.emi.api.EmiApi.getHandledScreen() == draft,
                        "EMI recipe page retains editor as its parent");
                var recipe = (dev.emi.emi.api.recipe.EmiRecipe) Proxy.newProxyInstance(
                        dev.emi.emi.api.recipe.EmiRecipe.class.getClassLoader(),
                        new Class<?>[]{dev.emi.emi.api.recipe.EmiRecipe.class}, (proxy, method, args) -> switch (method.getName()) {
                            case "getCategory" -> dev.emi.emi.api.recipe.VanillaEmiRecipeCategories.CRAFTING;
                            case "getBackingRecipe" -> backed ? vanilla : null;
                            default -> null;
                        });
                require(handler.canCraft(recipe, context), "EMI source fill button enabled");
                require(input(draft, "source").getValue().equals(previousSource), "EMI button check does not change draft");
                require(handler.craft(recipe, context), "EMI source selection succeeds");
                require(mc.screen == draft, "EMI source click returns to editor");
                require(input(draft, "source").getValue().equals(backed ? "minecraft:smelting" : "minecraft:crafting"),
                        "EMI prefers vanilla type and falls back to category");
                input(draft, "source").setText(previousSource);
            }
        }
    }

    private static void switchScreen(AEBaseScreen<?> from, AEBaseScreen<?> to) throws Exception {
        var method = AEBaseScreen.class.getDeclaredMethod("switchToScreen", AEBaseScreen.class);
        method.setAccessible(true);
        method.invoke(from, to);
    }

    private static Object invoke(Object target, String name) throws Exception {
        var method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(target);
    }

    private static Object field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static TextField input(Object screen, String name) throws Exception {
        return (TextField) field(screen, name);
    }

    private static UIElement control(net.minecraft.client.gui.screens.Screen screen, String id) {
        return ModularUI.of(screen).ui.selectId(id).findFirst().orElseThrow();
    }

    private static void press(Object screen, String name) throws Exception {
        if (screen instanceof TianshuUploadPage<?> page) {
            var element = control(page, name);
            require(element.isActive() && element.isVisible(), "control accessible: " + name);
            double x = element.getPositionX() + element.getSizeWidth() / 2;
            double y = element.getPositionY() + element.getSizeHeight() / 2;
            require(page.mouseClicked(x, y, 0), "control accepted click: " + name);
            if (Minecraft.getInstance().screen == page) page.mouseReleased(x, y, 0);
        } else {
            var button = (Button) field(screen, name);
            require(button.active && button.visible, "button accessible: " + name);
            button.onPress();
        }
    }

    private static void pressLabel(net.minecraft.client.gui.screens.Screen screen, String label) {
        screen.children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().equals(label))
                .map(c -> (Button) c).findFirst().orElseThrow().onPress();
    }
    @SuppressWarnings("unchecked")
    private static net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<List<? extends String>> config() throws Exception {
        var field = AE2LTClientConfig.class.getDeclaredField("TIANSHU_UPLOAD_ALIASES");
        field.setAccessible(true);
        return (net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<List<? extends String>>) field.get(null);
    }
    private static void restoreConfig() throws Exception {
        if (originalAliases != null) { config().set(originalAliases); AE2LTClientConfig.SPEC.save(); }
        if (originalMode != null) AE2LTClientConfig.setUploadMatchMode(originalMode);
        if (originalTrigger != null) AE2LTClientConfig.setUploadTrigger(originalTrigger);
        if (originalClipboard != null) Minecraft.getInstance().keyboardHandler.setClipboard(originalClipboard);
    }
    private static void server(Runnable action) {
        pending = true;
        Minecraft.getInstance().getSingleplayerServer().execute(() -> {
            try { action.run(); } catch (Throwable failure) { serverFailure = failure; }
            finally { pending = false; }
        });
    }
    private static void finish(boolean passed, String message) {
        done = true;
        String result = "TIANSHU_ALIAS_QA " + (passed ? "PASS" : "FAIL") + ": " + message + "\n" + report;
        System.out.println(result);
        try { Files.writeString(Path.of("upload-alias-probe.txt"), result); }
        catch (Exception failure) { failure.printStackTrace(); }
        Minecraft.getInstance().stop();
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
