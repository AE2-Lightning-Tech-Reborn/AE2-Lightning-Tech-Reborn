package com.moakiee.ae2lt.network;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.network.hub.DeviceHubActionPacket;
import com.moakiee.ae2lt.network.hub.DeviceHubSyncPacket;
import com.moakiee.ae2lt.network.hub.OpenDeviceHubPacket;
import com.moakiee.ae2lt.network.hub.OpenEntityDeviceHubPacket;
import com.moakiee.ae2lt.network.railgun.RailgunBeamChainFxPacket;
import com.moakiee.ae2lt.network.railgun.RailgunBeamTogglePacket;
import com.moakiee.ae2lt.network.railgun.RailgunBeamUpdatePacket;
import com.moakiee.ae2lt.network.railgun.RailgunFirePacket;
import com.moakiee.ae2lt.network.railgun.RailgunRecoilFxPacket;
import com.moakiee.ae2lt.network.tianshu.OpenMaintenanceEditorPacket;
import com.moakiee.ae2lt.network.tianshu.ClosedLoopResultPagePacket;
import com.moakiee.ae2lt.network.tianshu.MaintenanceEditorSyncPacket;
import com.moakiee.ae2lt.network.tianshu.EncodeUnencodedLoopPacket;
import com.moakiee.ae2lt.network.tianshu.RequestClosedLoopResultPagePacket;
import com.moakiee.ae2lt.network.tianshu.SaveMaintenanceRulePacket;
import com.moakiee.ae2lt.network.tianshu.MaintenanceSummarySyncPacket;
import com.moakiee.ae2lt.network.tianshu.SaveGlobalReservePacket;
import com.moakiee.ae2lt.network.tianshu.RequestUploadTargetsPacket;
import com.moakiee.ae2lt.network.tianshu.SelectOmniversalPatternPacket;
import com.moakiee.ae2lt.network.tianshu.UploadPatternToTargetPacket;
import com.moakiee.ae2lt.network.tianshu.UploadTargetsSyncPacket;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = AE2LightningTech.MODID)
public final class NetworkInit {
    private NetworkInit() {
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("6");
        com.moakiee.ae2lt.tiangong.PhasePackets.register(registrar.versioned("7"));
        registrar.playToClient(LargeFactoryCatalogPacket.TYPE, LargeFactoryCatalogPacket.STREAM_CODEC, LargeFactoryCatalogPacket::handle);
        registrar.playToClient(LargeFactoryStatusPacket.TYPE, LargeFactoryStatusPacket.STREAM_CODEC, LargeFactoryStatusPacket::handle);
        registrar.playToClient(MultiblockIssueHighlightPacket.TYPE, MultiblockIssueHighlightPacket.STREAM_CODEC, MultiblockIssueHighlightPacket::handle);
        registrar.playToServer(ReturnToDeviceManagementPacket.TYPE, ReturnToDeviceManagementPacket.STREAM_CODEC, ReturnToDeviceManagementPacket::handle);
        registrar.playToServer(NetworkManagementRequestPacket.TYPE, NetworkManagementRequestPacket.STREAM_CODEC, NetworkManagementRequestPacket::handle);
        registrar.playToClient(NetworkManagementSyncPacket.TYPE, NetworkManagementSyncPacket.STREAM_CODEC, NetworkManagementSyncPacket::handle);
        registrar.playToClient(com.moakiee.ae2lt.network.mest.MestMenuSyncPacket.TYPE,
                com.moakiee.ae2lt.network.mest.MestMenuSyncPacket.STREAM_CODEC,
                com.moakiee.ae2lt.network.mest.MestMenuSyncPacket::handle);
        registrar.playToClient(com.moakiee.ae2lt.network.tianshu.BigStockPacket.TYPE,
                com.moakiee.ae2lt.network.tianshu.BigStockPacket.STREAM_CODEC,
                com.moakiee.ae2lt.network.tianshu.BigStockPacket::handle);
        registrar.playToServer(com.moakiee.ae2lt.network.tianshu.ConfirmBigAmountPacket.TYPE,
                com.moakiee.ae2lt.network.tianshu.ConfirmBigAmountPacket.STREAM_CODEC,
                com.moakiee.ae2lt.network.tianshu.ConfirmBigAmountPacket::handle);
        registrar.playToServer(EncodeUnencodedLoopPacket.TYPE,
                EncodeUnencodedLoopPacket.STREAM_CODEC, EncodeUnencodedLoopPacket::handle);
        registrar.playToServer(com.moakiee.ae2lt.network.jei.WirelessJeiSupplyPacket.TYPE,
                com.moakiee.ae2lt.network.jei.WirelessJeiSupplyPacket.STREAM_CODEC,
                com.moakiee.ae2lt.network.jei.WirelessJeiSupplyPacket::handle);
        registrar.playToClient(com.moakiee.ae2lt.network.jei.WirelessJeiSupplyResultPacket.TYPE,
                com.moakiee.ae2lt.network.jei.WirelessJeiSupplyResultPacket.STREAM_CODEC,
                com.moakiee.ae2lt.network.jei.WirelessJeiSupplyResultPacket::handle);
        registrar.playToServer(com.moakiee.ae2lt.network.tianshu.OpenPatternEncodingTerminalPacket.TYPE,
                com.moakiee.ae2lt.network.tianshu.OpenPatternEncodingTerminalPacket.STREAM_CODEC,
                com.moakiee.ae2lt.network.tianshu.OpenPatternEncodingTerminalPacket::handle);

        registrar.playToServer(
                WirelessConnectorUsePacket.TYPE,
                WirelessConnectorUsePacket.STREAM_CODEC,
                WirelessConnectorUsePacket::handle);
        registrar.versioned("2").playToServer(
                FrequencyCardUsePacket.TYPE,
                FrequencyCardUsePacket.STREAM_CODEC,
                FrequencyCardUsePacket::handle);
        registrar.playToServer(
                FrequencyCardLinkShortcutPacket.TYPE,
                FrequencyCardLinkShortcutPacket.STREAM_CODEC,
                FrequencyCardLinkShortcutPacket::handle);
        registrar.playToServer(
                CycleFrequencyCardModePacket.TYPE,
                CycleFrequencyCardModePacket.STREAM_CODEC,
                CycleFrequencyCardModePacket::handle);
        registrar.playToServer(
                OpenFrequencyMenuPacket.TYPE,
                OpenFrequencyMenuPacket.STREAM_CODEC,
                OpenFrequencyMenuPacket::handle);
        registrar.playToServer(
                MatrixControllerActionPacket.TYPE,
                MatrixControllerActionPacket.STREAM_CODEC,
                MatrixControllerActionPacket::handle);
        registrar.playToServer(MatrixPatternMigrationActionPacket.TYPE,
                MatrixPatternMigrationActionPacket.STREAM_CODEC, MatrixPatternMigrationActionPacket::handle);
        registrar.playToClient(MatrixPatternMigrationStatusPacket.TYPE,
                MatrixPatternMigrationStatusPacket.STREAM_CODEC, MatrixPatternMigrationStatusPacket::handle);
        registrar.playToServer(
                TianshuControllerActionPacket.TYPE,
                TianshuControllerActionPacket.STREAM_CODEC,
                TianshuControllerActionPacket::handle);

        // frequency system: C→S
        registrar.playToServer(
                CreateFrequencyPacket.TYPE,
                CreateFrequencyPacket.STREAM_CODEC,
                CreateFrequencyPacket::handle);
        registrar.playToServer(
                DeleteFrequencyPacket.TYPE,
                DeleteFrequencyPacket.STREAM_CODEC,
                DeleteFrequencyPacket::handle);
        registrar.playToServer(
                EditFrequencyPacket.TYPE,
                EditFrequencyPacket.STREAM_CODEC,
                EditFrequencyPacket::handle);
        registrar.playToServer(
                SelectFrequencyPacket.TYPE,
                SelectFrequencyPacket.STREAM_CODEC,
                SelectFrequencyPacket::handle);
        registrar.playToServer(
                ChangeMemberPacket.TYPE,
                ChangeMemberPacket.STREAM_CODEC,
                ChangeMemberPacket::handle);

        // S→C
        registrar.playToClient(
                EasterEggPacket.TYPE,
                EasterEggPacket.STREAM_CODEC,
                EasterEggPacket::handle);
        registrar.playToClient(
                SyncFrequencyListPacket.TYPE,
                SyncFrequencyListPacket.STREAM_CODEC,
                SyncFrequencyListPacket::handle);
        registrar.playToClient(
                SyncFrequencyDetailPacket.TYPE,
                SyncFrequencyDetailPacket.STREAM_CODEC,
                SyncFrequencyDetailPacket::handle);
        registrar.playToClient(
                UpdateFrequencyBasicPacket.TYPE,
                UpdateFrequencyBasicPacket.STREAM_CODEC,
                UpdateFrequencyBasicPacket::handle);
        registrar.playToClient(
                FrequencyResponsePacket.TYPE,
                FrequencyResponsePacket.STREAM_CODEC,
                FrequencyResponsePacket::handle);
        registrar.playToClient(
                CelestweaveSubmoduleActivePacket.TYPE,
                CelestweaveSubmoduleActivePacket.STREAM_CODEC,
                CelestweaveSubmoduleActivePacket::handle);
        registrar.versioned("flight-settings-2").playToClient(
                FlightInertiaSyncPacket.TYPE,
                FlightInertiaSyncPacket.STREAM_CODEC,
                FlightInertiaSyncPacket::handle);
        registrar.playToClient(
                PhaseLockProtectionSyncPacket.TYPE,
                PhaseLockProtectionSyncPacket.STREAM_CODEC,
                PhaseLockProtectionSyncPacket::handle);
        registrar.playToClient(
                ShieldHitFeedbackSuppressionPacket.TYPE,
                ShieldHitFeedbackSuppressionPacket.STREAM_CODEC,
                ShieldHitFeedbackSuppressionPacket::handle);

        // Railgun: C→S (RailgunOpenGuiPacket removed — replaced by OpenDeviceHubPacket)
        registrar.playToServer(
                RailgunBeamTogglePacket.TYPE,
                RailgunBeamTogglePacket.STREAM_CODEC,
                RailgunBeamTogglePacket::handle);
        // Railgun: S→C
        registrar.playToClient(
                RailgunFirePacket.TYPE,
                RailgunFirePacket.STREAM_CODEC,
                RailgunFirePacket::handle);
        registrar.versioned("railgun-beam-2").playToClient(
                RailgunBeamUpdatePacket.TYPE,
                RailgunBeamUpdatePacket.STREAM_CODEC,
                RailgunBeamUpdatePacket::handle);
        registrar.versioned("railgun-beam-2").playToClient(
                RailgunBeamChainFxPacket.TYPE,
                RailgunBeamChainFxPacket.STREAM_CODEC,
                RailgunBeamChainFxPacket::handle);
        registrar.playToClient(
                RailgunRecoilFxPacket.TYPE,
                RailgunRecoilFxPacket.STREAM_CODEC,
                RailgunRecoilFxPacket::handle);

        registrar.playToServer(
                DashPacket.TYPE,
                DashPacket.STREAM_CODEC,
                DashPacket::handle);
        registrar.playToServer(
                PhaseFlightInputPacket.TYPE,
                PhaseFlightInputPacket.STREAM_CODEC,
                PhaseFlightInputPacket::handle);

        // Device Hub: C→S
        registrar.playToServer(
                OpenDeviceHubPacket.TYPE,
                OpenDeviceHubPacket.STREAM_CODEC,
                OpenDeviceHubPacket::handle);
        registrar.playToServer(
                OpenEntityDeviceHubPacket.TYPE,
                OpenEntityDeviceHubPacket.STREAM_CODEC,
                OpenEntityDeviceHubPacket::handle);
        registrar.playToServer(
                DeviceHubActionPacket.TYPE,
                DeviceHubActionPacket.STREAM_CODEC,
                DeviceHubActionPacket::handle);
        // Device Hub: S→C
        registrar.playToClient(
                DeviceHubSyncPacket.TYPE,
                DeviceHubSyncPacket.STREAM_CODEC,
                DeviceHubSyncPacket::handle);

        registrar.playToServer(
                OpenMaintenanceEditorPacket.TYPE,
                OpenMaintenanceEditorPacket.STREAM_CODEC,
                OpenMaintenanceEditorPacket::handle);
        registrar.playToServer(
                SaveMaintenanceRulePacket.TYPE,
                SaveMaintenanceRulePacket.STREAM_CODEC,
                SaveMaintenanceRulePacket::handle);
        registrar.playToClient(
                MaintenanceEditorSyncPacket.TYPE,
                MaintenanceEditorSyncPacket.STREAM_CODEC,
                MaintenanceEditorSyncPacket::handle);
        registrar.playToClient(
                MaintenanceSummarySyncPacket.TYPE,
                MaintenanceSummarySyncPacket.STREAM_CODEC,
                MaintenanceSummarySyncPacket::handle);
        registrar.playToServer(
                SaveGlobalReservePacket.TYPE,
                SaveGlobalReservePacket.STREAM_CODEC,
                SaveGlobalReservePacket::handle);
        registrar.playToServer(
                SelectOmniversalPatternPacket.TYPE,
                SelectOmniversalPatternPacket.STREAM_CODEC,
                SelectOmniversalPatternPacket::handle);
        registrar.versioned("upload-target-query-3").playToServer(
                RequestUploadTargetsPacket.TYPE,
                RequestUploadTargetsPacket.STREAM_CODEC,
                RequestUploadTargetsPacket::handle);
        registrar.playToServer(
                RequestClosedLoopResultPagePacket.TYPE,
                RequestClosedLoopResultPagePacket.STREAM_CODEC,
                RequestClosedLoopResultPagePacket::handle);
        registrar.versioned("upload-target-2").playToServer(
                UploadPatternToTargetPacket.TYPE,
                UploadPatternToTargetPacket.STREAM_CODEC,
                UploadPatternToTargetPacket::handle);
        registrar.versioned("upload-target-query-3").playToClient(
                UploadTargetsSyncPacket.TYPE,
                UploadTargetsSyncPacket.STREAM_CODEC,
                UploadTargetsSyncPacket::handle);
        registrar.playToClient(
                ClosedLoopResultPagePacket.TYPE,
                ClosedLoopResultPagePacket.STREAM_CODEC,
                ClosedLoopResultPagePacket::handle);

        // World Arc Processing
        registrar.playToClient(
                com.moakiee.ae2lt.arc.network.ArcCatalogPacket.TYPE,
                com.moakiee.ae2lt.arc.network.ArcCatalogPacket.STREAM_CODEC,
                com.moakiee.ae2lt.arc.network.ArcCatalogPacket::handle);
        registrar.playToClient(
                com.moakiee.ae2lt.arc.network.ArcVisualSyncPacket.TYPE,
                com.moakiee.ae2lt.arc.network.ArcVisualSyncPacket.STREAM_CODEC,
                com.moakiee.ae2lt.arc.network.ArcVisualSyncPacket::handle);
        registrar.playToServer(
                com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket.TYPE,
                com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket.STREAM_CODEC,
                com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket::handle);
        registrar.playToServer(
                com.moakiee.ae2lt.arc.network.ArcAnalyzerQueryPacket.TYPE,
                com.moakiee.ae2lt.arc.network.ArcAnalyzerQueryPacket.STREAM_CODEC,
                com.moakiee.ae2lt.arc.network.ArcAnalyzerQueryPacket::handle);
        registrar.playToClient(
                com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket.TYPE,
                com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket.STREAM_CODEC,
                com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket::handle);
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(AE2LightningTech.MODID, path);
    }
}
