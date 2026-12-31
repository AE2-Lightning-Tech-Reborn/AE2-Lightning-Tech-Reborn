package com.moakiee.ae2lt.arc;

import com.google.gson.JsonParser;
import com.moakiee.ae2lt.arc.engine.*;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import com.moakiee.ae2lt.arc.recipe.ArcCatalog;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ArcProgramCodecTest {
    static ArcProgram parse(String fields) {
        var root = JsonParser.parseString("{'input_block':'test:a'," + fields + "}");
        return ArcProgramCodec.INSTANCE.codec().parse(JsonOps.INSTANCE, root).getOrThrow(false, message -> { throw new IllegalArgumentException(message); });
    }

    static ArcProgram machine(String transitions, String options) {
        return parse("'state_machine':{'initial':'a','states':{'a':{" + options + "'transitions':[" + transitions
                + "]}},'results':{'b':'test:b','c':'test:c'}}");
    }

    @Test
    void dataAndNetworkRoundTrip() {
        var step = parse("'output_block':'test:b','length_groups':[[8]],'ingredients':[['iron_ingot','gold_ingot'],['gold_ingot']]");
        var columns = step.transitions().findFirst().orElseThrow().columns();
        assertEquals(ArcProgram.AIR, columns.get(0).output());
        assertTrue(columns.get(columns.size() - 1).keep());
        var loop = machine("{'length_groups':[[8],[9]],'axis_hold_ticks':3,'next':'a'},"
                + "{'length_groups':[[8,8]],'next':'b'},{'idle':true,'next':null},{'fallback':true,'next':'c'}", "");
        assertEquals(3, loop.states().get("a").maxHold());
        for (var p : List.of(step, loop, parse("'state_machine':{'initial':'a','states':{'a':{'transitions':[{'length_groups':[[1]]}]}}}"))) {
            var codec = ArcProgramCodec.INSTANCE.codec();
            var json = codec.encodeStart(JsonOps.INSTANCE, p).getOrThrow(false, message -> { throw new IllegalArgumentException(message); });
            assertEquals(p, codec.parse(JsonOps.INSTANCE, json).getOrThrow(false, message -> { throw new IllegalArgumentException(message); }));
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                ArcProgramCodec.write(buf, p);
                assertEquals(p, ArcProgramCodec.read(buf));
            } finally {
                buf.release();
            }
        }
    }

    @Test
    void conflictingInputsAndMissingHooksDisableOnlyTheirOwners() {
        var good = parse("'output_block':'test:b','length_groups':[[1]]");
        var duplicate = ArcProgramCodec.parse(JsonParser.parseString(good.source().replace("test:a", "test:x")).getAsJsonObject(), false);
        var missing = ArcProgramCodec.parse(JsonParser.parseString("{'input_block':'test:y','on_tick':'test:tick'}").getAsJsonObject(), true);
        var errors = new java.util.ArrayList<String>();
        var entries = List.of(new ArcCatalog.Entry(new ResourceLocation("test:first"), duplicate),
                new ArcCatalog.Entry(new ResourceLocation("test:second"), duplicate),
                new ArcCatalog.Entry(new ResourceLocation("test:script"), missing),
                new ArcCatalog.Entry(new ResourceLocation("test:valid"), good));
        assertEquals(List.of(entries.get(entries.size() - 1)), ArcCatalog.resolve(entries, id -> true, id -> true, id -> false,
                id -> false, errors::add));
        assertTrue(errors.get(0).contains("test:first") && errors.get(0).contains("test:second"));
        assertTrue(errors.get(errors.size() - 1).contains("test:tick"));
    }

    @Test
    void factoryOrdersAreExplicitStableAndBounded() {
        var id = new ResourceLocation("test:source");
        var base = "'output_block':'test:b','length_groups':[[8]]";
        var order = "{'inputs':['3x stone'],'outputs':['dirt','diamond'],'energy':30}";
        assertTrue(parse(base).factory().isEmpty());
        assertTrue(parse(base + ",'no_factory':true").factory().isEmpty());
        var program = parse(base + ",'factory':[" + order + "," + order + "]");
        var orders = com.moakiee.ae2lt.arc.recipe.ArcFactoryOrders.compile(id, program);
        assertEquals(2, orders.size());
        assertEquals("ae2lt:arc_order/test/source/1", orders.get(orders.size() - 1).id().toString());
        assertEquals(30, orders.get(0).energy());
        for (var invalid : List.of(order.replace("3x", "0x"), order.replace("3x", "9223372036854775808x"),
                order.replace("30", "-1"), order.replace("30", "1.1"), order.replace("dirt", "air"))) {
            assertThrows(RuntimeException.class, () -> parse(base + ",'factory':[" + invalid + "]"));
        }
    }

    @Test
    void rejectsMixedFieldsBadShapesAndReferences() {
        for (var suffix : List.of("'min_axes':1", "'allow_stepped_axes':false", "'cold_gap_exempt':true",
                "'max_mse':1", "'factory':[]", "'no_factory':true,'factory':[{}]", "'ingredients':[[],[]]",
                "'ingredients':[['air'],[]]", "'ingredients':[['iron_ingot']]", "'ingredients':[['iron_ingot'],['air','air']]")) {
            assertThrows(RuntimeException.class, () -> parse("'output_block':'test:b','length_groups':[[8]]," + suffix));
        }
        for (var t : List.of("'length_groups':[[32]]", "'length_groups':[[1,4,3]]", "'length_groups':[[1]],'next':'d'",
                "'length_groups':[[1]],'axis_hold_ticks':1", "'length_groups':[[1],[2]],'axis_hold_ticks':1.1",
                "'length_groups':[[1],[2]],'axis_hold_ticks':1,'ticks':2", "'fallback':true,'priority':1",
                "'idle':true,'require_surge':false", "'idle':true,'next':''")) {
            assertThrows(RuntimeException.class, () -> machine("{" + t + "}", ""));
        }
        assertThrows(RuntimeException.class, () -> machine("{'idle':true}", "'max_hold':null,"));
    }
}
