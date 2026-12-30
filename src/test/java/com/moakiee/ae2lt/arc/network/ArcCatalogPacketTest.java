package com.moakiee.ae2lt.arc.network;

import com.google.gson.JsonParser;
import com.moakiee.ae2lt.arc.engine.ArcProgram;
import com.moakiee.ae2lt.arc.engine.ArcProgramCodec;
import com.moakiee.ae2lt.arc.recipe.ArcCatalog;
import com.moakiee.ae2lt.arc.recipe.ArcFactoryOrders.Resolved;
import com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe;
import com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex;
import com.moakiee.ae2lt.integration.recipeviewer.ArcProcessingDisplayLines;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ArcCatalogPacketTest {
    private static final ResourceLocation ID = ResourceLocation.parse("test:stone");
    private static final String STEP = "'input_block':'stone','output_block':'dirt','length_groups':[[4]]";
    private final RecipeManager manager = new RecipeManager(RegistryAccess.EMPTY);

    @BeforeAll
    static void bootstrapMinecraft() {
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void disconnect() {
        ArcRecipeIndex.disconnect();
    }

    private static ArcProgram program(String fields) {
        return ArcProgramCodec.parse(JsonParser.parseString("{" + fields + "}").getAsJsonObject(), false);
    }

    private static List<ArcCatalogPacket> packets(List<ArcProcessingRecipe> recipes) {
        var packets = new ArrayList<ArcCatalogPacket>();
        ArcCatalogPacket.split(recipes, packet -> {
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                ArcCatalogPacket.STREAM_CODEC.encode(buf, packet);
                assertTrue(buf.readableBytes() <= 256 * 1024 + 16);
                packets.add(ArcCatalogPacket.STREAM_CODEC.decode(buf));
                assertFalse(buf.isReadable());
            } finally {
                buf.release();
            }
        });
        return packets;
    }

    @Test
    void serverResultReplacesOldOrdersWithoutReplanningOrRewritingSource() {
        var source = program(STEP);
        var published = ArcRecipeIndex.publish(List.of(new ArcCatalog.Entry(ID, source)));
        assertEquals(1, published.orders().size());
        assertSame(source, published.all().getFirst().program());
        assertTrue(source.factory().isEmpty());
        var order = new ArcProgram.Order(List.of(new ArcProgram.Amount(source.input(), 12)),
                List.of(new ArcProgram.Amount(ResourceLocation.parse("minecraft:diamond"), 3)), 0L, null, Long.MAX_VALUE);
        var resolved = new Resolved(List.of(order), "");
        packets(List.of(new ArcProcessingRecipe(ID, source, resolved))).forEach(ArcRecipeIndex::receive);
        var snapshot = ArcRecipeIndex.display(manager);
        assertEquals(resolved, snapshot.all().getFirst().factory());
        assertEquals(source, snapshot.all().getFirst().program());
        assertEquals(published.all().getFirst().version(), snapshot.all().getFirst().version());
        assertEquals(12, snapshot.orders().getFirst().inputs().getFirst().amount());
        assertEquals(Long.MAX_VALUE, snapshot.orders().getFirst().extremeHighVoltage());

        String reason = "预热[2]: trials 65537 > 65536";
        packets(List.of(new ArcProcessingRecipe(ID, source, new Resolved(List.of(), reason)))).forEach(ArcRecipeIndex::receive);
        assertTrue(ArcRecipeIndex.display(manager).orders().isEmpty());
        assertEquals(reason, ArcProcessingDisplayLines.pages(manager).getFirst().factoryWarning());
        var disabled = program(STEP + ",'no_factory':true");
        packets(List.of(new ArcProcessingRecipe(ID, disabled, new Resolved(List.of(), "")))).forEach(ArcRecipeIndex::receive);
        assertTrue(ArcProcessingDisplayLines.pages(manager).getFirst().factoryWarning().isEmpty());
        packets(List.of()).forEach(ArcRecipeIndex::receive);
        assertTrue(ArcProcessingDisplayLines.pages(manager).isEmpty());
    }

    @Test
    void scriptedWarningsStayOffWorldPagesAndUnreachableProductsStillShowTheReason() {
        var script = ArcProgramCodec.parse(JsonParser.parseString("{'input_block':'sand','on_tick':'test:hook'}").getAsJsonObject(), true);
        var machine = program("'input_block':'stone','state_machine':{'initial':'start','results':{'done':'dirt'},"
                + "'states':{'start':{'transitions':[{'length_groups':[[4]],'next':'start'}]}}}");
        var hidden = new ArcProcessingRecipe(ResourceLocation.parse("test:script"), script, new Resolved(List.of(), "script"));
        var failed = new ArcProcessingRecipe(ID, machine, new Resolved(List.of(), "no route"));
        packets(List.of(hidden, failed)).forEach(ArcRecipeIndex::receive);
        assertEquals(hidden.factory(), ArcRecipeIndex.display(manager).all().getFirst().factory());
        var pages = ArcProcessingDisplayLines.pages(manager);
        assertEquals(1, pages.size());
        assertEquals("no route", pages.getFirst().factoryWarning());
        assertTrue(pages.getFirst().output().isEmpty());
    }

    @Test
    void manualOrdersAreNotDuplicatedOnTheWire() {
        var spec = "{'inputs':['2x stone'],'outputs':['dirt'],'energy':9}";
        var manual = program(STEP + ",'factory':[" + String.join(",", Collections.nCopies(100, spec)) + "]");
        var batch = packets(ArcRecipeIndex.publish(List.of(new ArcCatalog.Entry(ID, manual))).all());
        assertTrue(batch.getFirst().total() < manual.source().length() + 64);
        batch.forEach(ArcRecipeIndex::receive);
        assertEquals(manual.factory(), ArcRecipeIndex.display(manager).all().getFirst().factory().orders());
        assertEquals(100, ArcRecipeIndex.display(manager).orders().size());
    }

    @Test
    void generatedOrdersUseTheServerLimitAndCanCrossPacketBoundaries() {
        var source = program(STEP);
        var amount = new ArcProgram.Amount(source.input(), 1_000_000_000_000L);
        var order = new ArcProgram.Order(Collections.nCopies(32, amount), Collections.nCopies(8, amount), null, 0L, 17L);
        var resolved = new Resolved(Collections.nCopies(1024, order), "");
        var batch = packets(List.of(new ArcProcessingRecipe(ID, source, resolved)));
        assertTrue(batch.size() > 1);
        batch.forEach(ArcRecipeIndex::receive);
        assertEquals(resolved, ArcRecipeIndex.display(manager).all().getFirst().factory());
        assertEquals(1024, ArcRecipeIndex.display(manager).orders().size());
        var excessive = new Resolved(Collections.nCopies(1025, order), "");
        assertThrows(IllegalArgumentException.class, () -> packets(List.of(new ArcProcessingRecipe(ID, source, excessive))));
    }

    @Test
    void singleLargeSourceSpansPacketsAndPartialTransfersAreDiscarded() {
        String state = "热".repeat(50000);
        var source = program("'input_block':'stone','state_machine':{'initial':'" + state + "','states':{'" + state
                + "':{'transitions':[{'idle':true}]}}}");
        var batch = packets(List.of(new ArcProcessingRecipe(ID, source, new Resolved(List.of(), "no product"))));
        assertEquals(2, batch.size());
        ArcRecipeIndex.receive(batch.getFirst());
        assertTrue(ArcRecipeIndex.display(manager).all().isEmpty());
        ArcRecipeIndex.disconnect();
        ArcRecipeIndex.receive(batch.getLast());
        assertTrue(ArcRecipeIndex.display(manager).all().isEmpty());
        batch.forEach(ArcRecipeIndex::receive);
        assertEquals(source, ArcRecipeIndex.display(manager).all().getFirst().program());
        ArcRecipeIndex.receive(batch.getFirst());
        assertTrue(ArcRecipeIndex.display(manager).all().isEmpty());
        packets(List.of()).forEach(ArcRecipeIndex::receive);
        ArcRecipeIndex.receive(batch.getLast());
        assertTrue(ArcRecipeIndex.display(manager).all().isEmpty());
    }

    @Test
    void rejectsBrokenFramesAndInvalidAutomaticOrders() {
        assertThrows(IllegalArgumentException.class, () -> new ArcCatalogPacket(0, 2, new byte[1]));
        assertThrows(IllegalArgumentException.class, () -> new ArcCatalogPacket(1, 2, new byte[1]));
        assertThrows(IllegalArgumentException.class, () -> ArcRecipeIndex.receive(new ArcCatalogPacket(0, 2, new byte[2])));
        var source = program(STEP);
        var amount = new ArcProgram.Amount(source.input(), 1);
        var items = List.of(amount);
        for (var order : List.of(new ArcProgram.Order(items, items, -1L, null, null),
                new ArcProgram.Order(List.of(), items, null, null, null),
                new ArcProgram.Order(Collections.nCopies(33, amount), items, null, null, null),
                new ArcProgram.Order(items, Collections.nCopies(9, amount), null, null, null),
                new ArcProgram.Order(items, List.of(new ArcProgram.Amount(source.input(), 0)), null, null, null))) {
            var invalid = new ArcProcessingRecipe(ID, source, new Resolved(List.of(order), ""));
            assertThrows(IllegalArgumentException.class, () -> packets(List.of(invalid)));
        }
    }
}
