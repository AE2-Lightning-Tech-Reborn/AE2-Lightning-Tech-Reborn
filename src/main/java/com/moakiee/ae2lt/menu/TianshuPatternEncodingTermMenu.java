package com.moakiee.ae2lt.menu;

import appeng.menu.guisync.GuiSync;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuTerminalViewMode;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.me.items.PatternEncodingTermMenu;
import appeng.parts.encoding.EncodingMode;
import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.StorageHelper;
import appeng.util.Icon;
import appeng.core.definitions.AEItems;
import appeng.menu.SlotSemantics;
import appeng.menu.slot.AppEngSlot;
import appeng.menu.slot.FakeSlot;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.InternalInventoryHost;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.logic.compat.AdvancedAECompat;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopDiscoveryService;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopDiscoveryCandidate;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopMemberPattern;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternAnalyzer;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternAuthoringService;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternPayload;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternRepository;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternUploadService;
import com.moakiee.ae2lt.logic.tianshu.loop.TianshuSeedRefillService;
import com.moakiee.ae2lt.logic.tianshu.terminal.ClosedLoopDraftStatus;
import com.moakiee.ae2lt.logic.tianshu.terminal.ClosedLoopDraftSync;
import com.moakiee.ae2lt.logic.tianshu.terminal.ClosedLoopResultPage;
import com.moakiee.ae2lt.logic.tianshu.terminal.ClosedLoopTerminalDraft;
import com.moakiee.ae2lt.logic.tianshu.terminal.ExtendedAEPlusEncodingCompat;
import com.moakiee.ae2lt.logic.tianshu.terminal.SeedRefillSync;
import com.moakiee.ae2lt.logic.tianshu.terminal.ProcessingPatternMultiplier;
import com.moakiee.ae2lt.logic.tianshu.terminal.ProcessingPatternEncodingType;
import com.moakiee.ae2lt.logic.tianshu.terminal.ProcessingPatternTerminalDraft;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuEncodingMode;
import com.moakiee.ae2lt.logic.tianshu.terminal.OmniversalPatternDraft;
import com.moakiee.ae2lt.integration.useless.UselessModCompat;
import com.moakiee.ae2lt.network.tianshu.SelectOmniversalPatternPacket;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuPatternTerminalHost;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuTerminalTarget;
import com.moakiee.ae2lt.logic.tianshu.terminal.PatternEncodingDuplicateFilter;
import net.minecraft.resources.Identifier;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import com.moakiee.ae2lt.overload.pattern.PatternConversionService;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.item.ClosedLoopPatternItem;
import com.moakiee.ae2lt.item.OverloadPatternItem;
import com.moakiee.ae2lt.overload.runtime.model.EncodedOverloadPattern;
import com.moakiee.ae2lt.overload.runtime.model.MatchMode;
import com.moakiee.ae2lt.overload.runtime.pattern.Ae2PlainPatternResolver;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.api.implementations.blockentities.PatternContainerGroup;
import appeng.api.config.Settings;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuUploadTargetData;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuUploadTargetGroupMatcher;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuPatternUploadRouting;
import com.moakiee.ae2lt.network.tianshu.ClosedLoopResultPagePacket;
import com.moakiee.ae2lt.network.tianshu.RequestClosedLoopResultPagePacket;
import com.moakiee.ae2lt.network.tianshu.RequestUploadTargetsPacket;
import com.moakiee.ae2lt.network.tianshu.UploadPatternToTargetPacket;
import com.moakiee.ae2lt.network.tianshu.UploadTargetsSyncPacket;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.EnumMap;
import java.util.Map;
import com.moakiee.ae2lt.overload.runtime.pattern.SourcePatternSnapshot;
import net.minecraft.world.entity.player.Player;
import org.anti_ad.mc.ipn.api.IPNIgnore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@IPNIgnore
public class TianshuPatternEncodingTermMenu extends PatternEncodingTermMenu implements TianshuMaintenanceMenu {
    private static final int MAX_ACTION_SLOTS = 64;
    private static final StreamCodec<RegistryFriendlyByteBuf, TianshuEncodingMode> MODE_ACTION_CODEC =
            StreamCodec.of((buf, mode) -> buf.writeEnum(mode),
                    buf -> buf.readEnum(TianshuEncodingMode.class));
    private static final StreamCodec<RegistryFriendlyByteBuf, ProcessingPatternEncodingType.AdvancedConfig>
            ADVANCED_ACTION_CODEC = StreamCodec.of(
                    (buf, config) -> buf.writeVarIntArray(config.directions()),
                    buf -> new ProcessingPatternEncodingType.AdvancedConfig(buf.readVarIntArray(MAX_ACTION_SLOTS)));
    private static final StreamCodec<RegistryFriendlyByteBuf, ProcessingPatternEncodingType.OverloadConfig>
            OVERLOAD_ACTION_CODEC = StreamCodec.of(
                    (buf, config) -> {
                        buf.writeVarIntArray(config.inputIdOnly());
                        buf.writeVarIntArray(config.outputIdOnly());
                    },
                    buf -> new ProcessingPatternEncodingType.OverloadConfig(
                            buf.readVarIntArray(MAX_ACTION_SLOTS), buf.readVarIntArray(MAX_ACTION_SLOTS)));
    private static final StreamCodec<RegistryFriendlyByteBuf, ClosedLoopMemberEdit> MEMBER_EDIT_CODEC =
            StreamCodec.of((buf, edit) -> {
                buf.writeVarInt(edit.slot());
                buf.writeVarLong(edit.copies());
            }, buf -> new ClosedLoopMemberEdit(buf.readVarInt(), buf.readVarLong()));
    private static final StreamCodec<RegistryFriendlyByteBuf, ClosedLoopMemberMove> MEMBER_MOVE_CODEC =
            StreamCodec.of((buf, move) -> {
                buf.writeVarInt(move.slot());
                buf.writeVarInt(move.direction());
            }, buf -> new ClosedLoopMemberMove(buf.readVarInt(), buf.readVarInt()));
    private static final StreamCodec<RegistryFriendlyByteBuf, ClosedLoopMultiplierEdit> MULTIPLIER_EDIT_CODEC =
            StreamCodec.of((buf, edit) -> {
                buf.writeVarInt(edit.execution());
                buf.writeVarInt(edit.stored());
            }, buf -> new ClosedLoopMultiplierEdit(buf.readVarInt(), buf.readVarInt()));
    private static final StreamCodec<RegistryFriendlyByteBuf, TianshuMaintenanceSession.MaintenanceAction> MAINTENANCE_ACTION_CODEC =
            StreamCodec.of((buf, action) -> {
                buf.writeVarInt(action.selectionRevision());
                buf.writeUUID(action.ruleId());
                buf.writeBoolean(action.cancel());
            }, buf -> new TianshuMaintenanceSession.MaintenanceAction(buf.readVarInt(), buf.readUUID(), buf.readBoolean()));
    private static final Logger DUPLICATE_LOG =
            LoggerFactory.getLogger("ae2lt/TianshuDuplicate");
    public static final int CLOSED_LOOP_MEMBER_SLOTS = ClosedLoopDraftSync.MEMBER_SLOTS;
    public static final int CLOSED_LOOP_OUTPUT_SLOTS = ClosedLoopDraftSync.OUTPUT_SLOTS;
    public static final int CLOSED_LOOP_RESULT_SLOTS = ClosedLoopResultPage.MAX_RESULTS;
    private static final int CLOSED_LOOP_OFFSCREEN = -10000;
    private static final MenuTypeBuilder.MenuFactory<
            TianshuPatternEncodingTermMenu, TianshuPatternTerminalHost> FACTORY =
            TianshuPatternEncodingTermMenu::new;
    public static final MenuType<TianshuPatternEncodingTermMenu> TYPE = MenuTypeBuilder
            .create(FACTORY, TianshuPatternTerminalHost.class)
            .buildUnregistered(Identifier.fromNamespaceAndPath(
                    AE2LightningTech.MODID, "tianshu_pattern_encoding_terminal"));

    @GuiSync(110)
    public TianshuEncodingMode tianshuMode = TianshuEncodingMode.CRAFTING;

    @GuiSync(111)
    public ProcessingPatternEncodingType processingEncodingType = ProcessingPatternEncodingType.NORMAL;
    @GuiSync(113)
    public int closedLoopCandidateCount;
    @GuiSync(114)
    public int closedLoopCandidateIndex;
    @GuiSync(115)
    public int closedLoopExecutionSeedMultiplier = 1;
    @GuiSync(116)
    public int uploadState;
    @GuiSync(117)
    public boolean maintenanceAvailable;
    @GuiSync(122)
    public boolean maintainableView;
    @Nullable private TianshuTerminalViewMode clientViewMode;
    @GuiSync(123)
    public boolean encodedClosedLoop;
    @GuiSync(124)
    public int triggeredUploadAck;
    @GuiSync(146)
    public boolean canUndoUpload;
    /** 0=none, 1=member cannot be decoded, 2=other invalid closed-loop declaration. */
    @GuiSync(125)
    public int closedLoopEncodeState;
    @GuiSync(130)
    public int tianshuSelectionRevision;
    @GuiSync(131)
    public int closedLoopStoredTaskMultiplier = 1;
    /** Read-only compatibility mirror for integrations compiled against the single multiplier. */
    @Deprecated
    @GuiSync(132)
    public int closedLoopSeedMultiplier = 1;
    @GuiSync(133)
    public ClosedLoopDraftSync closedLoopDraftSync = ClosedLoopDraftSync.empty();
    @GuiSync(134)
    public ClosedLoopDraftStatus closedLoopDraftStatus = ClosedLoopDraftStatus.EMPTY;
    @GuiSync(135)
    public int closedLoopExternalInputCount;
    @GuiSync(136)
    public int closedLoopSeedInputCount;
    @GuiSync(137)
    public boolean seedRefillAvailable;
    @GuiSync(138)
    public SeedRefillSync seedRefillSync = SeedRefillSync.none();
    @GuiSync(139)
    public ProcessingPatternTerminalDraft processingDraftSync =
            ProcessingPatternTerminalDraft.empty();
    @GuiSync(140)
    public int closedLoopResultRevision;
    @GuiSync(141)
    public OmniversalPatternDraft omniversalDraft = OmniversalPatternDraft.empty();
    @GuiSync(142)
    public String omniversalStatus = "ae2lt.tianshu.omniversal.choose";

    protected final TianshuPatternTerminalHost tianshuHost;
    private final TianshuMaintenanceSession maintenanceSession;
    @Nullable private TianshuTerminalTarget boundTianshuTarget;
    private final PatternConversionService conversionService = new PatternConversionService();
    private ItemStack configuredSource = ItemStack.EMPTY;
    private List<ClosedLoopDiscoveryCandidate> closedLoopCandidates = List.of();
    private List<ClosedLoopMemberPattern> closedLoopDraftMembers = List.of();
    @Nullable private AEKey closedLoopMainOutput;
    private final AppEngInternalInventory closedLoopMemberInventory;
    private final AppEngInternalInventory closedLoopOutputInventory;
    private final AppEngInternalInventory globalReserveMarkInventory;
    private final FakeSlot globalReserveMarkSlot;
    private final List<AppEngSlot> closedLoopMemberSlots = new ArrayList<>();
    private final List<AppEngSlot> closedLoopOutputSlots = new ArrayList<>();
    private List<GenericStack> closedLoopExternalInputs = List.of();
    private List<GenericStack> closedLoopSeeds = List.of();
    private final Map<ClosedLoopResultPage.Kind, ClosedLoopResultPage> closedLoopResultPages =
            new EnumMap<>(ClosedLoopResultPage.Kind.class);
    private final long[] closedLoopMemberCopies = new long[CLOSED_LOOP_MEMBER_SLOTS];
    private final int[] closedLoopOutputRoles = new int[CLOSED_LOOP_OUTPUT_SLOTS];
    private boolean closedLoopBulkUpdating;
    private boolean closedLoopDraftDirty;
    private boolean closedLoopDraftRepresentsEncoded;
    @Nullable private ClosedLoopPatternPayload closedLoopPreparedPayload;
    private List<PatternContainer> uploadTargets = List.of();
    /** Server-side slot bindings captured by the same refresh that produced uploadTargetGroups. */
    private Map<PatternContainerGroup, List<BoundUploadSlot>> boundUploadTargets = Map.of();
    private ItemStack boundUploadPattern = ItemStack.EMPTY;
    private ItemStack boundUploadLivePattern = ItemStack.EMPTY;
    private int boundUploadRevision;
    private ItemStack lastAutoUploadPattern = ItemStack.EMPTY;
    private ItemStack lastAutoUploadContents = ItemStack.EMPTY;
    private List<TianshuUploadTargetData> uploadTargetGroups = List.of();
    private int uploadTargetsRevision;
    private int uploadTargetRequestId;
    private int receivedUploadTargetRequestId;
    private boolean pendingTriggeredUpload;
    private boolean pendingDirectUpload;
    private int pendingTriggeredUploadUntil;
    private int expectedTriggeredUploadAck;
    private boolean encodedUploadTargetsRequested;
    private int expectedEncodedUploadTargetRequestId;
    private final com.moakiee.ae2lt.logic.tianshu.terminal.TianshuPatternUploadUndo uploadUndo;
    /** Prevents a committed encoding result from being mistaken for a manually inserted pattern. */
    private boolean ae2EncodingInProgress;
    /** Exact encoded stack that still represents one blank pattern extracted by this menu. */
    private ItemStack refundableEncodedPattern = ItemStack.EMPTY;
    private final appeng.util.ConfigInventory omniversalInputs;
    private final appeng.util.ConfigInventory omniversalOutputs;
    private final appeng.util.ConfigInventory omniversalMolds;
    private final appeng.menu.slot.FakeSlot[] omniversalInputSlots;
    private final appeng.menu.slot.FakeSlot[] omniversalOutputSlots;
    private final appeng.menu.slot.FakeSlot[] omniversalMoldSlots;
    private boolean omniversalBulkUpdating;

    public TianshuPatternEncodingTermMenu(
            int id, Inventory inventory, TianshuPatternTerminalHost host) {
        this(TYPE, id, inventory, host);
    }

