package com.moakiee.ae2lt.arc;

import com.google.gson.JsonParser;
import com.moakiee.ae2lt.arc.engine.ArcFactoryPlanner;
import com.moakiee.ae2lt.arc.engine.ArcFactoryPlanner.Limits;
import com.moakiee.ae2lt.arc.engine.ArcProgram;
import com.moakiee.ae2lt.arc.engine.ArcProgram.Amount;
import com.moakiee.ae2lt.arc.engine.ArcProgram.Order;
import com.moakiee.ae2lt.arc.engine.ArcProgramCodec;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static com.moakiee.ae2lt.arc.ArcProgramCodecTest.machine;
import static com.moakiee.ae2lt.arc.ArcProgramCodecTest.parse;
import static org.junit.jupiter.api.Assertions.*;

class ArcFactoryPlannerTest {
    private static final String STEP = "'output_block':'test:b','length_groups':[[8]]";

    private static List<Order> derive(ArcProgram program) {
        return ArcFactoryPlanner.derive(program, Limits.DEFAULT, UnaryOperator.identity());
    }

    private static Map<String, Long> items(List<Amount> amounts) {
        return amounts.stream().collect(Collectors.toMap(amount -> amount.item().toString(), Amount::count));
    }

    private static ArcProgram stages(String states) {
        return parse("'state_machine':{'initial':'start','states':{" + states
                + "},'results':{'done':'test:result','other':'test:other'}}");
    }

    @Test
    void cutsOnlyBackEdgesAndReusesEarlierOutputs() {
        var program = stages("""
                'start':{'transitions':[{'length_groups':[[8]],'ticks':999999999,
                    'ingredients':[['iron_ingot','diamond'],['gold_ingot','diamond']],'next':'warm'}]},
                'warm':{'transitions':[
                    {'length_groups':[[6,6]],'ingredients':[['coal'],['charcoal']],'next':'warm'},
                    {'length_groups':[[7,7]],'next':'extra'},
                    {'length_groups':[[8,8]],'ingredients':[['gold_ingot','diamond'],['flint','diamond']],'next':'done'}]},
                'extra':{'transitions':[
                    {'length_groups':[[7,7]],'next':'warm'},
                    {'length_groups':[[9,9]],'ingredients':[['gold_ingot','copper_ingot'],[]],'next':'done'}]}
                """);
        var orders = derive(program);
        assertEquals(2, orders.size());
        assertEquals(Map.of("test:a", 1L, "minecraft:iron_ingot", 1L, "minecraft:diamond", 1L), items(orders.get(0).inputs()));
        assertEquals(Map.of("test:result", 1L, "minecraft:flint", 1L, "minecraft:diamond", 1L), items(orders.get(0).outputs()));
        assertEquals(Map.of("test:a", 1L, "minecraft:iron_ingot", 1L, "minecraft:diamond", 1L,
                "minecraft:copper_ingot", 1L), items(orders.get(orders.size() - 1).inputs()));
        assertEquals(Map.of("test:result", 1L, "minecraft:diamond", 1L), items(orders.get(orders.size() - 1).outputs()));
    }

    @Test
    void noBorrowingFromSameStepOrFutureAndNoDuplicateColumns() {
        var program = parse("'output_block':'test:b','length_groups':[{'length':[8],"
                + "'ingredients':[['iron_ingot','gold_ingot'],['gold_ingot']]}],"
                + "'ingredients':[['iron_ingot','test:a'],['test:b']]");
        var order = derive(program).get(0);
        assertEquals(Map.of("test:a", 2L, "minecraft:iron_ingot", 2L, "minecraft:gold_ingot", 1L), items(order.inputs()));
        assertEquals(Map.of("test:b", 2L, "minecraft:gold_ingot", 1L), items(order.outputs()));
    }

    @Test
    void equivalentDiamondsMergeButDifferentMaterialPathsSurvive() {
        var program = stages("""
                'start':{'transitions':[{'length_groups':[[6,6]],'next':'left'},{'length_groups':[[7,7]],'next':'right'}]},
                'left':{'transitions':[{'length_groups':[[8]],'next':'join'}]},
                'right':{'transitions':[{'length_groups':[[8]],'next':'join'}]},
                'join':{'transitions':[{'length_groups':[[8]],'next':'done'}]}
                """);
        assertEquals(1, ArcFactoryPlanner.derive(program, new Limits(1, 1, 5, 65536), UnaryOperator.identity()).size());
        var separate = stages("""
                'start':{'transitions':[{'length_groups':[[6,6]],'next':'join'},
                    {'length_groups':[[7,7]],'ingredients':[['gold_ingot'],[]],'next':'join'}]},
                'join':{'transitions':[{'length_groups':[[8]],'next':'done'}]}
                """);
        assertEquals(2, derive(separate).size());
        assertThrows(IllegalArgumentException.class, () -> ArcFactoryPlanner.derive(separate,
                new Limits(32, 1, 16384, 65536), UnaryOperator.identity()));
    }

