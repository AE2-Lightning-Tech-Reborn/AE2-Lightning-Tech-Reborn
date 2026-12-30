package com.moakiee.ae2lt.arc.world;

import com.google.gson.JsonParser;
import com.moakiee.ae2lt.arc.engine.ArcProgramCodec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

class ArcCallbackScopeTest {
    @Test
    void singleStepCannotJumpToSyntheticInitialState() {
        var source = JsonParser.parseString("""
                {"input_block":"minecraft:iron_block","output_block":"minecraft:gold_block",
                 "length_groups":[[8]],"on_commit":"example:hook"}
                """).getAsJsonObject();
        var program = ArcProgramCodec.parse(source, false);
        var response = JsonParser.parseString("{'next':'initial'}");
        assertThrows(IllegalArgumentException.class,
                () -> ArcCallbackScope.Decision.parse(program, "null", "formed", response));
    }
}
