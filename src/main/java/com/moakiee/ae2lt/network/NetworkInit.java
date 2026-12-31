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
import com.moakiee.ae2lt.network.tianshu.MaintenanceEditorSyncPacket;
import com.moakiee.ae2lt.network.tianshu.MaintenanceSummarySyncPacket;
import com.moakiee.ae2lt.network.tianshu.ClosedLoopResultPagePacket;
import com.moakiee.ae2lt.network.tianshu.EncodeUnencodedLoopPacket;
import com.moakiee.ae2lt.network.tianshu.OpenMaintenanceEditorPacket;
import com.moakiee.ae2lt.network.tianshu.RequestClosedLoopResultPagePacket;
import com.moakiee.ae2lt.network.tianshu.RequestUploadTargetsPacket;
import com.moakiee.ae2lt.network.tianshu.SaveGlobalReservePacket;
import com.moakiee.ae2lt.network.tianshu.SaveMaintenanceRulePacket;
import com.moakiee.ae2lt.network.tianshu.UploadPatternToTargetPacket;
import com.moakiee.ae2lt.network.tianshu.UploadTargetsSyncPacket;
import com.moakiee.ae2lt.network.tianshu.SelectOmniversalPatternPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

public final class NetworkInit {
    // Version 3 adds the research-note screen message.
    // Version 4 encodes recipe outputs and assembler animations with separate VarInt counts.
    // Version 5 adds workstation/JEI packets, seed-return fields, scoped Easter eggs and railgun modes.
    // Version 6 adds the frequency-card link shortcut packet.
    // Version 11 adds wireless JEI crafting requests and craftable ingredient offers.
    // Version 12 requires executable exact reports in native AE2 confirmation packets.
    // Version 17 adds upload target query identifiers.
    // Version 18 adds the owned entity device hub request.
    // Version 19 removes the Pigmee animation and research packets.
    // Version 21 adds the report revision and action to closed-loop requests.
    // Version 22 adds controller diagnostics and factory snapshots.
    // Version 23 adds elytra flight sync and frequency card mode cycling.
    // Version 24 adds Tiangong and Phase Workstation sync packets.
    // Version 25 unifies workstation phase views, missing-parts counts, and module-grouped phase rows.
    // Version 26 adds the group editor panel to PhasePackets.View.
    // Version 27 adds World Arc Processing packets.
    // Version 28 syncs the effective arc catalog and analyzer diagnostics.
    private static final String PROTOCOL_VERSION = "28";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            id("main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals);

    private static int nextPacketId;
    private static boolean registered;

    private NetworkInit() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        CHANNEL.registerMessage(nextPacketId++, com.moakiee.ae2lt.network.jei.WirelessJeiSupplyPacket.class,
                (p, b) -> p.write(b), com.moakiee.ae2lt.network.jei.WirelessJeiSupplyPacket::read,
                com.moakiee.ae2lt.network.jei.WirelessJeiSupplyPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(nextPacketId++, com.moakiee.ae2lt.network.jei.WirelessJeiSupplyResultPacket.class,
                (p, b) -> p.write(b), com.moakiee.ae2lt.network.jei.WirelessJeiSupplyResultPacket::read,
                com.moakiee.ae2lt.network.jei.WirelessJeiSupplyResultPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(nextPacketId++, com.moakiee.ae2lt.network.tianshu.BigStockPacket.class,
                (p, b) -> p.write(b), com.moakiee.ae2lt.network.tianshu.BigStockPacket::read,
                com.moakiee.ae2lt.network.tianshu.BigStockPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(nextPacketId++, com.moakiee.ae2lt.network.tianshu.ConfirmBigAmountPacket.class,
                (p, b) -> p.write(b), com.moakiee.ae2lt.network.tianshu.ConfirmBigAmountPacket::read,
                com.moakiee.ae2lt.network.tianshu.ConfirmBigAmountPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        CHANNEL.registerMessage(
                nextPacketId++,
                WirelessConnectorUsePacket.class,
                WirelessConnectorUsePacket::encode,
                WirelessConnectorUsePacket::decode,
                WirelessConnectorUsePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        // frequency card: C→S (write-style codec)
        CHANNEL.registerMessage(
                nextPacketId++,
                FrequencyCardUsePacket.class,
                (pkt, buf) -> pkt.write(buf),
                FrequencyCardUsePacket::decode,
                FrequencyCardUsePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                CycleFrequencyCardModePacket.class,
                (pkt, buf) -> pkt.write(buf),
                CycleFrequencyCardModePacket::decode,
                CycleFrequencyCardModePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(nextPacketId++, FrequencyCardLinkShortcutPacket.class,
                (pkt, buf) -> pkt.write(buf), FrequencyCardLinkShortcutPacket::decode,
                FrequencyCardLinkShortcutPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        // controller UI: C→S
        CHANNEL.registerMessage(
                nextPacketId++,
                MatrixControllerActionPacket.class,
                MatrixControllerActionPacket::encode,
                MatrixControllerActionPacket::decode,
                MatrixControllerActionPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                TianshuControllerActionPacket.class,
                TianshuControllerActionPacket::encode,
                TianshuControllerActionPacket::decode,
                TianshuControllerActionPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                OpenFrequencyMenuPacket.class,
                OpenFrequencyMenuPacket::encode,
                OpenFrequencyMenuPacket::decode,
                OpenFrequencyMenuPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));

        // frequency system: C→S
        CHANNEL.registerMessage(
                nextPacketId++,
                CreateFrequencyPacket.class,
                CreateFrequencyPacket::encode,
                CreateFrequencyPacket::decode,
                CreateFrequencyPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                DeleteFrequencyPacket.class,
                DeleteFrequencyPacket::encode,
                DeleteFrequencyPacket::decode,
                DeleteFrequencyPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                EditFrequencyPacket.class,
                EditFrequencyPacket::encode,
                EditFrequencyPacket::decode,
                EditFrequencyPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                SelectFrequencyPacket.class,
                SelectFrequencyPacket::encode,
                SelectFrequencyPacket::decode,
                SelectFrequencyPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                ChangeMemberPacket.class,
                ChangeMemberPacket::encode,
                ChangeMemberPacket::decode,
                ChangeMemberPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));

        // S→C
        CHANNEL.registerMessage(
                nextPacketId++,
                EasterEggPacket.class,
                EasterEggPacket::encode,
                EasterEggPacket::decode,
                EasterEggPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                SyncFrequencyListPacket.class,
                SyncFrequencyListPacket::encode,
                SyncFrequencyListPacket::decode,
                SyncFrequencyListPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                SyncFrequencyDetailPacket.class,
                SyncFrequencyDetailPacket::encode,
                SyncFrequencyDetailPacket::decode,
                SyncFrequencyDetailPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                UpdateFrequencyBasicPacket.class,
                UpdateFrequencyBasicPacket::encode,
                UpdateFrequencyBasicPacket::decode,
                UpdateFrequencyBasicPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                FrequencyResponsePacket.class,
                FrequencyResponsePacket::encode,
                FrequencyResponsePacket::decode,
                FrequencyResponsePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                CelestweaveSubmoduleActivePacket.class,
                (pkt, buf) -> pkt.write(buf),
                CelestweaveSubmoduleActivePacket::decode,
                CelestweaveSubmoduleActivePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                FlightInertiaSyncPacket.class,
                (pkt, buf) -> pkt.write(buf),
                FlightInertiaSyncPacket::decode,
                FlightInertiaSyncPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                PhaseLockProtectionSyncPacket.class,
                (pkt, buf) -> pkt.write(buf),
                PhaseLockProtectionSyncPacket::decode,
                PhaseLockProtectionSyncPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                ShieldHitFeedbackSuppressionPacket.class,
                (pkt, buf) -> pkt.write(buf),
                ShieldHitFeedbackSuppressionPacket::decode,
                ShieldHitFeedbackSuppressionPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        // railgun: C→S
        CHANNEL.registerMessage(
                nextPacketId++,
                RailgunBeamTogglePacket.class,
                (pkt, buf) -> pkt.write(buf),
                RailgunBeamTogglePacket::decode,
                RailgunBeamTogglePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        // railgun: S→C
        CHANNEL.registerMessage(
                nextPacketId++,
                RailgunFirePacket.class,
                (pkt, buf) -> pkt.write(buf),
                RailgunFirePacket::decode,
                RailgunFirePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                RailgunBeamUpdatePacket.class,
                (pkt, buf) -> pkt.write(buf),
                RailgunBeamUpdatePacket::decode,
                RailgunBeamUpdatePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                RailgunBeamChainFxPacket.class,
                (pkt, buf) -> pkt.write(buf),
                RailgunBeamChainFxPacket::decode,
                RailgunBeamChainFxPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                RailgunRecoilFxPacket.class,
                (pkt, buf) -> pkt.write(buf),
                RailgunRecoilFxPacket::decode,
                RailgunRecoilFxPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        // dash (Celestweave legs module): C→S
        CHANNEL.registerMessage(
                nextPacketId++,
                DashPacket.class,
                (pkt, buf) -> pkt.write(buf),
                DashPacket::decode,
                DashPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                PhaseFlightInputPacket.class,
                (pkt, buf) -> pkt.write(buf),
                PhaseFlightInputPacket::decode,
                PhaseFlightInputPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));

        // Device Hub: C→S
        CHANNEL.registerMessage(
                nextPacketId++,
                OpenDeviceHubPacket.class,
                (pkt, buf) -> pkt.write(buf),
                OpenDeviceHubPacket::decode,
                OpenDeviceHubPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                DeviceHubActionPacket.class,
                (pkt, buf) -> pkt.write(buf),
                DeviceHubActionPacket::decode,
                DeviceHubActionPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        // Device Hub: S→C
        CHANNEL.registerMessage(
                nextPacketId++,
                DeviceHubSyncPacket.class,
                (pkt, buf) -> pkt.write(buf),
                DeviceHubSyncPacket::decode,
                DeviceHubSyncPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        // Tianshu pattern terminal maintenance/upload: C→S
        CHANNEL.registerMessage(
                nextPacketId++,
                OpenMaintenanceEditorPacket.class,
                (pkt, buf) -> pkt.write(buf),
                OpenMaintenanceEditorPacket::decode,
                OpenMaintenanceEditorPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                SaveMaintenanceRulePacket.class,
                (pkt, buf) -> pkt.write(buf),
                SaveMaintenanceRulePacket::decode,
                SaveMaintenanceRulePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                SaveGlobalReservePacket.class,
                (pkt, buf) -> pkt.write(buf),
                SaveGlobalReservePacket::decode,
                SaveGlobalReservePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                RequestUploadTargetsPacket.class,
                (pkt, buf) -> pkt.write(buf),
                RequestUploadTargetsPacket::decode,
                RequestUploadTargetsPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                RequestClosedLoopResultPagePacket.class,
                (pkt, buf) -> pkt.write(buf),
                RequestClosedLoopResultPagePacket::decode,
                RequestClosedLoopResultPagePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                UploadPatternToTargetPacket.class,
                (pkt, buf) -> pkt.write(buf),
                UploadPatternToTargetPacket::decode,
                UploadPatternToTargetPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        // Tianshu pattern terminal: S→C
        CHANNEL.registerMessage(
                nextPacketId++,
                MaintenanceEditorSyncPacket.class,
                (pkt, buf) -> pkt.write(buf),
                MaintenanceEditorSyncPacket::decode,
                MaintenanceEditorSyncPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                MaintenanceSummarySyncPacket.class,
                (pkt, buf) -> pkt.write(buf),
                MaintenanceSummarySyncPacket::decode,
                MaintenanceSummarySyncPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                UploadTargetsSyncPacket.class,
                (pkt, buf) -> pkt.write(buf),
                UploadTargetsSyncPacket::decode,
                UploadTargetsSyncPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                ClosedLoopResultPagePacket.class,
                (pkt, buf) -> pkt.write(buf),
                ClosedLoopResultPagePacket::decode,
                ClosedLoopResultPagePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(
                nextPacketId++,
                MatrixPatternMigrationActionPacket.class,
                MatrixPatternMigrationActionPacket::encode, MatrixPatternMigrationActionPacket::decode,
                MatrixPatternMigrationActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                MatrixPatternMigrationStatusPacket.class,
                MatrixPatternMigrationStatusPacket::encode, MatrixPatternMigrationStatusPacket::decode,
                MatrixPatternMigrationStatusPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(nextPacketId++, ReturnToDeviceManagementPacket.class,
                (p, b) -> p.write(b), ReturnToDeviceManagementPacket::decode,
                ReturnToDeviceManagementPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(nextPacketId++, NetworkManagementRequestPacket.class,
                (p, b) -> p.write(b), NetworkManagementRequestPacket::decode,
                NetworkManagementRequestPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(nextPacketId++, NetworkManagementSyncPacket.class,
                (p, b) -> p.write(b), NetworkManagementSyncPacket::decode,
                NetworkManagementSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(
                nextPacketId++,
                SelectOmniversalPatternPacket.class,
                SelectOmniversalPatternPacket::write,
                SelectOmniversalPatternPacket::decode,
                SelectOmniversalPatternPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                OpenEntityDeviceHubPacket.class,
                OpenEntityDeviceHubPacket::write,
                OpenEntityDeviceHubPacket::decode,
                OpenEntityDeviceHubPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(
                nextPacketId++,
                EncodeUnencodedLoopPacket.class,
                EncodeUnencodedLoopPacket::write,
                EncodeUnencodedLoopPacket::decode,
                EncodeUnencodedLoopPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(nextPacketId++, MultiblockIssueHighlightPacket.class,
                (packet, buf) -> MultiblockIssueHighlightPacket.encode(buf, packet), MultiblockIssueHighlightPacket::decode,
                MultiblockIssueHighlightPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(nextPacketId++, LargeFactoryStatusPacket.class,
                (packet, buf) -> LargeFactoryStatusPacket.encode(buf, packet), LargeFactoryStatusPacket::decode,
                LargeFactoryStatusPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        nextPacketId = com.moakiee.ae2lt.tiangong.PhasePackets.register(CHANNEL, nextPacketId);
        // World Arc Processing (v4)
        CHANNEL.registerMessage(nextPacketId++, com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket.class,
                com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket::write,
                com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket::read,
                com.moakiee.ae2lt.arc.network.ArcDeviceConfigPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(nextPacketId++, com.moakiee.ae2lt.arc.network.ArcAnalyzerQueryPacket.class,
                com.moakiee.ae2lt.arc.network.ArcAnalyzerQueryPacket::write,
                com.moakiee.ae2lt.arc.network.ArcAnalyzerQueryPacket::read,
                com.moakiee.ae2lt.arc.network.ArcAnalyzerQueryPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(nextPacketId++, com.moakiee.ae2lt.arc.network.ArcVisualSyncPacket.class,
                com.moakiee.ae2lt.arc.network.ArcVisualSyncPacket::write,
                com.moakiee.ae2lt.arc.network.ArcVisualSyncPacket::read,
                com.moakiee.ae2lt.arc.network.ArcVisualSyncPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(nextPacketId++, com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket.class,
                com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket::write,
                com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket::read,
                com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(nextPacketId++, com.moakiee.ae2lt.arc.network.ArcCatalogPacket.class,
                com.moakiee.ae2lt.arc.network.ArcCatalogPacket::write,
                com.moakiee.ae2lt.arc.network.ArcCatalogPacket::read,
                com.moakiee.ae2lt.arc.network.ArcCatalogPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(AE2LightningTech.MODID, path);
    }

    public static void sendToServer(Object message) {
        CHANNEL.sendToServer(message);
    }

    public static void sendToPlayer(ServerPlayer player, Object message) {
        CHANNEL.sendTo(message, player.connection.connection, NetworkDirection.PLAY_TO_CLIENT);
    }

    public static void sendToPlayersNear(
            ServerLevel level, double x, double y, double z, double radius, Object message) {
        CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                x, y, z, radius, level.dimension())), message);
    }
}