    @Test
    void worldWinnerIncludesPrecisionPrioritySurgeAndMaterialCompetition() {
        var masked = machine("{'length_groups':[[6,12]],'match':'contains','priority':2,'next':'b'},"
                + "{'length_groups':[[8,8]],'next':'c'}", "");
        assertEquals(1, derive(masked).size());
        var precision = machine("{'length_groups':[[6,12]],'match':'contains','priority':2,'next':'b'},"
                + "{'length_groups':[[8,9,10]],'min_mse':1,'max_mse':1,'next':'c'}", "");
        assertEquals(2, derive(precision).size());
        var impossible = machine("{'length_groups':[[6,12]],'next':'b'},"
                + "{'length_groups':[[8,9,10]],'min_mse':0.3,'max_mse':0.5,'next':'c'}", "");
        assertEquals(1, derive(impossible).size());
        var material = machine("{'length_groups':[[8]],'ingredients':[['gold_ingot'],[]],'next':'b'},"
                + "{'length_groups':[[8]],'next':'c'}", "");
        assertEquals(2, derive(material).size());
        var surge = machine("{'length_groups':[[8]],'require_surge':true,'next':'b'},"
                + "{'length_groups':[[8]],'next':'c'}", "");
        assertEquals(2, derive(surge).size());
    }

    @Test
    void containsCanEscapeAnExactRivalOrInvalidateItsMinimumError() {
        var exact = machine("{'length_groups':[[8]],'priority':1,'next':'b'},"
                + "{'length_groups':[[8]],'match':'contains','next':'c'}", "");
        assertEquals(2, derive(exact).size());
        var minimum = machine("{'length_groups':[[6,8,10]],'match':'contains','min_mse':1,'next':'b'},"
                + "{'length_groups':[[6,6]],'match':'contains','next':'c'}", "");
        assertEquals(2, derive(minimum).size());
    }

    @Test
    void heldAxisCanBeatSimultaneousCompetitorButCannotProvideMaterials() {
        var simultaneous = "{'length_groups':[[8,8],[12,12]],'next':'b'},";
        var held = machine(simultaneous + "{'length_groups':[[8,8],[12,12]],'axis_hold_ticks':2,'next':'c'}", "");
        assertEquals(2, derive(held).size());
        var blocked = machine(simultaneous + "{'axis_hold_ticks':2,'length_groups':["
                + "{'length':[8,8],'ingredients':[['gold_ingot'],[]]},"
                + "{'length':[12,12],'ingredients':[['iron_ingot'],[]]}],'next':'c'}", "");
        assertEquals(1, derive(blocked).size());
    }

    @Test
    void groupAndOuterMaterialsMayUseDifferentArcs() {
        var program = machine("""
                {'length_groups':[{'length':[6,6],'ingredients':[['diamond'],[]]},[9,9]],'next':'b'},
                {'length_groups':[[6,6],[9,9]],'ingredients':[['diamond'],[]],'next':'c'}
                """, "");
        assertEquals(2, derive(program).size());
        var noSpace = machine("{'length_groups':[[1,1]],'ingredients':[['iron_ingot'],[]],'next':'b'},"
                + "{'length_groups':[[4]],'next':'c'}", "");
        assertEquals(Map.of("test:c", 1L), items(derive(noSpace).get(0).outputs()));
    }

    @Test
    void distinguishesIdleTimeoutFallbackNullAndLoops() {
        var program = stages("""
                'start':{'transitions':[{'length_groups':[[6,6]],'next':'warm'},{'length_groups':[[7,7]],'next':null}]},
                'warm':{'max_hold':1000000000,'timeout':'other','transitions':[{'length_groups':[[8]],'next':'done'}]}
                """);
        assertEquals(2, derive(program).size());
        var idle = stages("""
                'start':{'transitions':[{'length_groups':[[6]],'next':'warm'}]},
                'warm':{'timeout':'other','transitions':[{'idle':true,'ticks':1000000,'next':'done'},
                    {'fallback':true,'ticks':3,'next':'done'}]}
                """);
        assertEquals(1, derive(idle).size());
        var covered = machine("{'length_groups':[[1]],'match':'contains','next':'b'},{'fallback':true,'next':'c'}", "");
        assertEquals(1, derive(covered).size());
        assertThrows(IllegalArgumentException.class, () -> derive(machine("{'length_groups':[[8]],'next':'a'}", "")));
        assertThrows(IllegalArgumentException.class, () -> derive(machine("{'length_groups':[[8]],'next':null}", "")));
    }