    protected TianshuPatternEncodingTermMenu(
            MenuType<?> type, int id, Inventory inventory, TianshuPatternTerminalHost host) {
        super(type, id, inventory, host, true);
        this.tianshuHost = host;
        this.uploadUndo = inventory.player.getData(
                com.moakiee.ae2lt.registry.ModAttachmentTypes.TIANSHU_UPLOAD_UNDO);
        this.maintenanceSession = new TianshuMaintenanceSession(this, this::resolveBoundTianshu,
                () -> tianshuSelectionRevision, action -> sendClientAction(new appeng.menu.guisync.ClientActionKey<>("maintenanceAction"), action));
        omniversalInputs = appeng.util.ConfigInventory.configStacks(getProcessingInputSlots().length)
                .allowOverstacking(true).changeListener(this::persistOmniversalSlots).build();
        omniversalOutputs = appeng.util.ConfigInventory.configStacks(getProcessingOutputSlots().length)
                .allowOverstacking(true).changeListener(this::persistOmniversalSlots).build();
        omniversalMolds = appeng.util.ConfigInventory.configTypes(getProcessingOutputSlots().length)
                .supportedType(appeng.api.stacks.AEKeyType.items()).changeListener(this::persistOmniversalSlots).build();
        omniversalInputSlots = addOmniversalSlots(omniversalInputs, Ae2ltSlotSemantics.TIANSHU_OMNIVERSAL_INPUTS);
        omniversalOutputSlots = addOmniversalSlots(omniversalOutputs, Ae2ltSlotSemantics.TIANSHU_OMNIVERSAL_OUTPUTS);
        omniversalMoldSlots = addOmniversalSlots(omniversalMolds, Ae2ltSlotSemantics.TIANSHU_OMNIVERSAL_MOLDS);
        for (var slot : omniversalMoldSlots) slot.setHideAmount(true);
        this.closedLoopMemberInventory = new AppEngInternalInventory(new InternalInventoryHost() {
            @Override
            public void saveChangedInventory(AppEngInternalInventory inv) {
                if (!closedLoopBulkUpdating) {
                    closedLoopDraftRepresentsEncoded = false;
                    closedLoopDraftDirty = true;
                }
            }

            @Override
            public boolean isClientSide() {
                return TianshuPatternEncodingTermMenu.this.isClientSide();
            }
        }, CLOSED_LOOP_MEMBER_SLOTS, 1);
        this.closedLoopOutputInventory = new AppEngInternalInventory(null, CLOSED_LOOP_OUTPUT_SLOTS, 1);
        this.globalReserveMarkInventory = new AppEngInternalInventory(null, 1, 1);
        this.globalReserveMarkSlot = new FakeSlot(globalReserveMarkInventory, 0);
        globalReserveMarkSlot.x = CLOSED_LOOP_OFFSCREEN;
        globalReserveMarkSlot.y = CLOSED_LOOP_OFFSCREEN;
        globalReserveMarkSlot.setIcon(Icon.BACKGROUND_PRIMARY_OUTPUT);
        addSlot(globalReserveMarkSlot, Ae2ltSlotSemantics.TIANSHU_GLOBAL_RESERVE_MARK);
        for (int i = 0; i < CLOSED_LOOP_MEMBER_SLOTS; i++) {
            var slot = new ClosedLoopMemberSlot(closedLoopMemberInventory, i);
            slot.x = CLOSED_LOOP_OFFSCREEN;
            slot.y = CLOSED_LOOP_OFFSCREEN;
            addSlot(slot, Ae2ltSlotSemantics.TIANSHU_CLOSED_LOOP_MEMBER);
            closedLoopMemberSlots.add(slot);
        }
        for (int i = 0; i < CLOSED_LOOP_OUTPUT_SLOTS; i++) {
            AppEngSlot slot;
            if (i == 0) {
                slot = new ClosedLoopOutputSlot(closedLoopOutputInventory);
                slot.setIcon(Icon.BACKGROUND_PRIMARY_OUTPUT);
                slot.setEmptyTooltip(() -> List.of(net.minecraft.network.chat.Component.translatable(
                        "ae2lt.tianshu.closed_loop.primary_output_mark.tooltip")));
            } else {
                slot = new ClosedLoopReadonlySlot(closedLoopOutputInventory, i);
                slot.setEmptyTooltip(() -> List.of(net.minecraft.network.chat.Component.translatable(
                        "ae2lt.tianshu.closed_loop.byproduct_output.tooltip")));
            }
            slot.x = CLOSED_LOOP_OFFSCREEN;
            slot.y = CLOSED_LOOP_OFFSCREEN;
            addSlot(slot, Ae2ltSlotSemantics.TIANSHU_CLOSED_LOOP_OUTPUT_MARK);
            closedLoopOutputSlots.add(slot);
        }
        this.boundTianshuTarget = inventory.player.level().isClientSide()
                ? null : host.selectTianshuTarget();
        if (boundTianshuTarget != null) tianshuSelectionRevision = 1;
        this.tianshuMode = host.getTianshuEncodingMode();
        if (!inventory.player.level().isClientSide()) {
            if (tianshuMode == TianshuEncodingMode.OMNIVERSAL && !UselessModCompat.isLoaded()) {
                applyTianshuModeState(TianshuEncodingMode.CRAFTING);
            }
            omniversalDraft = host.getOmniversalPatternDraft();
            restoreOmniversalSlots();
            if (!omniversalDraft.isEmpty()) {
                configuredSource = host.getLogic().getEncodedPatternInv().getStackInSlot(0).copy();
                omniversalStatus = "ae2lt.tianshu.omniversal.selected";
            }
            restoreProcessingDraft(host.getProcessingPatternTerminalDraft());
            restoreClosedLoopDraft(host.getClosedLoopTerminalDraft());
        }
        registerClientAction(new appeng.menu.guisync.ClientActionKey<TianshuEncodingMode>("setTianshuMode"), MODE_ACTION_CODEC, this::setTianshuModeServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Integer>("multiplyProcessing"), net.minecraft.network.codec.ByteBufCodecs.VAR_INT, this::multiplyProcessingServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<ProcessingPatternEncodingType.AdvancedConfig>("armAdvancedEncoding"),
                ADVANCED_ACTION_CODEC, this::armAdvancedEncodingServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<ProcessingPatternEncodingType.OverloadConfig>("armOverloadEncoding"),
                OVERLOAD_ACTION_CODEC, this::armOverloadEncodingServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("resetProcessingEncoding"), this::resetProcessingEncodingServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Integer>("selectClosedLoopCandidate"), net.minecraft.network.codec.ByteBufCodecs.VAR_INT, this::selectClosedLoopCandidateServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Integer>("changeClosedLoopExecutionSeedMultiplier"), net.minecraft.network.codec.ByteBufCodecs.VAR_INT, this::changeClosedLoopExecutionSeedMultiplierServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Integer>("changeClosedLoopSeedMultiplier"), net.minecraft.network.codec.ByteBufCodecs.VAR_INT, this::changeClosedLoopSeedMultiplierServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Integer>("changeClosedLoopStoredTaskMultiplier"), net.minecraft.network.codec.ByteBufCodecs.VAR_INT, this::changeClosedLoopStoredTaskMultiplierServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<ClosedLoopMemberEdit>("setClosedLoopMemberCopies"), MEMBER_EDIT_CODEC,
                this::setClosedLoopMemberCopiesServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<ClosedLoopMemberMove>("moveClosedLoopMember"), MEMBER_MOVE_CODEC,
                this::moveClosedLoopMemberServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<ClosedLoopMultiplierEdit>("setClosedLoopMultipliers"), MULTIPLIER_EDIT_CODEC,
                this::setClosedLoopMultipliersServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("autoFillClosedLoop"), this::autoFillClosedLoopServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("cycleClosedLoopOutput"), this::cycleClosedLoopOutputServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("refillClosedLoopSeeds"), this::refillClosedLoopSeedsServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("clearClosedLoopDraft"), this::clearClosedLoopDraftServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Boolean>("encodeTianshu"), net.minecraft.network.codec.ByteBufCodecs.BOOL, this::encodeServerWithOptions);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Integer>("uploadEncodedPattern"), net.minecraft.network.codec.ByteBufCodecs.VAR_INT, this::uploadEncodedPatternServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Boolean>("setMaintainableView"), net.minecraft.network.codec.ByteBufCodecs.BOOL, this::setMaintainableView);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<TianshuTerminalViewMode>("setTerminalViewMode"), net.minecraft.network.codec.StreamCodec.of((buf, value) -> buf.writeEnum(value), buf -> buf.readEnum(TianshuTerminalViewMode.class)), this::setTerminalViewMode);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<TianshuMaintenanceSession.MaintenanceAction>("maintenanceAction"), com.moakiee.ae2lt.menu.TianshuMaintenanceSession.ACTION_CODEC, maintenanceSession::maintenanceActionServer);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("clearOmniversalDraft"), this::clearOmniversalDraft);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("cycleOmniversalOutput"), this::cycleOmniversalOutput);
        registerClientAction(new appeng.menu.guisync.ClientActionKey<Void>("undoLastUpload"), this::undoLastUpload);
    }

    @Override
    public void clicked(int slotId, int button, ContainerInput type, Player player) {
        // Creative clone reads getItem() without consulting mayPickup().
        if (slotId >= 0 && slotId < slots.size() && slots.get(slotId) instanceof TianshuBlankPatternSlot) return;
        super.clicked(slotId, button, type, player);
    }

    @Override
    public void broadcastChanges() {
        if (isServerSide()) {
            canUndoUpload = uploadUndo.available();
            returnHiddenBlankPatternsToNetwork();
            tianshuMode = tianshuHost.getTianshuEncodingMode();
            var selected = resolveOrBindTianshu();
            maintenanceAvailable = selected != null
                    && selected.getFunctionProfile().supportsInventoryMaintenance();
            seedRefillAvailable = selected != null && selected.isFormed()
                    && selected.getFunctionProfile().supportsClosedLoopSeeds();
            if (!ae2EncodingInProgress) refreshDerivedConfiguration();
            refreshProcessingDraftBinding();
            if (closedLoopDraftDirty) rebuildClosedLoopDraft();
            closedLoopSeedMultiplier = closedLoopExecutionSeedMultiplier;
            refreshClosedLoopDraftSync();
            persistClosedLoopDraft();
            persistOmniversalSlots();
            // Additional pages have no AE2 EncodingMode. Keep the inherited menu field
            // aligned with the logic without routing the old native mode through our override.
            if (!tianshuMode.isAe2Mode()
                    && getMode() != tianshuHost.getLogic().getMode()) {
                super.setMode(tianshuHost.getLogic().getMode());
            }
        }
        broadcastParentChanges();
        if (isServerSide() && !(this instanceof com.moakiee.ae2lt.menu.extension.EmbeddedTerminalMenu)) {
            maintenanceSession.sendMaintenanceSummaryIfNeeded();
        }
    }

    private void broadcastParentChanges() {
        super.broadcastChanges();
    }

    @Override
    public void removed(Player player) {
        if (isClientSide()) {
            com.moakiee.ae2lt.client.tianshu.TianshuRecipeTransferContext.remember(this);
        }
        if (isServerSide()) {
            lastAutoUploadPattern = lastAutoUploadContents = ItemStack.EMPTY;
            if (closedLoopDraftDirty && tianshuMode == TianshuEncodingMode.CLOSED_LOOP) {
                rebuildClosedLoopDraft();
            }
            persistClosedLoopDraft();
        }
        super.removed(player);
    }

    /** Resolves only the machine captured when this server menu opened. */
    @Nullable
    private com.moakiee.ae2lt.logic.tianshu.terminal.TianshuTerminalEndpoint resolveBoundTianshu() {
        return tianshuHost.resolveTianshuTarget(boundTianshuTarget);
    }

    @Override
    public void setMode(EncodingMode mode) {
        if (mode == null) {
            super.setMode(null);
            return;
        }
        var extended = TianshuEncodingMode.fromAe2(mode);
        if (isClientSide()) {
            // AE2's recipe-viewer helper immediately follows this mode change with fake-slot
            // updates and may encode in the same input event. Send its authoritative logic-mode
            // action before the Tianshu mirror so the server never observes a stale native mode.
            super.setMode(mode);
            sendClientAction(new appeng.menu.guisync.ClientActionKey<>("setTianshuMode"), extended);
        } else {
            alignNativeModeServer(extended, mode);
        }
    }

    public boolean consumeTriggeredUpload() {
        if (!isClientSide() || !pendingTriggeredUpload) return false;
        expirePendingTriggeredUpload();
        if (triggeredUploadAck == expectedTriggeredUploadAck) return false;
        pendingTriggeredUpload = false;
        return true;
    }

    public boolean hasPendingDirectUpload() {
        if (!isClientSide()) return false;
        expirePendingTriggeredUpload();
        return pendingTriggeredUpload && pendingDirectUpload;
    }

    public boolean hasTriggeredUploadAck() {
        if (!isClientSide() || !pendingTriggeredUpload) return false;
        expirePendingTriggeredUpload();
        return pendingTriggeredUpload && triggeredUploadAck != expectedTriggeredUploadAck;
    }

    public boolean hasFreshUploadTargetsAfterEncoding() {
        return isClientSide()
                && encodedUploadTargetsRequested
                && receivedUploadTargetRequestId == expectedEncodedUploadTargetRequestId;
    }

    /**
     * Requests provider availability only after the newly encoded pattern has reached the client.
     * Availability depends on the encoded stack, so a request sent before encoding would report
     * every provider as unwritable when the result slot was initially empty.
     */
    public boolean requestUploadTargetsAfterEncoding() {
        if (!isClientSide() || !hasTriggeredUploadAck()) return false;
        if (!encodedUploadTargetsRequested) {
            encodedUploadTargetsRequested = true;
            expectedEncodedUploadTargetRequestId = requestUploadTargetsWithId();
        }
        return true;
    }

    public boolean consumeDirectUploadRequest() {
        boolean direct = pendingDirectUpload;
        pendingDirectUpload = false;
        encodedUploadTargetsRequested = false;
        return direct;
    }

    /** Entering alias management must also cancel an encoding acknowledgement still in flight. */
    public void cancelPendingClientUpload() {
        if (!isClientSide()) return;
        pendingTriggeredUpload = false;
        pendingDirectUpload = false;
        encodedUploadTargetsRequested = false;
    }

    public void clearClientUploadSelectionState() {
        if (!isClientSide()) return;
        cancelPendingClientUpload();
        uploadTargetGroups = List.of();
        uploadTargetsRevision++;
    }

    private void expirePendingTriggeredUpload() {
        if (pendingTriggeredUpload && getPlayer().tickCount > pendingTriggeredUploadUntil) {
            pendingTriggeredUpload = false;
            pendingDirectUpload = false;
            encodedUploadTargetsRequested = false;
        }
    }

    public void setTianshuMode(TianshuEncodingMode mode) {
        if (mode == null) return;
        if (isClientSide()) {
            tianshuMode = mode;
            sendClientAction(new appeng.menu.guisync.ClientActionKey<>("setTianshuMode"), mode);
        } else {
            setTianshuModeServer(mode);
        }
    }

    private void setTianshuModeServer(TianshuEncodingMode mode) {
        if (!isServerSide() || mode == null) return;
        if (mode == TianshuEncodingMode.OMNIVERSAL && !UselessModCompat.isLoaded()) return;
        if (mode.ae2Mode() != null) {
            alignNativeModeServer(mode, mode.ae2Mode());
        } else {
            applyTianshuModeState(mode);
        }
        broadcastChanges();
    }

    private void alignNativeModeServer(TianshuEncodingMode mode, EncodingMode nativeMode) {
        applyTianshuModeState(mode);
        var logic = tianshuHost.getLogic();
        if (logic.getMode() != nativeMode) logic.setMode(nativeMode);
        if (getMode() != nativeMode) super.setMode(nativeMode);
    }

    private void applyTianshuModeState(TianshuEncodingMode mode) {
        if (tianshuMode != mode && tianshuHost != null) {
            UselessModCompat.clearPendingRecipe(tianshuHost.getLogic());
        }
        if (tianshuMode != mode) resetProcessingEncodingType();
        tianshuMode = mode;
        tianshuHost.setTianshuEncodingMode(mode);
    }

    /** A recipe viewer selects a fully bound native recipe. */
    public void selectOmniversalPattern(ItemStack pattern) {
        if (!UselessModCompat.isLoaded() || !UselessModCompat.isOmniversalPattern(pattern)) return;
        if (isClientSide()) {
            clearClientUploadSelectionState();
            com.moakiee.ae2lt.client.tianshu.TianshuRecipeTransferContext.clear(this);
            omniversalDraft = new OmniversalPatternDraft(pattern);
            restoreOmniversalSlots();
            tianshuMode = TianshuEncodingMode.OMNIVERSAL;
            omniversalStatus = "ae2lt.tianshu.omniversal.selected";
            net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new SelectOmniversalPatternPacket(containerId, pattern.copyWithCount(1)));
            return;
        }
        var encoded = UselessModCompat.encodeDraft(new OmniversalPatternDraft(pattern), getPlayer().level());
        if (encoded.isEmpty()) {
            configuredSource = tianshuHost.getLogic().getEncodedPatternInv().getStackInSlot(0).copy();
            applyTianshuModeState(TianshuEncodingMode.OMNIVERSAL);
            omniversalDraft = OmniversalPatternDraft.empty();
            restoreOmniversalSlots();
            tianshuHost.setOmniversalPatternDraft(omniversalDraft);
            UselessModCompat.clearPendingRecipe(tianshuHost.getLogic());
            omniversalStatus = "ae2lt.tianshu.omniversal.invalid";
            notifyEncodingFailure(omniversalStatus);
            broadcastChanges();
            return;
        }
        // Selecting a new draft does not load an older item still sitting in the result slot.
        configuredSource = tianshuHost.getLogic().getEncodedPatternInv().getStackInSlot(0).copy();
        applyTianshuModeState(TianshuEncodingMode.OMNIVERSAL);
        UselessModCompat.clearPendingRecipe(tianshuHost.getLogic());
        omniversalDraft = new OmniversalPatternDraft(encoded);
        restoreOmniversalSlots();
        tianshuHost.setOmniversalPatternDraft(omniversalDraft);
        omniversalStatus = "ae2lt.tianshu.omniversal.selected";
        uploadState = 0;
        broadcastChanges();
    }

    public void clearOmniversalDraft() {
        if (isClientSide()) {
            sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("clearOmniversalDraft"));
            return;
        }
        omniversalDraft = OmniversalPatternDraft.empty();
        restoreOmniversalSlots();
        tianshuHost.setOmniversalPatternDraft(omniversalDraft);
        UselessModCompat.clearPendingRecipe(tianshuHost.getLogic());
        omniversalStatus = "ae2lt.tianshu.omniversal.choose";
        broadcastChanges();
    }

    private appeng.menu.slot.FakeSlot[] addOmniversalSlots(
            appeng.util.ConfigInventory inventory, appeng.menu.SlotSemantic semantic) {
        var slots = new appeng.menu.slot.FakeSlot[inventory.size()];
        var wrapper = inventory.createMenuWrapper();
        for (int i = 0; i < slots.length; i++) {
            slots[i] = new appeng.menu.slot.FakeSlot(wrapper, i);
            slots[i].x = CLOSED_LOOP_OFFSCREEN;
            slots[i].y = CLOSED_LOOP_OFFSCREEN;
            addSlot(slots[i], semantic);
        }
        return slots;
    }

    public appeng.menu.slot.FakeSlot[] getOmniversalInputSlots() {
        return omniversalInputSlots;
    }

    public appeng.menu.slot.FakeSlot[] getOmniversalOutputSlots() {
        return omniversalOutputSlots;
    }

    public boolean canCycleOmniversalOutputs() {
        return tianshuMode == TianshuEncodingMode.OMNIVERSAL
                && java.util.Arrays.stream(omniversalOutputSlots).filter(Slot::hasItem).count() > 1;
    }

    /** Rotate occupied output slots together, preserving exact item/fluid amounts and empty slots. */
    public void cycleOmniversalOutput() {
        if (!canCycleOmniversalOutputs()) return;
        if (isClientSide()) {
            sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("cycleOmniversalOutput"));
            return;
        }
        var occupied = new ArrayList<Integer>();
        var outputs = new ArrayList<GenericStack>();
        for (int i = 0; i < omniversalOutputs.size(); i++) {
            var output = omniversalOutputs.getStack(i);
            if (output != null) {
                occupied.add(i);
                outputs.add(output);
            }
        }
        omniversalBulkUpdating = true;
        try {
            for (int i = 0; i < occupied.size(); i++) {
                omniversalOutputs.setStack(occupied.get(i), outputs.get((i + 1) % outputs.size()));
            }
        } finally {
            omniversalBulkUpdating = false;
        }
        persistOmniversalSlots();
        broadcastChanges();
    }

    public appeng.menu.slot.FakeSlot[] getOmniversalMoldSlots() {
        return omniversalMoldSlots;
    }

    /** Reuse the processing amount editor and container-to-fluid actions for the independent draft. */
    @Override
    public boolean isProcessingPatternSlot(@Nullable Slot slot) {
        if (slot == null) return false;
        if (tianshuMode != TianshuEncodingMode.OMNIVERSAL) return super.isProcessingPatternSlot(slot);
        var semantic = getSlotSemantic(slot);
        return semantic == Ae2ltSlotSemantics.TIANSHU_OMNIVERSAL_INPUTS
                || semantic == Ae2ltSlotSemantics.TIANSHU_OMNIVERSAL_OUTPUTS;
    }

    /** Inputs and reusable molds can show the network's craftable marker; outputs cannot. */
    public boolean isPatternIngredientSlot(@Nullable Slot slot) {
        if (slot == null) return false;
        var semantic = getSlotSemantic(slot);
        return semantic == SlotSemantics.CRAFTING_GRID
                || semantic == SlotSemantics.PROCESSING_INPUTS
                || semantic == Ae2ltSlotSemantics.TIANSHU_OMNIVERSAL_INPUTS
                || semantic == Ae2ltSlotSemantics.TIANSHU_OMNIVERSAL_MOLDS
                || semantic == SlotSemantics.SMITHING_TABLE_ADDITION
                || semantic == SlotSemantics.SMITHING_TABLE_BASE
                || semantic == SlotSemantics.SMITHING_TABLE_TEMPLATE
                || semantic == SlotSemantics.STONECUTTING_INPUT;
    }

    private void restoreOmniversalSlots() {
        var data = omniversalDraft.pattern().get(appeng.api.ids.AEComponents.ENCODED_PROCESSING_PATTERN);
        var molds = omniversalDraft.molds();
        if (molds == null) molds = UselessModCompat.preview(omniversalDraft, getPlayer().level()).molds();
        omniversalBulkUpdating = true;
        try {
            for (int i = 0; i < omniversalInputs.size(); i++) {
                omniversalInputs.setStack(i, data != null && i < data.sparseInputs().size()
                        ? data.sparseInputs().get(i) : null);
            }
            for (int i = 0; i < omniversalOutputs.size(); i++) {
                omniversalOutputs.setStack(i, data != null && i < data.sparseOutputs().size()
                        ? data.sparseOutputs().get(i) : null);
            }
            for (int i = 0; i < omniversalMolds.size(); i++) {
                omniversalMolds.setStack(i, i < molds.size() ? GenericStack.fromItemStack(molds.get(i)) : null);
            }
        } finally {
            omniversalBulkUpdating = false;
        }
    }

    private void persistOmniversalSlots() {
        if (omniversalBulkUpdating || !isServerSide()) return;
        var updated = omniversalDraft.withSlots(
                snapshotProcessingInventory(omniversalInputs), snapshotProcessingInventory(omniversalOutputs),
                java.util.Arrays.stream(omniversalMoldSlots).map(slot -> slot.getItem().copy()).toList());
        if (updated.equals(omniversalDraft)) return;
        omniversalDraft = updated;
        tianshuHost.setOmniversalPatternDraft(updated);
        omniversalStatus = "ae2lt.tianshu.omniversal.edited";
    }

    public void multiplyProcessing(int factor) {
        if (isClientSide()) sendClientAction(new appeng.menu.guisync.ClientActionKey<>("multiplyProcessing"), factor);
        else multiplyProcessingServer(factor);
    }

    private void multiplyProcessingServer(int factor) {
        if (!isServerSide() || tianshuMode != TianshuEncodingMode.PROCESSING || !validFactor(factor)) return;
        var logic = tianshuHost.getLogic();
        if (ProcessingPatternMultiplier.apply(
                logic.getEncodedInputInv(), logic.getEncodedOutputInv(), factor)) {
            broadcastChanges();
        }
    }

    private static boolean validFactor(int factor) {
        return factor == 2 || factor == 4 || factor == 5 || factor == 10
                || factor == -2 || factor == -4 || factor == -5 || factor == -10;
    }

    public void armAdvancedEncoding(ProcessingPatternEncodingType.AdvancedConfig config) {
        if (config == null) return;
        if (isClientSide()) {
            updateAdvancedEncodingConfig(config);
            sendClientAction(new appeng.menu.guisync.ClientActionKey<>("armAdvancedEncoding"), config);
        } else {
            armAdvancedEncodingServer(config);
        }
    }

    private void armAdvancedEncodingServer(ProcessingPatternEncodingType.AdvancedConfig config) {
        if (!isServerSide() || config == null || config.directions() == null
                || config.directions().length > getProcessingInputSlots().length
                || !validDirections(config.directions())
                || !AdvancedAECompat.isLoaded()
                || tianshuMode != TianshuEncodingMode.PROCESSING) return;
        updateAdvancedEncodingConfig(config);
        persistProcessingDraft();
        broadcastChanges();
    }

    public void armOverloadEncoding(ProcessingPatternEncodingType.OverloadConfig config) {
        if (config == null) return;
        if (isClientSide()) {
            updateOverloadEncodingConfig(config);
            sendClientAction(new appeng.menu.guisync.ClientActionKey<>("armOverloadEncoding"), config);
        } else {
            armOverloadEncodingServer(config);
        }
    }

    private void armOverloadEncodingServer(ProcessingPatternEncodingType.OverloadConfig config) {
        if (!isServerSide() || config == null
                || config.inputIdOnly() == null || config.outputIdOnly() == null
                || config.inputIdOnly().length > getProcessingInputSlots().length
                || config.outputIdOnly().length > getProcessingOutputSlots().length
                || !validSlots(config.inputIdOnly(), getProcessingInputSlots().length)
                || !validSlots(config.outputIdOnly(), getProcessingOutputSlots().length)
                || tianshuMode != TianshuEncodingMode.PROCESSING) return;
        updateOverloadEncodingConfig(config);
        persistProcessingDraft();
        broadcastChanges();
    }

    private void updateAdvancedEncodingConfig(
            ProcessingPatternEncodingType.AdvancedConfig config) {
        var inputs = snapshotProcessingInputs();
        var outputs = snapshotProcessingOutputs();
        var overload = processingDraftSync.matches(inputs, outputs)
                ? processingDraftSync.overloadConfig() : null;
        setProcessingDraft(inputs, outputs, config, overload);
    }

    private void updateOverloadEncodingConfig(
            ProcessingPatternEncodingType.OverloadConfig config) {
        var inputs = snapshotProcessingInputs();
        var outputs = snapshotProcessingOutputs();
        var advanced = processingDraftSync.matches(inputs, outputs)
                ? processingDraftSync.advancedConfig() : null;
        setProcessingDraft(inputs, outputs, advanced, config);
    }

    private void setProcessingDraft(
            List<GenericStack> inputs,
            List<GenericStack> outputs,
            @Nullable ProcessingPatternEncodingType.AdvancedConfig advanced,
            @Nullable ProcessingPatternEncodingType.OverloadConfig overload) {
        processingDraftSync = ProcessingPatternTerminalDraft.configured(
                inputs, outputs, advanced, overload);
        processingEncodingType = processingDraftSync.type();
    }

    @Nullable
    public ProcessingPatternEncodingType.AdvancedConfig getAdvancedEncodingConfig() {
        return processingDraftSync.advancedConfig();
    }

    @Nullable
    public ProcessingPatternEncodingType.OverloadConfig getOverloadEncodingConfig() {
        return processingDraftSync.overloadConfig();
    }

    private void resetProcessingEncodingType() {
        processingEncodingType = ProcessingPatternEncodingType.NORMAL;
        processingDraftSync = ProcessingPatternTerminalDraft.empty();
        if (isServerSide()) tianshuHost.setProcessingPatternTerminalDraft(null);
    }

    public void resetProcessingEncoding() {
        if (isClientSide()) {
            resetProcessingEncodingType();
            sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("resetProcessingEncoding"));
        } else {
            resetProcessingEncodingServer();
        }
    }

    private void resetProcessingEncodingServer() {
        if (!isServerSide()) return;
        resetProcessingEncodingType();
        broadcastChanges();
    }

    private void refreshProcessingDraftBinding() {
        if (processingEncodingType == ProcessingPatternEncodingType.NORMAL) return;
        if (tianshuMode != TianshuEncodingMode.PROCESSING
                || processingDraftSync.type() != processingEncodingType
                || !processingDraftSync.matches(
                        snapshotProcessingInputs(), snapshotProcessingOutputs())) {
            resetProcessingEncodingType();
        }
    }

    private void restoreProcessingDraft(@Nullable ProcessingPatternTerminalDraft draft) {
        if (draft == null) return;
        boolean supported = draft.type() != ProcessingPatternEncodingType.NORMAL
                && (!draft.type().hasAdvanced()
                        || AdvancedAECompat.isLoaded());
        if (tianshuMode == TianshuEncodingMode.PROCESSING
                && supported
                && draft.matches(snapshotProcessingInputs(), snapshotProcessingOutputs())) {
            processingDraftSync = draft;
            processingEncodingType = draft.type();
        } else {
            tianshuHost.setProcessingPatternTerminalDraft(null);
        }
    }

    private void persistProcessingDraft() {
        tianshuHost.setProcessingPatternTerminalDraft(
                processingEncodingType == ProcessingPatternEncodingType.NORMAL
                        ? null : processingDraftSync);
    }

    private List<GenericStack> snapshotProcessingInputs() {
        return snapshotProcessingInventory(tianshuHost.getLogic().getEncodedInputInv());
    }

    private List<GenericStack> snapshotProcessingOutputs() {
        return snapshotProcessingInventory(tianshuHost.getLogic().getEncodedOutputInv());
    }

    private static List<GenericStack> snapshotProcessingInventory(
            appeng.util.ConfigInventory inventory) {
        var result = new ArrayList<GenericStack>(inventory.size());
        for (int i = 0; i < inventory.size(); i++) result.add(inventory.getStack(i));
        return result;
    }

    private static boolean validDirections(int[] directions) {
        for (int direction : directions) {
            if (direction < 0 || direction > 6) return false;
        }
        return true;
    }

    private static boolean validSlots(int[] slots, int slotCount) {
        var seen = new boolean[slotCount];
        for (int slot : slots) {
            if (slot < 0 || slot >= slotCount || seen[slot]) return false;
            seen[slot] = true;
        }
        return true;
    }

    @Override
    public void clear() {
        if (isClientSide()) {
            com.moakiee.ae2lt.client.tianshu.TianshuRecipeTransferContext.clear(this);
            clearClientUploadSelectionState();
        }
        resetProcessingEncodingType();
        super.clear();
    }

    public List<AppEngSlot> getClosedLoopMemberSlots() {
        return closedLoopMemberSlots;
    }

    public List<AppEngSlot> getClosedLoopOutputSlots() {
        return closedLoopOutputSlots;
    }

    /**
     * Marks the first right-hand output slot from a client-side recipe-viewer transfer.
     * The regular fake-slot packet keeps the server authoritative.
     */
    public boolean markClosedLoopPrimaryOutput(ItemStack stack) {
        if (!isClientSide() || tianshuMode != TianshuEncodingMode.CLOSED_LOOP
                || stack == null || stack.isEmpty() || closedLoopOutputSlots.isEmpty()
                || GenericStack.fromItemStack(stack) == null) {
            return false;
        }
        ((ClosedLoopOutputSlot) closedLoopOutputSlots.getFirst()).setFilterTo(stack);
        return true;
    }

    public boolean hasClosedLoopPrimaryOutputMark() {
        return getMarkedClosedLoopPrimaryOutput() != null;
    }

    public FakeSlot getGlobalReserveMarkSlot() {
        return globalReserveMarkSlot;
    }

    public void requestClosedLoopResultPage(ClosedLoopResultPage.Kind kind, int offset) {
        if (!isClientSide() || kind == null) return;
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                new RequestClosedLoopResultPagePacket(containerId, kind, offset));
    }

    public void sendClosedLoopResultPage(
            ServerPlayer player, ClosedLoopResultPage.Kind kind, int offset) {
        if (!isServerSide() || player == null || kind == null) return;
        var source = kind == ClosedLoopResultPage.Kind.EXTERNAL_INPUTS
                ? closedLoopExternalInputs : closedLoopSeeds;
        PacketDistributor.sendToPlayer(player, new ClosedLoopResultPagePacket(
                containerId,
                ClosedLoopResultPage.from(closedLoopResultRevision, kind, source, offset)));
    }

    public void receiveClosedLoopResultPage(ClosedLoopResultPage page) {
        if (!isClientSide() || page == null || page.revision() < closedLoopResultRevision) return;
        closedLoopResultPages.put(page.kind(), page);
    }

    @Nullable
    public ClosedLoopResultPage getClosedLoopResultPage(
            ClosedLoopResultPage.Kind kind, int offset) {
        var page = closedLoopResultPages.get(kind);
        return page != null
                        && page.revision() == closedLoopResultRevision
                        && page.offset() == offset
                ? page : null;
    }

    public long getClosedLoopMemberCopies(int slot) {
        return slot >= 0 && slot < closedLoopMemberCopies.length
                ? closedLoopMemberCopies[slot] : 0L;
    }

    public int getClosedLoopOutputRole(int slot) {
        return slot >= 0 && slot < closedLoopOutputRoles.length
                ? closedLoopOutputRoles[slot] : 0;
    }

    public void setClosedLoopMemberCopies(int slot, long copies) {
        if (isClientSide()) {
            sendClientAction(new appeng.menu.guisync.ClientActionKey<>("setClosedLoopMemberCopies"), new ClosedLoopMemberEdit(slot, copies));
        } else {
            setClosedLoopMemberCopiesServer(new ClosedLoopMemberEdit(slot, copies));
        }
    }

    private void setClosedLoopMemberCopiesServer(ClosedLoopMemberEdit edit) {
        if (!isServerSide() || tianshuMode != TianshuEncodingMode.CLOSED_LOOP
                || edit == null || edit.slot() < 0 || edit.slot() >= CLOSED_LOOP_MEMBER_SLOTS
                || edit.copies() < 1L || edit.copies() == Long.MAX_VALUE) return;
        if (closedLoopMemberInventory.getStackInSlot(edit.slot()).isEmpty()) return;
        closedLoopMemberCopies[edit.slot()] = edit.copies();
        closedLoopDraftRepresentsEncoded = false;
        closedLoopDraftDirty = true;
        broadcastChanges();
    }

    public void moveClosedLoopMember(int slot, int direction) {
        if (isClientSide()) {
            sendClientAction(new appeng.menu.guisync.ClientActionKey<>("moveClosedLoopMember"), new ClosedLoopMemberMove(slot, direction));
        } else {
            moveClosedLoopMemberServer(new ClosedLoopMemberMove(slot, direction));
        }
    }

    private void moveClosedLoopMemberServer(ClosedLoopMemberMove move) {
        if (!isServerSide() || tianshuMode != TianshuEncodingMode.CLOSED_LOOP
                || move == null || (move.direction() != -1 && move.direction() != 1)) return;
        int source = move.slot();
        int target = source + move.direction();
        if (source < 0 || source >= CLOSED_LOOP_MEMBER_SLOTS
                || target < 0 || target >= CLOSED_LOOP_MEMBER_SLOTS) return;
        closedLoopBulkUpdating = true;
        try {
            var left = closedLoopMemberInventory.getStackInSlot(source).copy();
            var right = closedLoopMemberInventory.getStackInSlot(target).copy();
            closedLoopMemberInventory.setItemDirect(source, right);
            closedLoopMemberInventory.setItemDirect(target, left);
            long copies = closedLoopMemberCopies[source];
            closedLoopMemberCopies[source] = closedLoopMemberCopies[target];
            closedLoopMemberCopies[target] = copies;
        } finally {
            closedLoopBulkUpdating = false;
        }
        closedLoopDraftRepresentsEncoded = false;
        closedLoopDraftDirty = true;
        broadcastChanges();
    }

    public void setClosedLoopMultipliers(int execution, int stored) {
        if (isClientSide()) {
            sendClientAction(new appeng.menu.guisync.ClientActionKey<>("setClosedLoopMultipliers"), new ClosedLoopMultiplierEdit(execution, stored));
        } else {
            setClosedLoopMultipliersServer(new ClosedLoopMultiplierEdit(execution, stored));
        }
    }

    private void setClosedLoopMultipliersServer(ClosedLoopMultiplierEdit edit) {
        if (!isServerSide() || tianshuMode != TianshuEncodingMode.CLOSED_LOOP || edit == null
                || edit.execution() < 1 || edit.stored() < 1) return;
        closedLoopExecutionSeedMultiplier = edit.execution();
        closedLoopStoredTaskMultiplier = edit.stored();
        closedLoopSeedMultiplier = closedLoopExecutionSeedMultiplier;
        closedLoopDraftRepresentsEncoded = false;
        closedLoopDraftDirty = true;
        broadcastChanges();
    }

    public void selectClosedLoopCandidate(int delta) {
        if (isClientSide()) sendClientAction(new appeng.menu.guisync.ClientActionKey<>("selectClosedLoopCandidate"), delta);
        else selectClosedLoopCandidateServer(delta);
    }

    /** Discovers members from the marked primary output, or cycles candidates once discovered. */
    public void autoFillClosedLoop() {
        if (isClientSide()) sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("autoFillClosedLoop"));
        else autoFillClosedLoopServer();
    }

    /** Cycles the computed outputs so the next byproduct becomes the primary output. */
    public void cycleClosedLoopOutput() {
        if (isClientSide()) sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("cycleClosedLoopOutput"));
        else cycleClosedLoopOutputServer();
    }

    public boolean canCycleClosedLoopOutputs() {
        if (tianshuMode != TianshuEncodingMode.CLOSED_LOOP) return false;
        int outputCount = 0;
        for (int i = 0; i < CLOSED_LOOP_OUTPUT_SLOTS; i++) {
            if (!closedLoopOutputInventory.getStackInSlot(i).isEmpty()) outputCount++;
        }
        return outputCount > 1;
    }

    /** Clears the editable members and output marks. */
    public void clearClosedLoopDraft() {
        if (isClientSide()) sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("clearClosedLoopDraft"));
        else clearClosedLoopDraftServer();
    }

    private void clearClosedLoopDraftServer() {
        if (!isServerSide() || tianshuMode != TianshuEncodingMode.CLOSED_LOOP) return;
        resetClosedLoopDraft();
        uploadState = 0;
        seedRefillSync = SeedRefillSync.none();
        broadcastChanges();
    }

    private void autoFillClosedLoopServer() {
        if (!isServerSide() || tianshuMode != TianshuEncodingMode.CLOSED_LOOP) return;
        if (!closedLoopCandidates.isEmpty()) {
            selectClosedLoopCandidateServer(1);
            return;
        }
        var markedOutput = getMarkedClosedLoopPrimaryOutput();
        if (markedOutput == null) return;
        resetClosedLoopDraft();
        setClosedLoopPrimaryOutputMarker(markedOutput);
        refreshClosedLoops(markedOutput.what());
        broadcastChanges();
    }

    private void cycleClosedLoopOutputServer() {
        if (!isServerSide() || !canCycleClosedLoopOutputs()) return;
        var rotated = new ItemStack[CLOSED_LOOP_OUTPUT_SLOTS];
        for (int i = 0; i < CLOSED_LOOP_OUTPUT_SLOTS; i++) {
            rotated[i] = ItemStack.EMPTY;
            if (closedLoopOutputInventory.getStackInSlot(i).isEmpty()) continue;
            for (int offset = 1; offset < CLOSED_LOOP_OUTPUT_SLOTS; offset++) {
                var next = closedLoopOutputInventory.getStackInSlot(
                        (i + offset) % CLOSED_LOOP_OUTPUT_SLOTS);
                if (!next.isEmpty()) {
                    rotated[i] = next.copy();
                    break;
                }
            }
        }
        closedLoopBulkUpdating = true;
        try {
            java.util.Arrays.fill(closedLoopOutputRoles, 0);
            for (int i = 0; i < CLOSED_LOOP_OUTPUT_SLOTS; i++) {
                closedLoopOutputInventory.setItemDirect(i, rotated[i]);
                if (!rotated[i].isEmpty()) closedLoopOutputRoles[i] = i == 0 ? 1 : 2;
            }
        } finally {
            closedLoopBulkUpdating = false;
        }
        var primary = getMarkedClosedLoopPrimaryOutput();
        closedLoopMainOutput = primary != null ? primary.what() : null;
        closedLoopCandidates = List.of();
        closedLoopCandidateCount = 0;
        closedLoopCandidateIndex = 0;
        closedLoopDraftRepresentsEncoded = false;
        closedLoopDraftDirty = true;
        uploadState = 0;
        seedRefillSync = SeedRefillSync.none();
        broadcastChanges();
    }

    /** Tops up stored seeds for all enabled closed-loop patterns of the bound Tianshu. */
    public void refillClosedLoopSeeds() {
        if (isClientSide()) sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("refillClosedLoopSeeds"));
        else refillClosedLoopSeedsServer();
    }

    private void refillClosedLoopSeedsServer() {
        if (!isServerSide() || tianshuMode != TianshuEncodingMode.CLOSED_LOOP) return;
        var result = TianshuSeedRefillService.refillAll(resolveOrBindTianshu());
        seedRefillSync = SeedRefillSync.of(result);
        // The refill outcome is the newest status; stop showing the last upload result.
        uploadState = 0;
        broadcastChanges();
    }

    private void selectClosedLoopCandidateServer(int delta) {
        if (!isServerSide() || closedLoopCandidates.isEmpty()) return;
        closedLoopCandidateIndex = Math.floorMod(closedLoopCandidateIndex + Integer.signum(delta),
                closedLoopCandidates.size());
        fillClosedLoopDraftFromSelectedCandidate();
        broadcastChanges();
    }

    public void changeClosedLoopExecutionSeedMultiplier(int delta) {
        if (isClientSide()) sendClientAction(new appeng.menu.guisync.ClientActionKey<>("changeClosedLoopExecutionSeedMultiplier"), delta);
        else changeClosedLoopExecutionSeedMultiplierServer(delta);
    }

    private void changeClosedLoopExecutionSeedMultiplierServer(int delta) {
        if (!isServerSide() || delta == 0) return;
        closedLoopExecutionSeedMultiplier = adjustPositiveMultiplier(
                closedLoopExecutionSeedMultiplier, delta);
        closedLoopSeedMultiplier = closedLoopExecutionSeedMultiplier;
        closedLoopDraftRepresentsEncoded = false;
        closedLoopDraftDirty = true;
        broadcastChanges();
    }

    /** Legacy action name; changes only the per-job borrowed seed multiplier. */
    @Deprecated
    public void changeClosedLoopSeedMultiplier(int delta) {
        if (isClientSide()) sendClientAction(new appeng.menu.guisync.ClientActionKey<>("changeClosedLoopSeedMultiplier"), delta);
        else changeClosedLoopSeedMultiplierServer(delta);
    }

    private void changeClosedLoopSeedMultiplierServer(int delta) {
        changeClosedLoopExecutionSeedMultiplierServer(delta);
    }

    public void changeClosedLoopStoredTaskMultiplier(int delta) {
        if (isClientSide()) sendClientAction(new appeng.menu.guisync.ClientActionKey<>("changeClosedLoopStoredTaskMultiplier"), delta);
        else changeClosedLoopStoredTaskMultiplierServer(delta);
    }

    private void changeClosedLoopStoredTaskMultiplierServer(int delta) {
        if (!isServerSide() || delta == 0) return;
        closedLoopStoredTaskMultiplier = adjustPositiveMultiplier(
                closedLoopStoredTaskMultiplier, delta);
        closedLoopDraftRepresentsEncoded = false;
        closedLoopDraftDirty = true;
        broadcastChanges();
    }

    private static int adjustPositiveMultiplier(int value, int delta) {
        return (int) Math.max(1L, Math.min(Integer.MAX_VALUE, (long) value + delta));
    }

    /** Reclaims only this player's last upload in this menu session. */
    public void undoLastUpload() {
        if (isClientSide()) {
            cancelPendingClientUpload();
            sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("undoLastUpload"));
            return;
        }
        if (!(getPlayer() instanceof ServerPlayer player) || player.containerMenu != this || !stillValid(player)) return;
        var node = tianshuHost.getActionableNode();
        var grid = node != null && node.isActive() ? node.getGrid() : null;
        var result = uploadUndo.undo(grid, tianshuHost.getLogic().getEncodedPatternInv(), discoverUploadTargets());
        if (result == com.moakiee.ae2lt.logic.tianshu.terminal.TianshuPatternUploadUndo.Result.SUCCESS) {
            uploadState = 0;
            rememberAutoUploadPattern(tianshuHost.getLogic().getEncodedPatternInv().getStackInSlot(0));
            settleNetworkBlankCharge();
        }
        player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                "ae2lt.tianshu.upload.undo." + result.name().toLowerCase(java.util.Locale.ROOT)));
        broadcastChanges();
    }

    /** Uploads the encoded pattern through the shared terminal upload action. */
    public void uploadEncodedPattern() {
        if (isClientSide()) {
            uploadState = 2;
            sendClientAction(new appeng.menu.guisync.ClientActionKey<>("uploadEncodedPattern"), tianshuSelectionRevision);
        }
        else uploadEncodedPatternServer(tianshuSelectionRevision);
    }

    private void uploadEncodedPatternServer(int expectedSelectionRevision) {
        if (!isServerSide() || expectedSelectionRevision != tianshuSelectionRevision) return;
        uploadState = 2;
        var stack = tianshuHost.getLogic().getEncodedPatternInv().getStackInSlot(0);
        switch (TianshuPatternUploadRouting.classify(stack, getPlayer().level())) {
            case CLOSED_LOOP_STORAGE -> uploadClosedLoopPatternServer(stack);
            case OMNIVERSAL_FURNACE -> uploadOmniversalPatternServer(stack);
            case CRAFTING_ASSEMBLER -> {
                if (getPlayer() instanceof ServerPlayer player) {
                    uploadCraftingPatternServer(player, stack);
                } else {
                    finishUpload(false);
                }
            }
            case PROCESSING_PROVIDER, INVALID -> finishUpload(false);
        }
    }

    private void uploadOmniversalPatternServer(ItemStack stack) {
        if (!(getPlayer() instanceof ServerPlayer player)) {
            finishUpload(false);
            return;
        }
        String failureReason = "ae2lt.tianshu.omniversal.upload.no_target";
        var candidates = new ArrayList<OmniversalUploadTarget>();
        for (var target : discoverUploadTargets()) {
            var state = UselessModCompat.targetState(target, stack, player.level());
            if (state == null) continue;
            if (!state.supported() || !state.ready()) {
                if (failureReason.equals("ae2lt.tianshu.omniversal.upload.no_target")) {
                    failureReason = state.reason();
                }
                continue;
            }
            int slot = firstFreePatternSlot(target.getTerminalPatternInventory(), stack);
            if (slot < 0) {
                failureReason = "ae2lt.tianshu.omniversal.upload.full";
                continue;
            }
            candidates.add(new OmniversalUploadTarget(target, slot, state.multiblock()));
        }
        // Only machines with matching molds are eligible; preserve discovery order within each kind.
        candidates.sort(java.util.Comparator.comparing(OmniversalUploadTarget::multiblock).reversed());
        if (candidates.isEmpty()) {
            omniversalStatus = failureReason;
            finishUpload(false);
            notifyEncodingFailure(omniversalStatus);
            return;
        }
        var selected = candidates.getFirst();
        uploadToProvider(player, selected.target(), selected.slot(), stack);
        omniversalStatus = uploadState == 1
                ? "ae2lt.tianshu.omniversal.upload.success"
                : "ae2lt.tianshu.omniversal.upload.rejected";
        broadcastChanges();
    }

    private record OmniversalUploadTarget(PatternContainer target, int slot, boolean multiblock) {
    }

    private void uploadClosedLoopPatternServer(ItemStack stack) {
        if (!(stack.getItem() instanceof ClosedLoopPatternItem item)) {
            finishUpload(false);
            return;
        }
        var sourceInventory = tianshuHost.getLogic().getEncodedPatternInv();
        var removed = sourceInventory.extractItem(0, 1, false);
        if (removed.isEmpty() || !ItemStack.isSameItemSameComponents(stack, removed)) {
            if (!removed.isEmpty()) sourceInventory.addItems(removed);
            finishUpload(false);
            return;
        }
        var target = resolveOrBindTianshu();
        var payload = item.readPayload(removed, getPlayer().level()).orElse(null);
        var result = ClosedLoopPatternUploadService.upload(target, payload);
        var success = result == ClosedLoopPatternRepository.PutResult.ADDED
                || result == ClosedLoopPatternRepository.PutResult.UPDATED;
        if (success) uploadUndo.closedLoop(target, target.getClosedLoopPatternRepository(), payload, removed);
        if (!success) sourceInventory.addItems(removed);
        finishUpload(success);
    }

    /**
     * Binds the first available machine only when this menu has never had a target. A previously
     * captured target that disappeared is never replaced implicitly with a different machine.
     */
    @Nullable
    private com.moakiee.ae2lt.logic.tianshu.terminal.TianshuTerminalEndpoint resolveOrBindTianshu() {
        var resolved = resolveBoundTianshu();
        if (resolved != null || boundTianshuTarget != null) return resolved;
        var available = tianshuHost.getAvailableTianshu();
        if (available.isEmpty()) return null;
        var selected = available.getFirst();
        boundTianshuTarget = TianshuTerminalTarget.from(selected);
        tianshuSelectionRevision++;
        maintenanceSession.invalidateTarget();
        uploadState = 0;
        seedRefillSync = SeedRefillSync.none();
        return selected;
    }

    private void finishUpload(boolean success) {
        settleNetworkBlankCharge();
        uploadState = success ? 1 : 3;
        broadcastChanges();
    }

    public void requestUploadTargets() {
        requestUploadTargetsWithId();
    }

    private int requestUploadTargetsWithId() {
        if (isClientSide()) {
            net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new RequestUploadTargetsPacket(containerId, ++uploadTargetRequestId));
        }
        return uploadTargetRequestId;
    }

    public void sendUploadTargets(ServerPlayer player) {
        sendUploadTargets(player, 0);
    }

    public void sendUploadTargets(ServerPlayer player, int requestId) {
        if (!isServerSide() || player == null) return;
        refreshUploadTargetsNow();
        PacketDistributor.sendToPlayer(player,
                new UploadTargetsSyncPacket(containerId, boundUploadRevision, uploadTargetGroups, requestId));
    }

    public void receiveUploadTargets(List<TianshuUploadTargetData> targets, int revision) {
        receiveUploadTargets(targets, revision, 0);
    }

    public void receiveUploadTargets(List<TianshuUploadTargetData> targets, int revision, int requestId) {
        if (!isClientSide()) return;
        // A previous picker request or an unsolicited upload result must not complete the
        // post-encoding lookup. Otherwise its empty snapshot briefly opens the picker before
        // the actual lookup arrives and uploads successfully.
        if (requestId != 0 && requestId != uploadTargetRequestId) return;
        receivedUploadTargetRequestId = requestId;
        boundUploadRevision = revision;
        uploadTargetGroups = targets == null ? List.of() : List.copyOf(targets);
        uploadTargetsRevision++;
    }

    public List<TianshuUploadTargetData> getUploadTargets() {
        return uploadTargetGroups;
    }

    public int getUploadTargetsRevision() {
        return uploadTargetsRevision;
    }

    public void uploadTianshuPatternToTarget(PatternContainerGroup group) {
        uploadTianshuPatternToTarget(group, false);
    }

    public void uploadTianshuPatternToTarget(PatternContainerGroup group, boolean automatic) {
        if (!isClientSide() || group == null) return;
        uploadState = 2;
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new UploadPatternToTargetPacket(containerId, boundUploadRevision,
                automatic ? triggeredUploadAck : -1, group));
    }

    public int getUploadTargetRequestRevision() { return boundUploadRevision; }

    public void uploadTianshuPatternToTarget(ServerPlayer player, PatternContainerGroup group, int revision) {
        uploadTianshuPatternToTarget(player, group, revision, -1);
    }

    public void uploadTianshuPatternToTarget(ServerPlayer player, PatternContainerGroup group, int revision, int encodingRevision) {
        if (!isServerSide() || player == null || group == null
                || player != getPlayer() || player.containerMenu != this || !stillValid(player)) return;
        uploadState = 2;
        if (revision != boundUploadRevision) {
            finishProviderUpload(player, false);
            return;
        }
        var stack = tianshuHost.getLogic().getEncodedPatternInv().getStackInSlot(0);
        if (TianshuPatternUploadRouting.classify(stack, getPlayer().level())
                != TianshuPatternUploadRouting.Route.PROCESSING_PROVIDER
                || stack != boundUploadLivePattern || !ItemStack.matches(stack, boundUploadPattern)
                || (encodingRevision >= 0 && (encodingRevision != triggeredUploadAck
                        || stack != lastAutoUploadPattern || !ItemStack.matches(stack, lastAutoUploadContents)))) {
            finishProviderUpload(player, false);
            return;
        }
        var node = tianshuHost.getActionableNode();
        var grid = node != null ? node.getGrid() : null;
        var targets = boundUploadTargets.get(group);
        if (grid == null || targets == null) {
            finishProviderUpload(player, false);
            return;
        }
        var activeTargets = discoverUploadTargets();
        for (var binding : targets) {
            var target = binding.target();
            if (activeTargets.stream().noneMatch(active -> active == target)) continue;
            try {
                // The request still selects the exact captured group and provider/slot.
                // Animated name/tooltip styles must not invalidate that same provider.
                if (target.getGrid() != grid || !target.isVisibleInTerminal()
                        || !TianshuUploadTargetGroupMatcher.matches(group, target.getTerminalGroup())) continue;
                var inventory = target.getTerminalPatternInventory();
                int slot = binding.slot();
                if (slot < 0 || slot >= inventory.size()
                        || !inventory.getStackInSlot(slot).isEmpty()
                        || !inventory.isItemValid(slot, stack)) {
                    continue;
                }
            } catch (RuntimeException ignored) {
                // A captured machine can disappear between target discovery and the upload click.
                continue;
            }
            uploadToProvider(player, target, binding.slot(), stack);
            return;
        }
        finishProviderUpload(player, false);
    }

    private void uploadCraftingPatternServer(ServerPlayer player, ItemStack stack) {
        refreshUploadTargetsNow();
        if (uploadCraftingPatternToFirstTarget(player, stack, true)) return;
        if (uploadCraftingPatternToFirstTarget(player, stack, false)) return;
        finishProviderUpload(player, false);
    }

    private boolean uploadCraftingPatternToFirstTarget(
            ServerPlayer player, ItemStack stack, boolean matrixTarget) {
        for (var target : uploadTargets) {
            var group = target.getTerminalGroup();
            if (!TianshuPatternUploadRouting.isCraftingUploadGroup(group)
                    || TianshuPatternUploadRouting.isMatterWarpingMatrixGroup(group) != matrixTarget) {
                continue;
            }
            int free = firstFreePatternSlot(target.getTerminalPatternInventory(), stack);
            if (free >= 0) {
                uploadToProvider(player, target, free, stack);
                return true;
            }
        }
        return false;
    }

    private void uploadToProvider(ServerPlayer player, PatternContainer selected,
                                  int selectedSlot, ItemStack stack) {
        var sourceInventory = tianshuHost.getLogic().getEncodedPatternInv();
        var removed = sourceInventory.extractItem(0, 1, false);
        if (removed.isEmpty() || !ItemStack.isSameItemSameComponents(stack, removed)) {
            if (!removed.isEmpty()) sourceInventory.addItems(removed);
            finishProviderUpload(player, false);
            return;
        }
        var targetInventory = selected.getTerminalPatternInventory();
        try {
            var remaining = targetInventory.insertItem(selectedSlot, removed, false);
            if (!remaining.isEmpty()) {
                sourceInventory.addItems(remaining);
                finishProviderUpload(player, false);
                return;
            }
            uploadUndo.provider(selected, selectedSlot, removed);
            if (selected instanceof PatternProviderLogicHost logicHost) logicHost.saveChanges();
            finishProviderUpload(player, true);
        } catch (RuntimeException failure) {
            // insertItem is the provider-owned write path. Only return the source stack if
            // the provider demonstrably did not take ownership, otherwise avoid duplication.
            try {
                if (!ItemStack.isSameItemSameComponents(
                        targetInventory.getStackInSlot(selectedSlot), removed)) {
                    sourceInventory.addItems(removed);
                }
            } catch (RuntimeException ignored) {
            }
            finishProviderUpload(player, false);
        }
    }

    private void finishProviderUpload(ServerPlayer player, boolean success) {
        // Bind a concurrently replaced source before publishing this request's failure result.
        refreshDerivedConfiguration();
        settleNetworkBlankCharge();
        uploadState = success ? 1 : 3;
        refreshUploadTargetsNow();
        PacketDistributor.sendToPlayer(player,
                new UploadTargetsSyncPacket(containerId, boundUploadRevision, uploadTargetGroups));
        broadcastChanges();
    }

    private void refreshUploadTargetsNow() {
        refreshUploadTargetsNow(
                tianshuHost.getLogic().getEncodedPatternInv().getStackInSlot(0));
    }

    private void refreshUploadTargetsNow(ItemStack stack) {
        // Different players can share a wired terminal's encoded slot. A previous target list
        // must never authorize uploading a newly replaced pattern from that shared inventory.
        boundUploadRevision++;
        boundUploadLivePattern = stack;
        boundUploadPattern = stack.copy();
        uploadTargets = discoverUploadTargets();
        if (uploadTargets.isEmpty()) {
            boundUploadTargets = Map.of();
            uploadTargetGroups = List.of();
            return;
        }
        var groups = new LinkedHashMap<PatternContainerGroup, MutableUploadGroup>();
        for (var target : uploadTargets) {
            var group = target.getTerminalGroup();
            var summary = groups.computeIfAbsent(group, ignored -> new MutableUploadGroup());
            summary.providers++;
            var inventory = target.getTerminalPatternInventory();
            if (inventory == null || stack == null || stack.isEmpty()) continue;
            for (int i = 0; i < inventory.size(); i++) {
                if (inventory.getStackInSlot(i).isEmpty() && inventory.isItemValid(i, stack)) {
                    summary.slots.add(new BoundUploadSlot(target, i));
                    summary.availableSlots++;
                }
            }
        }
        var bindings = new HashMap<PatternContainerGroup, List<BoundUploadSlot>>();
        groups.forEach((group, summary) ->
                bindings.put(group, List.copyOf(summary.slots)));
        boundUploadTargets = bindings;
        uploadTargetGroups = groups.entrySet().stream()
                .map(entry -> new TianshuUploadTargetData(
                        entry.getKey(), entry.getValue().providers, entry.getValue().availableSlots))
                .toList();
    }

    private List<PatternContainer> discoverUploadTargets() {
        return discoverUploadTargets(false);
    }

    private List<PatternContainer> discoverUploadTargets(boolean diagnostics) {
        var node = tianshuHost.getActionableNode();
        var grid = node != null ? node.getGrid() : null;
        if (grid == null) {
            if (diagnostics) {
                DUPLICATE_LOG.warn("Target scan found no grid (nodePresent={})", node != null);
            }
            return List.of();
        }
        var found = new ArrayList<PatternContainer>();
        int machineClasses = 0;
        int patternContainerClasses = 0;
        int activeContainers = 0;
        int hiddenContainers = 0;
        int foreignGridContainers = 0;
        int emptyInventories = 0;
        for (var machineClass : grid.getMachineClasses()) {
            machineClasses++;
            if (!PatternContainer.class.isAssignableFrom(machineClass)) continue;
            patternContainerClasses++;
            @SuppressWarnings("unchecked")
            var containerClass = (Class<? extends PatternContainer>) machineClass;
            for (var container : grid.getActiveMachines(containerClass)) {
                activeContainers++;
                if (!container.isVisibleInTerminal()) {
                    hiddenContainers++;
                    continue;
                }
                if (container.getGrid() != grid) {
                    foreignGridContainers++;
                    continue;
                }
                var inv = container.getTerminalPatternInventory();
                if (inv != null && inv.size() > 0) {
                    found.add(container);
                } else {
                    emptyInventories++;
                }
            }
        }
        found.sort(java.util.Comparator
                .comparing((PatternContainer host) -> host.getTerminalGroup().name().getString())
                .thenComparingLong(PatternContainer::getTerminalSortOrder));
        if (diagnostics) {
            DUPLICATE_LOG.debug("Target scan: machineClasses={}, patternContainerClasses={}, "
                            + "activeContainers={}, eligibleTargets={}, hidden={}, foreignGrid={}, "
                            + "missingOrEmptyInventory={}",
                    machineClasses, patternContainerClasses, activeContainers, found.size(),
                    hiddenContainers, foreignGridContainers, emptyInventories);
        }
        return List.copyOf(found);
    }

    private static int firstFreePatternSlot(
            appeng.api.inventories.InternalInventory inventory, ItemStack stack) {
        for (int i = 0; i < inventory.size(); i++) {
            if (inventory.getStackInSlot(i).isEmpty() && inventory.isItemValid(i, stack)) return i;
        }
        return -1;
    }

    private record BoundUploadSlot(PatternContainer target, int slot) {
    }

    private static final class MutableUploadGroup {
        final List<BoundUploadSlot> slots = new ArrayList<>();
        int providers;
        int availableSlots;
    }

    private void refreshDerivedConfiguration() {
        var source = tianshuHost.getLogic().getEncodedPatternInv().getStackInSlot(0);
        if (!refundableEncodedPattern.isEmpty()
                && !ItemStack.isSameItemSameComponents(refundableEncodedPattern, source)
                && (!source.isEmpty() || uploadState != 2)) {
            refundableEncodedPattern = ItemStack.EMPTY;
        }
        if (ItemStack.matches(configuredSource, source)) return;
        boolean wasEncodedClosedLoop = configuredSource.getItem() instanceof ClosedLoopPatternItem;
        configuredSource = source.copy();
        if (UselessModCompat.isLoaded() && UselessModCompat.isOmniversalPattern(source)) {
            UselessModCompat.clearPendingRecipe(tianshuHost.getLogic());
            omniversalDraft = new OmniversalPatternDraft(source);
            restoreOmniversalSlots();
            tianshuHost.setOmniversalPatternDraft(omniversalDraft);
            applyTianshuModeState(TianshuEncodingMode.OMNIVERSAL);
            encodedClosedLoop = false;
            omniversalStatus = UselessModCompat.preview(omniversalDraft, getPlayer().level()).outputs().isEmpty()
                    ? "ae2lt.tianshu.omniversal.invalid" : "ae2lt.tianshu.omniversal.selected";
            uploadState = 0;
            return;
        }
        encodedClosedLoop = source.getItem() instanceof ClosedLoopPatternItem;
        // Preserve the result when a successful provider upload empties the source slot.
        // A newly inserted/encoded pattern starts a fresh upload state.
        if (!source.isEmpty()) {
            uploadState = 0;
            seedRefillSync = SeedRefillSync.none();
            // The encoded item is authoritative. Never retain advanced/overload flags merely
            // because the newly loaded pattern happens to have the same fake-slot contents.
            resetProcessingEncodingType();
        }
        if (source.isEmpty() || !(source.getItem() instanceof ClosedLoopPatternItem)) {
            if (wasEncodedClosedLoop) {
                closedLoopDraftRepresentsEncoded = false;
                closedLoopDraftDirty = true;
            }
            if (!source.isEmpty()) restoreInsertedProcessingPattern(source);
            return;
        }
        if (source.getItem() instanceof ClosedLoopPatternItem closedLoopItem) {
            selectInsertedPatternMode(TianshuEncodingMode.CLOSED_LOOP);
            resetClosedLoopDraft();
            var payload = closedLoopItem.readPayload(source, getPlayer().level()).orElse(null);
            if (payload != null) {
                closedLoopExecutionSeedMultiplier = payload.executionSeedMultiplier();
                closedLoopSeedMultiplier = closedLoopExecutionSeedMultiplier;
                closedLoopStoredTaskMultiplier = payload.storedTaskMultiplier();
                fillClosedLoopDraft(payload);
                closedLoopDraftRepresentsEncoded = true;
            } else {
                closedLoopDraftStatus = ClosedLoopDraftStatus.MEMBER_UNDECODABLE;
                closedLoopEncodeState = 1;
            }
        }
    }

    private void restoreInsertedProcessingPattern(ItemStack source) {
        try {
            var details = PatternDetailsHelper.decodePattern(source, getPlayer().level());
            if (details == null) return;
            var advanced = AdvancedAECompat.restoreForEditing(
                    details, getProcessingInputSlots().length, getProcessingOutputSlots().length);
            if (source.getItem() instanceof OverloadPatternItem overloadItem) {
                var restored = conversionService.restoreEditableState(
                        overloadItem,
                        source,
                        new Ae2PlainPatternResolver(getPlayer().level()),
                        registryAccess()).orElse(null);
                if (restored == null
                        || !replaceProcessingInventories(details)) {
                    return;
                }
                var advancedConfig = advanced == null ? null
                        : new ProcessingPatternEncodingType.AdvancedConfig(advanced.directions());
                var overloadConfig = restoreOverloadConfig(
                        restored.encodedPattern(),
                        getProcessingInputSlots().length,
                        getProcessingOutputSlots().length);
                selectInsertedPatternMode(TianshuEncodingMode.PROCESSING);
                setProcessingDraft(
                        snapshotProcessingInputs(), snapshotProcessingOutputs(),
                        advancedConfig, overloadConfig);
                persistProcessingDraft();
                return;
            }
            if (advanced != null
                    && replaceProcessingInventories(advanced.inputs(), advanced.outputs())) {
                selectInsertedPatternMode(TianshuEncodingMode.PROCESSING);
                setProcessingDraft(
                        snapshotProcessingInputs(), snapshotProcessingOutputs(),
                        new ProcessingPatternEncodingType.AdvancedConfig(advanced.directions()),
                        null);
                persistProcessingDraft();
            }
        } catch (RuntimeException ignored) {
            // A malformed or unsupported third-party pattern must not poison the terminal draft.
        }
    }

    private boolean replaceProcessingInventories(appeng.api.crafting.IPatternDetails pattern) {
        var inputs = nullableStackList(tianshuHost.getLogic().getEncodedInputInv().size());
        var outputs = nullableStackList(tianshuHost.getLogic().getEncodedOutputInv().size());
        var patternInputs = pattern.getInputs();
        if (patternInputs.length > inputs.size() || pattern.getOutputs().size() > outputs.size()) return false;
        for (int slot = 0; slot < patternInputs.length; slot++) {
            var input = patternInputs[slot];
            var possible = input.getPossibleInputs();
            if (possible.length == 0) return false;
            // AE2 separates an input's template amount from its multiplier. The overload edit
            // metadata only carries templates; restore quantities from the runtime definition,
            // without converting long amounts through ItemStack's int-sized count.
            var stack = possible[0];
            long amount = Math.multiplyExact(stack.amount(), input.getMultiplier());
            if (amount <= 0) return false;
            inputs.set(slot, new GenericStack(stack.what(), amount));
        }
        for (int slot = 0; slot < pattern.getOutputs().size(); slot++) {
            outputs.set(slot, pattern.getOutputs().get(slot));
        }
        return replaceProcessingInventories(inputs, outputs);
    }

    private boolean replaceProcessingInventories(
            List<GenericStack> inputs, List<GenericStack> outputs) {
        var inputInventory = tianshuHost.getLogic().getEncodedInputInv();
        var outputInventory = tianshuHost.getLogic().getEncodedOutputInv();
        if (inputs.size() > inputInventory.size() || outputs.size() > outputInventory.size()) {
            return false;
        }
        inputInventory.clear();
        outputInventory.clear();
        for (int i = 0; i < inputs.size(); i++) inputInventory.setStack(i, inputs.get(i));
        for (int i = 0; i < outputs.size(); i++) outputInventory.setStack(i, outputs.get(i));
        return true;
    }

    private static List<GenericStack> nullableStackList(int size) {
        return new ArrayList<>(java.util.Collections.nCopies(Math.max(0, size), null));
    }

    private static ProcessingPatternEncodingType.OverloadConfig restoreOverloadConfig(
            EncodedOverloadPattern pattern, int inputSlots, int outputSlots) {
        for (var slot : pattern.inputSlots()) {
            checkedPatternSlot(slot.slotIndex(), inputSlots);
        }
        for (var slot : pattern.outputSlots()) {
            checkedPatternSlot(slot.slotIndex(), outputSlots);
        }
        var idOnlyInputs = pattern.inputSlots().stream()
                .filter(slot -> slot.matchMode() == MatchMode.ID_ONLY)
                .mapToInt(slot -> checkedPatternSlot(slot.slotIndex(), inputSlots))
                .toArray();
        var idOnlyOutputs = pattern.outputSlots().stream()
                .filter(slot -> slot.matchMode() == MatchMode.ID_ONLY)
                .mapToInt(slot -> checkedPatternSlot(slot.slotIndex(), outputSlots))
                .toArray();
        return new ProcessingPatternEncodingType.OverloadConfig(
                idOnlyInputs, idOnlyOutputs);
    }

    private static int checkedPatternSlot(int slot, int slotCount) {
        if (slot < 0 || slot >= slotCount) {
            throw new IllegalArgumentException("overload slot is outside the terminal draft");
        }
        return slot;
    }

    private void selectInsertedPatternMode(TianshuEncodingMode mode) {
        tianshuMode = mode;
        tianshuHost.setTianshuEncodingMode(mode);
        if (mode.ae2Mode() != null) {
            tianshuHost.getLogic().setMode(mode.ae2Mode());
            super.setMode(mode.ae2Mode());
        }
    }

    private void refreshClosedLoops(AEKey primaryOutput) {
        var node = tianshuHost.getActionableNode();
        var grid = node != null ? node.getGrid() : null;
        if (primaryOutput == null) return;
        closedLoopMainOutput = primaryOutput;
        if (grid == null) {
            closedLoopDraftStatus = ClosedLoopDraftStatus.NO_CANDIDATE;
            return;
        }
        var discovery = ClosedLoopDiscoveryService.discoverDetailed(
                grid.getCraftingService(), getPlayer().level(), primaryOutput);
        closedLoopCandidates = discovery.candidates();
        closedLoopCandidateCount = closedLoopCandidates.size();
        if (closedLoopCandidates.isEmpty() && discovery.rejectedUndecodablePattern()) {
            closedLoopDraftStatus = ClosedLoopDraftStatus.MEMBER_UNDECODABLE;
            closedLoopEncodeState = 1;
        } else if (closedLoopCandidates.isEmpty()) {
            closedLoopDraftStatus = ClosedLoopDraftStatus.NO_CANDIDATE;
        }
        fillClosedLoopDraftFromSelectedCandidate();
    }

    /** Automatic discovery only fills the same member list that manual editing owns. */
    private void fillClosedLoopDraftFromSelectedCandidate() {
        if (closedLoopCandidates.isEmpty()) return;
        int index = Math.max(0, Math.min(
                closedLoopCandidateIndex, closedLoopCandidates.size() - 1));
        fillClosedLoopDraft(closedLoopCandidates.get(index).payload());
        closedLoopDraftRepresentsEncoded = false;
    }

    @Nullable
    private GenericStack getMarkedClosedLoopPrimaryOutput() {
        var output = GenericStack.fromItemStack(closedLoopOutputInventory.getStackInSlot(0));
        return output != null && output.what() != null ? output : null;
    }

    private void setClosedLoopPrimaryOutputMarker(GenericStack output) {
        if (output == null || output.what() == null) return;
        closedLoopBulkUpdating = true;
        try {
            clearInventory(closedLoopOutputInventory);
            java.util.Arrays.fill(closedLoopOutputRoles, 0);
            closedLoopOutputInventory.setItemDirect(0, GenericStack.wrapInItemStack(output));
            closedLoopOutputRoles[0] = 1;
            closedLoopMainOutput = output.what();
        } finally {
            closedLoopBulkUpdating = false;
        }
    }

    private void onClosedLoopPrimaryOutputMarked() {
        if (!isServerSide() || closedLoopBulkUpdating
                || tianshuMode != TianshuEncodingMode.CLOSED_LOOP) {
            return;
        }
        var marked = GenericStack.fromItemStack(closedLoopOutputInventory.getStackInSlot(0));
        closedLoopBulkUpdating = true;
        try {
            for (int i = 1; i < CLOSED_LOOP_OUTPUT_SLOTS; i++) {
                closedLoopOutputInventory.setItemDirect(i, ItemStack.EMPTY);
            }
        } finally {
            closedLoopBulkUpdating = false;
        }
        java.util.Arrays.fill(closedLoopOutputRoles, 0);
        closedLoopMainOutput = marked != null ? marked.what() : null;
        if (closedLoopMainOutput != null) closedLoopOutputRoles[0] = 1;
        closedLoopCandidates = List.of();
        closedLoopCandidateCount = 0;
        closedLoopCandidateIndex = 0;
        closedLoopDraftRepresentsEncoded = false;
        closedLoopDraftDirty = true;
        uploadState = 0;
        seedRefillSync = SeedRefillSync.none();
    }

    private void resetClosedLoopDraft() {
        closedLoopBulkUpdating = true;
        try {
            clearInventory(closedLoopMemberInventory);
            clearInventory(closedLoopOutputInventory);
        } finally {
            closedLoopBulkUpdating = false;
        }
        java.util.Arrays.fill(closedLoopMemberCopies, 0L);
        java.util.Arrays.fill(closedLoopOutputRoles, 0);
        closedLoopCandidates = List.of();
        closedLoopDraftMembers = List.of();
        closedLoopMainOutput = null;
        closedLoopCandidateCount = 0;
        closedLoopCandidateIndex = 0;
        closedLoopEncodeState = 0;
        closedLoopDraftStatus = ClosedLoopDraftStatus.EMPTY;
        closedLoopPreparedPayload = null;
        setClosedLoopComputedResults(List.of(), List.of());
        closedLoopDraftDirty = false;
        closedLoopDraftRepresentsEncoded = false;
    }

    /** Atomically replaces the editable draft and candidate marks. */
    private void fillClosedLoopDraft(ClosedLoopPatternPayload payload) {
        if (payload == null) return;
        closedLoopBulkUpdating = true;
        try {
            clearInventory(closedLoopMemberInventory);
            clearInventory(closedLoopOutputInventory);
            java.util.Arrays.fill(closedLoopMemberCopies, 0L);
            java.util.Arrays.fill(closedLoopOutputRoles, 0);
            int memberCount = Math.min(CLOSED_LOOP_MEMBER_SLOTS, payload.memberPatterns().size());
            for (int i = 0; i < memberCount; i++) {
                var member = payload.memberPatterns().get(i);
                var stack = member.pattern().toItemStack(registryAccess());
                if (stack.isEmpty()) continue;
                closedLoopMemberInventory.setItemDirect(i, stack.copyWithCount(1));
                closedLoopMemberCopies[i] = member.copiesPerCycle();
            }
            int outputCount = Math.min(CLOSED_LOOP_OUTPUT_SLOTS, payload.netOutputs().size());
            for (int i = 0; i < outputCount; i++) {
                closedLoopOutputInventory.setItemDirect(
                        i, GenericStack.wrapInItemStack(payload.netOutputs().get(i)));
                closedLoopOutputRoles[i] = i == 0 ? 1 : 2;
            }
            closedLoopMainOutput = payload.netOutputs().isEmpty()
                    ? null : payload.netOutputs().getFirst().what();
            closedLoopDraftMembers = List.copyOf(payload.memberPatterns());
        } finally {
            closedLoopBulkUpdating = false;
        }
        closedLoopPreparedPayload = null;
        setClosedLoopComputedResults(List.of(), List.of());
        closedLoopDraftDirty = true;
    }

    private static void clearInventory(appeng.api.inventories.InternalInventory inventory) {
        if (inventory == null) return;
        for (int i = 0; i < inventory.size(); i++) inventory.setItemDirect(i, ItemStack.EMPTY);
    }

    private void rebuildClosedLoopDraft() {
        if (!isServerSide() || tianshuMode != TianshuEncodingMode.CLOSED_LOOP) return;
        closedLoopDraftDirty = false;
        var draft = new ArrayList<ClosedLoopMemberPattern>();
        for (int i = 0; i < CLOSED_LOOP_MEMBER_SLOTS; i++) {
            var stack = closedLoopMemberInventory.getStackInSlot(i);
            if (stack.isEmpty()) {
                closedLoopMemberCopies[i] = 0L;
                continue;
            }
            if (!PatternDetailsHelper.isEncodedPattern(stack)
                    || isExecutionMemberReference(stack)) {
                setClosedLoopInvalid(ClosedLoopDraftStatus.MEMBER_UNDECODABLE);
                return;
            }
            long copies = closedLoopMemberCopies[i];
            if (copies < 1L) copies = 1L;
            closedLoopMemberCopies[i] = copies;
            try {
                draft.add(new ClosedLoopMemberPattern(
                        SourcePatternSnapshot.fromItemStack(stack, registryAccess()), copies));
            } catch (RuntimeException ignored) {
                setClosedLoopInvalid(ClosedLoopDraftStatus.MEMBER_UNDECODABLE);
                return;
            }
        }
        closedLoopDraftMembers = List.copyOf(draft);
        if (draft.isEmpty()) {
            clearClosedLoopComputedResults();
            closedLoopDraftStatus = closedLoopCandidates.isEmpty()
                    ? ClosedLoopDraftStatus.NO_CANDIDATE : ClosedLoopDraftStatus.EMPTY;
            return;
        }
        if (!ClosedLoopPatternAnalyzer.isMinimalIntegerRatio(
                draft.stream().mapToLong(ClosedLoopMemberPattern::copiesPerCycle).toArray())) {
            setClosedLoopInvalid(ClosedLoopDraftStatus.NON_MINIMAL_COPIES);
            return;
        }

        var markedPrimary = getMarkedClosedLoopPrimaryOutput();
        if (markedPrimary == null) {
            clearClosedLoopComputedResults();
            closedLoopDraftStatus = ClosedLoopDraftStatus.MISSING_PRIMARY_OUTPUT;
            closedLoopEncodeState = 2;
            return;
        }
        var preferredOutputOrder = snapshotClosedLoopOutputKeys();
        closedLoopMainOutput = markedPrimary.what();
        var authored = ClosedLoopPatternAuthoringService.createFromDraft(
                draft, closedLoopMainOutput, closedLoopExecutionSeedMultiplier,
                closedLoopStoredTaskMultiplier, getPlayer().level());
        if (!authored.valid()) {
            clearClosedLoopComputedResults();
            setClosedLoopInvalid(mapAuthoringStatus(authored));
            return;
        }

        var payload = authored.payload();
        var orderedOutputs = orderClosedLoopOutputs(
                payload.netOutputs(), preferredOutputOrder);
        if (!orderedOutputs.equals(payload.netOutputs())) {
            payload = new ClosedLoopPatternPayload(
                    payload.memberPatterns(), payload.seeds(), payload.externalInputs(),
                    orderedOutputs, payload.executionSeedMultiplier(),
                    payload.storedTaskMultiplier(), payload.enabled());
        }
        writeOutputCandidates(payload.netOutputs());
        closedLoopPreparedPayload = payload;
        fillClosedLoopComputedResults(payload);
        closedLoopDraftStatus = closedLoopDraftRepresentsEncoded
                ? ClosedLoopDraftStatus.ENCODED : ClosedLoopDraftStatus.VALID;
        closedLoopEncodeState = 0;
    }

    private List<AEKey> snapshotClosedLoopOutputKeys() {
        var result = new ArrayList<AEKey>(CLOSED_LOOP_OUTPUT_SLOTS);
        for (int i = 0; i < CLOSED_LOOP_OUTPUT_SLOTS; i++) {
            var output = GenericStack.fromItemStack(closedLoopOutputInventory.getStackInSlot(i));
            if (output != null && output.what() != null && !result.contains(output.what())) {
                result.add(output.what());
            }
        }
        return result;
    }

    private static List<GenericStack> orderClosedLoopOutputs(
            List<GenericStack> analyzedOutputs,
            List<AEKey> preferredOrder) {
        if (analyzedOutputs.isEmpty()) return List.of();
        var remaining = new LinkedHashMap<AEKey, GenericStack>();
        for (var output : analyzedOutputs) remaining.put(output.what(), output);
        var ordered = new ArrayList<GenericStack>(analyzedOutputs.size());
        var primary = analyzedOutputs.getFirst();
        ordered.add(primary);
        remaining.remove(primary.what());
        for (var key : preferredOrder) {
            var output = remaining.remove(key);
            if (output != null) ordered.add(output);
        }
        ordered.addAll(remaining.values());
        return List.copyOf(ordered);
    }

    private void writeOutputCandidates(List<GenericStack> outputs) {
        closedLoopBulkUpdating = true;
        try {
            clearInventory(closedLoopOutputInventory);
            java.util.Arrays.fill(closedLoopOutputRoles, 0);
            int count = Math.min(CLOSED_LOOP_OUTPUT_SLOTS, outputs.size());
            for (int i = 0; i < count; i++) {
                var output = outputs.get(i);
                closedLoopOutputInventory.setItemDirect(i, GenericStack.wrapInItemStack(output));
                closedLoopOutputRoles[i] = i == 0 ? 1 : 2;
            }
            closedLoopMainOutput = count == 0 ? null : outputs.getFirst().what();
        } finally {
            closedLoopBulkUpdating = false;
        }
    }

    private void fillClosedLoopComputedResults(ClosedLoopPatternPayload payload) {
        setClosedLoopComputedResults(payload.externalInputs(), payload.seeds());
    }

    private void clearClosedLoopComputedResults() {
        closedLoopPreparedPayload = null;
        setClosedLoopComputedResults(List.of(), List.of());
    }

    private void setClosedLoopComputedResults(
            List<GenericStack> externalInputs, List<GenericStack> seeds) {
        var nextExternalInputs = copyClosedLoopResults(externalInputs);
        var nextSeeds = copyClosedLoopResults(seeds);
        boolean changed = !nextExternalInputs.equals(closedLoopExternalInputs)
                || !nextSeeds.equals(closedLoopSeeds);
        closedLoopExternalInputs = nextExternalInputs;
        closedLoopSeeds = nextSeeds;
        closedLoopExternalInputCount = nextExternalInputs.size();
        closedLoopSeedInputCount = nextSeeds.size();
        if (changed) closedLoopResultRevision++;
    }

    private static List<GenericStack> copyClosedLoopResults(List<GenericStack> source) {
        if (source == null || source.isEmpty()) return List.of();
        var result = new ArrayList<GenericStack>(Math.min(CLOSED_LOOP_RESULT_SLOTS, source.size()));
        for (var entry : source) {
            if (entry != null && entry.what() != null && entry.amount() > 0L) {
                result.add(entry);
                if (result.size() == CLOSED_LOOP_RESULT_SLOTS) break;
            }
        }
        return List.copyOf(result);
    }

    private void setClosedLoopInvalid(ClosedLoopDraftStatus status) {
        clearClosedLoopComputedResults();
        closedLoopDraftStatus = status == null ? ClosedLoopDraftStatus.INVALID_OUTPUT_MARKING : status;
        closedLoopEncodeState = 2;
    }

    private static ClosedLoopDraftStatus mapAuthoringStatus(
            @Nullable ClosedLoopPatternAuthoringService.Result result) {
        if (result == null) return ClosedLoopDraftStatus.NOT_BALANCED;
        return switch (result.status()) {
            case MEMBER_UNDECODABLE -> ClosedLoopDraftStatus.MEMBER_UNDECODABLE;
            case TOO_MANY_MEMBERS -> ClosedLoopDraftStatus.TOO_MANY_MEMBERS;
            case NON_MINIMAL_COPIES -> ClosedLoopDraftStatus.NON_MINIMAL_COPIES;
            case INVALID_SEED_ROUTING -> ClosedLoopDraftStatus.INVALID_SEED_ROUTING;
            case INVALID_MARKING -> ClosedLoopDraftStatus.INVALID_OUTPUT_MARKING;
            case NOT_BALANCED -> ClosedLoopDraftStatus.NOT_BALANCED;
            case VALID -> ClosedLoopDraftStatus.NOT_BALANCED;
        };
    }

    private void refreshClosedLoopDraftSync() {
        var copies = new ArrayList<Long>(CLOSED_LOOP_MEMBER_SLOTS);
        for (long value : closedLoopMemberCopies) copies.add(value);
        var roles = new ArrayList<Integer>(CLOSED_LOOP_OUTPUT_SLOTS);
        for (int value : closedLoopOutputRoles) roles.add(value);
        closedLoopDraftSync = new com.moakiee.ae2lt.logic.tianshu.terminal.ClosedLoopDraftSync(
                copies, roles);
    }

    private void restoreClosedLoopDraft(@Nullable ClosedLoopTerminalDraft draft) {
        var source = tianshuHost.getLogic().getEncodedPatternInv().getStackInSlot(0);
        if (draft == null || (source.getItem() instanceof ClosedLoopPatternItem
                && !ItemStack.matches(source, draft.source()))) {
            return;
        }
        configuredSource = source.copy();
        encodedClosedLoop = source.getItem() instanceof ClosedLoopPatternItem;
        closedLoopBulkUpdating = true;
        try {
            for (int i = 0; i < CLOSED_LOOP_MEMBER_SLOTS; i++) {
                closedLoopMemberInventory.setItemDirect(i, draft.members().get(i).copy());
                closedLoopMemberCopies[i] = draft.memberCopies().get(i);
            }
            int primaryIndex = -1;
            for (int i = 0; i < CLOSED_LOOP_OUTPUT_SLOTS; i++) {
                if (draft.outputRoles().get(i) == 1 && !draft.outputs().get(i).isEmpty()) {
                    primaryIndex = i;
                    break;
                }
            }
            if (primaryIndex < 0 && !draft.outputs().getFirst().isEmpty()) primaryIndex = 0;
            clearInventory(closedLoopOutputInventory);
            java.util.Arrays.fill(closedLoopOutputRoles, 0);
            int outputSlot = 0;
            if (primaryIndex >= 0) {
                closedLoopOutputInventory.setItemDirect(
                        outputSlot, draft.outputs().get(primaryIndex).copy());
                closedLoopOutputRoles[outputSlot++] = 1;
            }
            for (int i = 0; i < CLOSED_LOOP_OUTPUT_SLOTS
                    && outputSlot < CLOSED_LOOP_OUTPUT_SLOTS; i++) {
                if (i == primaryIndex || draft.outputs().get(i).isEmpty()) continue;
                closedLoopOutputInventory.setItemDirect(outputSlot, draft.outputs().get(i).copy());
                closedLoopOutputRoles[outputSlot++] = 2;
            }
        } finally {
            closedLoopBulkUpdating = false;
        }
        closedLoopExecutionSeedMultiplier = draft.executionSeedMultiplier();
        closedLoopSeedMultiplier = closedLoopExecutionSeedMultiplier;
        closedLoopStoredTaskMultiplier = draft.storedTaskMultiplier();
        closedLoopDraftRepresentsEncoded = draft.representsEncodedPattern();
        var primary = getMarkedClosedLoopPrimaryOutput();
        closedLoopMainOutput = primary != null ? primary.what() : null;
        closedLoopDraftDirty = draft.members().stream().anyMatch(stack -> !stack.isEmpty());
    }

    private void persistClosedLoopDraft() {
        var source = tianshuHost.getLogic().getEncodedPatternInv().getStackInSlot(0);
        boolean hasMember = false;
        for (int i = 0; i < CLOSED_LOOP_MEMBER_SLOTS; i++) {
            if (!closedLoopMemberInventory.getStackInSlot(i).isEmpty()) {
                hasMember = true;
                break;
            }
        }
        boolean hasOutputMark = getMarkedClosedLoopPrimaryOutput() != null;
        if (!hasMember && !hasOutputMark
                && !(source.getItem() instanceof ClosedLoopPatternItem)) {
            tianshuHost.setClosedLoopTerminalDraft(null);
            return;
        }
        var members = new ArrayList<ItemStack>(CLOSED_LOOP_MEMBER_SLOTS);
        for (int i = 0; i < CLOSED_LOOP_MEMBER_SLOTS; i++) {
            members.add(closedLoopMemberInventory.getStackInSlot(i).copy());
        }
        var copies = new ArrayList<Long>(CLOSED_LOOP_MEMBER_SLOTS);
        for (long copiesPerCycle : closedLoopMemberCopies) copies.add(copiesPerCycle);
        var outputs = new ArrayList<ItemStack>(CLOSED_LOOP_OUTPUT_SLOTS);
        for (int i = 0; i < CLOSED_LOOP_OUTPUT_SLOTS; i++) {
            outputs.add(closedLoopOutputInventory.getStackInSlot(i).copy());
        }
        var roles = new ArrayList<Integer>(CLOSED_LOOP_OUTPUT_SLOTS);
        for (int role : closedLoopOutputRoles) roles.add(role);
        tianshuHost.setClosedLoopTerminalDraft(new ClosedLoopTerminalDraft(
                source, members, copies, outputs, roles,
                closedLoopExecutionSeedMultiplier, closedLoopStoredTaskMultiplier,
                closedLoopDraftRepresentsEncoded));
    }

    private boolean isExecutionMemberReference(ItemStack stack) {
        return stack.getItem() instanceof ClosedLoopPatternItem item
                && item.readExecutionMember(stack) >= 0;
    }

    @Override
    public TianshuTerminalViewMode getTerminalViewMode() {
        return isClientSide() && clientViewMode != null ? clientViewMode
                : TianshuTerminalViewMode.from(getConfigManager().getSetting(Settings.VIEW_MODE), maintainableView);
    }

    @Override
    public void setTerminalViewMode(TianshuTerminalViewMode mode) {
        if (mode == null) return;
        // Keep the newest local selection while older server config/sync packets are in flight.
        if (isClientSide()) clientViewMode = mode;
        maintainableView = mode == TianshuTerminalViewMode.MAINTAINABLE;
        getConfigManager().putSetting(Settings.VIEW_MODE, mode.viewItems());
        if (isClientSide()) sendClientAction(new appeng.menu.guisync.ClientActionKey<>("setTerminalViewMode"), mode);
        else broadcastChanges();
    }

    @Override
    protected boolean showsCraftables() {
        return maintainableView || super.showsCraftables();
    }

    @Override
    public void encode() {
        if (isClientSide()) {
            beginClientEncoding(com.moakiee.ae2lt.client.tianshu.TianshuUploadTriggerClient.shouldTrigger(), false);
            return;
        }
        encodeServerWithOptions(false);
    }

    /** Used only after a recipe viewer confirms that its slot transfer succeeded. */
    public void encodeAndUploadDirectly() {
        if (!isClientSide()) return;
        beginClientEncoding(true, true);
    }

    /**
     * Requests the output refresh action registered by Polymorphic Energistics' menu mixin.
     * Called only by the optional client widget when both compatibility mods are loaded.
     */
    public void refreshPolymorphRecipe() {
        if (isClientSide()) sendClientAction(new appeng.menu.guisync.ClientActionKey<Void>("polyeng$selectRecipe"));
    }

    private void beginClientEncoding(boolean triggerUpload, boolean directUpload) {
        if (tianshuMode == TianshuEncodingMode.OMNIVERSAL) {
            var preview = UselessModCompat.preview(omniversalDraft, getPlayer().level());
            com.moakiee.ae2lt.client.tianshu.TianshuRecipeTransferContext.publish(
                    this, "useless_mod:advanced_alloy_furnace", preview.recipeId(), List.of());
        }
        com.moakiee.ae2lt.client.tianshu.TianshuRecipeTransferContext.beginEncoding(
                this, tianshuHost.getLogic().getEncodedPatternInv().getStackInSlot(0));
        pendingTriggeredUpload = triggerUpload;
        pendingDirectUpload = triggerUpload && directUpload;
        pendingTriggeredUploadUntil = getPlayer().tickCount + 200;
        expectedTriggeredUploadAck = triggeredUploadAck;
        encodedUploadTargetsRequested = false;
        // Duplicate interception belongs to the upload flow. In the default NO_SHIFT mode,
        // holding Shift therefore bypasses both upload and duplicate interception while still
        // allowing the pattern to be encoded normally.
        sendClientAction(new appeng.menu.guisync.ClientActionKey<>("encodeTianshu"), triggerUpload
                && com.moakiee.ae2lt.config.AE2LTClientConfig.interceptDuplicatePatternEncoding());
    }

    private void rememberAutoUploadPattern(ItemStack pattern) {
        lastAutoUploadPattern = pattern;
        lastAutoUploadContents = pattern.copy();
    }

    private void encodeServerWithOptions(Boolean interceptDuplicateUpload) {
        if (!isServerSide()) return;
        boolean interceptDuplicates = Boolean.TRUE.equals(interceptDuplicateUpload);
        if (tianshuMode == TianshuEncodingMode.OMNIVERSAL) {
            encodeOmniversalPatternServer(interceptDuplicates);
            return;
        }
        if (tianshuMode.isAe2Mode()) {
            var encodedInventory = tianshuHost.getLogic().getEncodedPatternInv();
            boolean carriesNetworkBlank = isRefundableEncodedPattern(
                    encodedInventory.getStackInSlot(0));
            boolean stagedNetworkBlank = false;
            var processingInputs = snapshotProcessingInputs();
            var processingOutputs = snapshotProcessingOutputs();
            ae2EncodingInProgress = true;
            try {
                stagedNetworkBlank = stageNetworkBlankPattern();
                if (!stagedNetworkBlank && encodedInventory.getStackInSlot(0).isEmpty()) return;
                try (var ignored = ExtendedAEPlusEncodingCompat.suppressAutomaticUpload(this)) {
                    super.encode();
                }
                applyConfiguredProcessingConversion(processingInputs, processingOutputs);
            } finally {
                ae2EncodingInProgress = false;
                if (stagedNetworkBlank) returnStagedBlankPatternToNetwork();
            }
            var encoded = encodedInventory.getStackInSlot(0);
            if (TianshuPatternUploadRouting.isValidEncodingResult(encoded, getPlayer().level())) {
                if (stagedNetworkBlank || carriesNetworkBlank) {
                    refundableEncodedPattern = encoded.copy();
                }
                if (shouldInterceptDuplicateEncoding(encoded, interceptDuplicates)) {
                    rollbackRefundableEncodedPattern();
                    notifyDuplicateEncodingIntercepted();
                    broadcastChanges();
                    return;
                }
                rememberAutoUploadPattern(encodedInventory.getStackInSlot(0));
                triggeredUploadAck++;
            }
            broadcastChanges();
            return;
        }
        var result = encodeDerivedPattern();
        if (result != null && !result.isEmpty()) {
            if (shouldInterceptDuplicateEncoding(result, interceptDuplicates)) {
                notifyDuplicateEncodingIntercepted();
                return;
            }
            var encodedInventory = tianshuHost.getLogic().getEncodedPatternInv();
            boolean carriesNetworkBlank = isRefundableEncodedPattern(
                    encodedInventory.getStackInSlot(0));
            boolean stagedNetworkBlank = false;
            if (encodedInventory.getStackInSlot(0).isEmpty()) {
                stagedNetworkBlank = stageNetworkBlankPattern();
                if (!stagedNetworkBlank) return;
            }
            if (tianshuMode == TianshuEncodingMode.CLOSED_LOOP) closedLoopEncodeState = 0;
            encodedInventory.setItemDirect(0, result);
            if (stagedNetworkBlank || carriesNetworkBlank) {
                refundableEncodedPattern = result.copy();
            }
            if (TianshuPatternUploadRouting.isValidEncodingResult(result, getPlayer().level())) {
                rememberAutoUploadPattern(encodedInventory.getStackInSlot(0));
                triggeredUploadAck++;
            }
            broadcastChanges();
        }
    }

    private void encodeOmniversalPatternServer(boolean interceptDuplicates) {
        persistOmniversalSlots();
        var encoded = UselessModCompat.encodeMatchingDraft(omniversalDraft, getPlayer().level());
        var result = encoded.pattern();
        if (result.isEmpty()) {
            omniversalStatus = omniversalDraft.isEmpty()
                    ? "ae2lt.tianshu.omniversal.choose" : encoded.reason();
            notifyEncodingFailure(omniversalStatus);
            broadcastChanges();
            return;
        }
        if (shouldInterceptDuplicateEncoding(result, interceptDuplicates)) {
            omniversalStatus = "ae2lt.tianshu.encode.duplicate_blocked";
            notifyDuplicateEncodingIntercepted();
            broadcastChanges();
            return;
        }
        var inventory = tianshuHost.getLogic().getEncodedPatternInv();
        var previous = inventory.getStackInSlot(0);
        if (!previous.isEmpty() && !AEItems.BLANK_PATTERN.is(previous)
                && !PatternDetailsHelper.isEncodedPattern(previous)) return;
        boolean carriesNetworkBlank = isRefundableEncodedPattern(previous);
        boolean staged = false;
        ae2EncodingInProgress = true;
        try {
            UselessModCompat.clearPendingRecipe(tianshuHost.getLogic());
            if (previous.isEmpty()) {
                staged = stageNetworkBlankPattern();
                if (!staged) return;
            }
            inventory.setItemDirect(0, result);
            configuredSource = result.copy();
            omniversalDraft = new OmniversalPatternDraft(result, omniversalDraft.molds());
            restoreOmniversalSlots();
            tianshuHost.setOmniversalPatternDraft(omniversalDraft);
            if (staged || carriesNetworkBlank) refundableEncodedPattern = result.copy();
            omniversalStatus = "ae2lt.tianshu.omniversal.encoded";
            uploadState = 0;
            rememberAutoUploadPattern(inventory.getStackInSlot(0));
            triggeredUploadAck++;
        } finally {
            ae2EncodingInProgress = false;
            if (staged) returnStagedBlankPatternToNetwork();
            broadcastChanges();
        }
    }

    private boolean shouldInterceptDuplicateEncoding(ItemStack candidate, boolean enabled) {
        if (!enabled || candidate == null || candidate.isEmpty()) {
            return false;
        }
        var route = TianshuPatternUploadRouting.classify(candidate, getPlayer().level());
        if (route == TianshuPatternUploadRouting.Route.INVALID) {
            return false;
        }
        var candidateDescription = PatternEncodingDuplicateFilter.describeStack(candidate);
        DUPLICATE_LOG.debug("Check start: player={}, route={}, candidate={}",
                getPlayer().getGameProfile().name(), route, candidateDescription);
        uploadTargets = discoverUploadTargets(true);
        var level = getPlayer().level();
        for (int targetIndex = 0; targetIndex < uploadTargets.size(); targetIndex++) {
            var target = uploadTargets.get(targetIndex);
            var inventory = target.getTerminalPatternInventory();
            var result = PatternEncodingDuplicateFilter.checkEquivalentPattern(
                    inventory, candidate, level);
            if (DUPLICATE_LOG.isDebugEnabled()) {
                DUPLICATE_LOG.debug("Target {}: type={}, group={}, slots={}, occupiedScanned={}, "
                                + "undecodable={}, duplicate={}, matchedSlot={}, method={}, stored={}",
                        targetIndex, target.getClass().getName(),
                        target.getTerminalGroup().name().getString(), inventory.size(),
                        result.occupiedSlots(), result.undecodableSlots(), result.duplicate(),
                        result.matchedSlot(), result.matchMethod(),
                        result.duplicate() ? "matched"
                                : PatternEncodingDuplicateFilter.describeOccupiedStacks(inventory, 8));
            }
            if (result.duplicate()) {
                DUPLICATE_LOG.debug("Check result: BLOCK candidate={} target={} slot={} method={}",
                        candidateDescription, targetIndex, result.matchedSlot(), result.matchMethod());
                return true;
            }
        }
        DUPLICATE_LOG.debug("Check result: ALLOW candidate={} because no equivalent pattern was "
                        + "found across {} eligible targets",
                candidateDescription, uploadTargets.size());
        return false;
    }

    private void notifyDuplicateEncodingIntercepted() {
        if (getPlayer() instanceof ServerPlayer player) {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, net.minecraft.network.chat.Component.translatable(
                    "ae2lt.tianshu.encode.duplicate_blocked"), false);
        }
    }

    private boolean stageNetworkBlankPattern() {
        if (this instanceof com.moakiee.ae2lt.menu.extension.EmbeddedTerminalMenu embedded
                && embedded.stageSharedBlankPattern(getSlots(SlotSemantics.ENCODED_PATTERN).getFirst())) {
            return true;
        }
        var encodedInventory = tianshuHost.getLogic().getEncodedPatternInv();
        if (!encodedInventory.getStackInSlot(0).isEmpty() || !getLinkStatus().connected()) return false;
        var blankPatternKey = AEItemKey.of(AEItems.BLANK_PATTERN.asItem());
        var actionSource = getActionSource();
        long available = storage.extract(
                blankPatternKey, 1, Actionable.SIMULATE, actionSource);
        if (available <= 0) {
            notifyEncodingFailure("ae2lt.tianshu.encode.missing_blank");
            return false;
        }
        long poweredAvailable = StorageHelper.poweredExtraction(
                energySource, storage, blankPatternKey, 1, actionSource, Actionable.SIMULATE);
        if (poweredAvailable <= 0) {
            notifyEncodingFailure("ae2lt.tianshu.encode.insufficient_power");
            return false;
        }
        long extracted = StorageHelper.poweredExtraction(
                energySource, storage, blankPatternKey, 1, actionSource);
        if (extracted <= 0) {
            notifyEncodingFailure("ae2lt.tianshu.encode.extraction_failed");
            return false;
        }
        encodedInventory.setItemDirect(0, AEItems.BLANK_PATTERN.stack((int) extracted));
        return true;
    }

    private void notifyEncodingFailure(String translationKey) {
        if (getPlayer() instanceof ServerPlayer player) {
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player,
                    net.minecraft.network.chat.Component.translatable(translationKey), false);
        }
    }

    private void returnStagedBlankPatternToNetwork() {
        if (!isServerSide() || !getLinkStatus().connected()) return;
        var encodedInventory = tianshuHost.getLogic().getEncodedPatternInv();
        var stack = encodedInventory.getStackInSlot(0);
        if (!AEItems.BLANK_PATTERN.is(stack)) return;
        var blankPatternKey = AEItemKey.of(AEItems.BLANK_PATTERN.asItem());
        long inserted = StorageHelper.poweredInsert(
                energySource, storage, blankPatternKey, stack.getCount(), getActionSource());
        if (inserted <= 0) return;
        var remainder = stack.copy();
        remainder.shrink((int) inserted);
        encodedInventory.setItemDirect(0, remainder);
    }

    private boolean isRefundableEncodedPattern(ItemStack stack) {
        return stack != null && !stack.isEmpty() && !refundableEncodedPattern.isEmpty()
                && ItemStack.isSameItemSameComponents(refundableEncodedPattern, stack);
    }

    /**
     * Compensates a rejected duplicate encoding by replacing exactly this menu's generated pattern
     * with one blank pattern in network storage. If the network cannot accept the refund, the encoded
     * pattern is restored to the terminal so no item is lost.
     */
    private boolean rollbackRefundableEncodedPattern() {
        if (!isServerSide() || !getLinkStatus().connected()) return false;
        var encodedInventory = tianshuHost.getLogic().getEncodedPatternInv();
        var current = encodedInventory.getStackInSlot(0);
        if (!isRefundableEncodedPattern(current)) {
            refundableEncodedPattern = ItemStack.EMPTY;
            return false;
        }

        var debt = refundableEncodedPattern.copy();
        var removed = encodedInventory.extractItem(0, 1, false);
        if (removed.isEmpty() || !ItemStack.isSameItemSameComponents(debt, removed)) {
            if (!removed.isEmpty()) encodedInventory.addItems(removed);
            refundableEncodedPattern = ItemStack.EMPTY;
            return false;
        }

        var blankPatternKey = AEItemKey.of(AEItems.BLANK_PATTERN.asItem());
        long inserted = StorageHelper.poweredInsert(
                energySource, storage, blankPatternKey, 1, getActionSource());
        if (inserted == 1) {
            refundableEncodedPattern = ItemStack.EMPTY;
            return true;
        }

        encodedInventory.addItems(removed);
        refundableEncodedPattern = debt;
        return false;
    }

    private void settleNetworkBlankCharge() {
        // Encoding already consumed the blank. A failed upload leaves the paid encoded item
        // in its slot for the player to retry, edit or remove; it must not dismantle the item.
        refundableEncodedPattern = ItemStack.EMPTY;
    }

    /** Return real blanks left by older terminals or external writers. Read the host, never the virtual slot. */
    private void returnHiddenBlankPatternsToNetwork() {
        if (!isServerSide() || !getLinkStatus().connected()) return;
        var blankInventory = tianshuHost.getLogic().getBlankPatternInv();
        var stack = blankInventory.getStackInSlot(0);
        if (!AEItems.BLANK_PATTERN.is(stack)) return;
        var blankPatternKey = AEItemKey.of(stack);
        long inserted = StorageHelper.poweredInsert(
                energySource, storage, blankPatternKey, stack.getCount(), getActionSource());
        if (inserted <= 0) return;
        var remainder = stack.copy();
        remainder.shrink((int) inserted);
        blankInventory.setItemDirect(0, remainder);
    }

    private ItemStack encodeDerivedPattern() {
        if (tianshuMode != TianshuEncodingMode.CLOSED_LOOP) return ItemStack.EMPTY;
        return encodeSelectedClosedLoopCandidate();
    }

    /** Applies the persistent processing configuration to the freshly encoded pattern. */
    private void applyConfiguredProcessingConversion(
            List<GenericStack> draftInputs, List<GenericStack> draftOutputs) {
        if (tianshuMode != TianshuEncodingMode.PROCESSING
                || processingEncodingType == ProcessingPatternEncodingType.NORMAL) return;
        var inventory = tianshuHost.getLogic().getEncodedPatternInv();
        var source = inventory.getStackInSlot(0);
        if (source.isEmpty()) return;
        var converted = convertConfiguredProcessingPattern(
                source, getAdvancedEncodingConfig(), getOverloadEncodingConfig(), draftInputs, draftOutputs);
        if (converted != null && !converted.isEmpty()) {
            inventory.setItemDirect(0, converted);
        }
    }

    @Nullable
    private ItemStack convertConfiguredProcessingPattern(
            ItemStack source,
            @Nullable ProcessingPatternEncodingType.AdvancedConfig advancedConfig,
            @Nullable ProcessingPatternEncodingType.OverloadConfig overloadConfig,
            List<GenericStack> draftInputs, List<GenericStack> draftOutputs) {
        ItemStack converted = source;
        if (advancedConfig != null) {
            converted = convertToAdvanced(converted, advancedConfig);
            if (converted == null || converted.isEmpty()) return null;
        }
        if (overloadConfig != null) {
            converted = convertToOverload(converted, overloadConfig, draftInputs, draftOutputs);
            if (converted == null || converted.isEmpty()) return null;
        }
        return converted;
    }

    @Nullable
    private ItemStack convertToAdvanced(
            ItemStack source, @Nullable ProcessingPatternEncodingType.AdvancedConfig config) {
        if (config == null) return null;
        int slotCount = getProcessingInputSlots().length;
        var sides = new ArrayList<Integer>(slotCount);
        for (int i = 0; i < slotCount; i++) sides.add(config.direction(i));
        return AdvancedAECompat.encodeWithDirections(source, getPlayer().level(), sides);
    }

    @Nullable
    private ItemStack convertToOverload(
            ItemStack source, @Nullable ProcessingPatternEncodingType.OverloadConfig config,
            List<GenericStack> draftInputs, List<GenericStack> draftOutputs) {
        if (config == null) return null;
        try {
            var editable = conversionService.resolveEditableSource(
                    source, new Ae2PlainPatternResolver(getPlayer().level()), registryAccess())
                    .orElse(null);
            if (editable == null) return null;
            var parsed = editable.parsedPattern();
            var builder = EncodedOverloadPattern.builder();
            for (var input : parsed.inputs()) {
                builder.input(input.slotIndex(), isEncodedSlotIdOnly(
                        AEItemKey.of(input.stack()), draftInputs, config::isInputIdOnly)
                        ? MatchMode.ID_ONLY : MatchMode.STRICT);
            }
            for (var output : parsed.outputs()) {
                builder.output(output.slotIndex(), isEncodedSlotIdOnly(
                        AEItemKey.of(output.stack()), draftOutputs, config::isOutputIdOnly)
                        ? MatchMode.ID_ONLY : MatchMode.STRICT);
            }
            return conversionService.createOverloadPatternStack(
                    (OverloadPatternItem) ModItems.OVERLOAD_PATTERN.get(), parsed, builder.build());
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static boolean isEncodedSlotIdOnly(
            AEKey key, List<GenericStack> draft, java.util.function.IntPredicate idOnly) {
        boolean found = false;
        for (int slot = 0; slot < draft.size(); slot++) {
            var stack = draft.get(slot);
            if (stack == null || !stack.what().equals(key)) continue;
            // AE2 removes blank slots and merges equal keys. Attach the mode to the original
            // item, not its former screen index; a merged strict requirement stays strict.
            if (!idOnly.test(slot)) return false;
            found = true;
        }
        return found;
    }

    private ItemStack encodeSelectedClosedLoopCandidate() {
        if (closedLoopDraftDirty) rebuildClosedLoopDraft();
        if (closedLoopPreparedPayload == null
                || closedLoopDraftStatus != ClosedLoopDraftStatus.VALID
                && closedLoopDraftStatus != ClosedLoopDraftStatus.ENCODED) {
            closedLoopEncodeState = closedLoopDraftStatus == ClosedLoopDraftStatus.MEMBER_UNDECODABLE
                    ? 1 : 2;
            broadcastChanges();
            return ItemStack.EMPTY;
        }
        return ((ClosedLoopPatternItem) ModItems.CLOSED_LOOP_PATTERN.get()).createStack(
                closedLoopPreparedPayload, registryAccess());
    }

    public record ClosedLoopMemberEdit(int slot, long copies) {
    }

    public record ClosedLoopMemberMove(int slot, int direction) {
    }

    public record ClosedLoopMultiplierEdit(int execution, int stored) {
    }

    private final class ClosedLoopMemberSlot extends FakeSlot {
        private ClosedLoopMemberSlot(AppEngInternalInventory inventory, int slot) {
            super(inventory, slot);
            setHideAmount(true);
        }

        @Override
        public void set(ItemStack stack) {
            super.set(stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return canUseAsClosedLoopMember(stack);
        }

        @Override
        public boolean canSetFilterTo(ItemStack stack) {
            return stack.isEmpty() || canUseAsClosedLoopMember(stack);
        }

        @Override
        public void setFilterTo(ItemStack stack) {
            if (canSetFilterTo(stack)) super.setFilterTo(stack);
        }

        private boolean canUseAsClosedLoopMember(ItemStack stack) {
            return stack != null && !stack.isEmpty()
                    && PatternDetailsHelper.isEncodedPattern(stack)
                    && !isExecutionMemberReference(stack);
        }
    }

    private final class ClosedLoopOutputSlot extends FakeSlot {
        private ClosedLoopOutputSlot(AppEngInternalInventory inventory) {
            super(inventory, 0);
        }

        @Override
        public void set(ItemStack stack) {
            if (!canSetFilterTo(stack)) return;
            var marked = stack == null ? null : GenericStack.fromItemStack(stack);
            super.set(marked == null
                    ? ItemStack.EMPTY : GenericStack.wrapInItemStack(marked.what(), 1));
            onClosedLoopPrimaryOutputMarked();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return canSetFilterTo(stack);
        }

        @Override
        public boolean canSetFilterTo(ItemStack stack) {
            return stack == null || stack.isEmpty() || GenericStack.fromItemStack(stack) != null;
        }
    }

    private static final class ClosedLoopReadonlySlot extends AppEngSlot {
        private ClosedLoopReadonlySlot(AppEngInternalInventory inventory, int slot) {
            super(inventory, slot);
            setNotDraggable();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public ItemStack remove(int amount) {
            return ItemStack.EMPTY;
        }
    }
    @Override public TianshuMaintenanceSession getMaintenanceSession() { return maintenanceSession; }
    @Override public appeng.menu.me.common.MEStorageMenu maintenanceMenu() { return this; }
    @Override public boolean isMaintenanceAvailable() { return maintenanceAvailable; }
    @Override public boolean isMaintainableView() {
        return getTerminalViewMode() == TianshuTerminalViewMode.MAINTAINABLE;
    }
    @Override public int getTianshuSelectionRevision() { return tianshuSelectionRevision; }
}