    @Test
    void budgetIsPerSourceAndDoesNotPublishPrefixes() {
        var small = machine("{'length_groups':[[6,6]],'next':'b'},{'length_groups':[[7,7]],'next':'c'}", "");
        assertEquals(2, ArcFactoryPlanner.derive(small, new Limits(2, 1, 2, 65536), UnaryOperator.identity()).size());
        assertThrows(IllegalArgumentException.class, () -> ArcFactoryPlanner.derive(small,
                new Limits(2, 1, 1, 65536), UnaryOperator.identity()));
        assertThrows(IllegalArgumentException.class, () -> ArcFactoryPlanner.derive(small,
                new Limits(2, 1, 2, 1), UnaryOperator.identity()));
        assertEquals(2, derive(small).size());
        assertEquals(32, derive(variants(32)).size());
        var over = assertThrows(IllegalArgumentException.class, () -> derive(variants(33)));
        assertTrue(over.getMessage().contains("33 > 32"));
    }

    private static ArcProgram variants(int count) {
        return machine(IntStream.range(0, count).mapToObj(index -> "{'length_groups':[[8]],'ingredients':[['test:in_"
                + index + "'],[]],'next':'b'}").collect(Collectors.joining(",")), "");
    }

    @Test
    void idleNeedsAStartedWorkpieceAndRepeatedMaterialsUseCounts() {
        assertThrows(IllegalArgumentException.class, () -> derive(machine("{'idle':true,'next':'b'}", "")));
        var idle = machine("{'length_groups':[[8]],'ticks':2,'next':null},{'idle':true,'next':'c'}", "");
        assertEquals(1, derive(idle).size());
        var bulk = String.join(",", java.util.Collections.nCopies(90, "'gold_ingot'"));
        var program = parse("'output_block':'test:b','length_groups':[[31],[31],[31]],'ingredients':[[" + bulk + "],[]]");
        var order = derive(program).get(0);
        assertEquals(90L, items(order.inputs()).get("minecraft:gold_ingot"));
    }

    @Test
    void oneUnrepresentableRouteDisablesWholeSource() {
        var extras = IntStream.range(0, 8).mapToObj(index -> "'test:extra_" + index + "'").collect(Collectors.joining(","));
        var program = machine("{'length_groups':[[6,6]],'next':'b'},"
                + "{'length_groups':[[12]],'ingredients':[[" + extras + "],[" + extras + "]],'next':'c'}", "");
        var error = assertThrows(IllegalArgumentException.class, () -> derive(program));
        assertTrue(error.getMessage().contains("9 > 8"));
    }

    @Test
    void trialBudgetAllowsTheLastStepButNotAnother() {
        var program = parse(STEP);
        int minimum = 1;
        while (minimum < 100) {
            try {
                ArcFactoryPlanner.derive(program, new Limits(1, 1, 1, minimum), UnaryOperator.identity());
                break;
            } catch (IllegalArgumentException exhausted) {
                assertTrue(exhausted.getMessage().contains("trial steps " + (minimum + 1) + " > " + minimum));
                minimum++;
            }
        }
        assertTrue(minimum > 1 && minimum < 100);
        var doubleRoute = machine("{'length_groups':[[8]],'next':'b'},{'length_groups':[[6,6]],'next':'c'}", "");
        var singleLimit = new Limits(2, 2, 2, minimum);
        assertThrows(IllegalArgumentException.class, () -> ArcFactoryPlanner.derive(doubleRoute, singleLimit, UnaryOperator.identity()));
    }

    @Test
    void explicitOrdersAndDisableBypassSearchEvenForScripts() {
        assertTrue(derive(parse(STEP + ",'no_factory':true")).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> derive(parse(STEP + ",'on_tick':'test:hook'")));
        var scripted = ArcProgramCodec.parse(JsonParser.parseString("""
                {'input_block':'test:core','on_commit':'test:generate','factory':[
                {'inputs':['test:core'],'outputs':['test:other'],'energy':500}]}
                """).getAsJsonObject(), true);
        assertEquals(scripted.factory(), ArcFactoryPlanner.derive(scripted, new Limits(0, 0, 0, 0), UnaryOperator.identity()));
        assertEquals(500L, derive(scripted).get(0).energy());
    }
}
