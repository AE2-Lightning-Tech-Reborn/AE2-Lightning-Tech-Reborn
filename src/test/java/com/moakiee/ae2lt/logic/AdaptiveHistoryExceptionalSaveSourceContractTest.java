package com.moakiee.ae2lt.logic;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class AdaptiveHistoryExceptionalSaveSourceContractTest {
    @Test
    void bothAdaptiveDispatchPathsSaveHistoryInFinally() throws Exception {
        var source = Files.readString(
                Path.of("src/main/java/com/moakiee/ae2lt/logic/provider/OverloadedPatternProviderLogic.java"),
                StandardCharsets.UTF_8);

        assertFinallyCalls(source, "private ProviderTarget.BatchDispatchResult dispatchNormalBatchRamp(",
                "recordAdaptiveBatchStateDirty(target);");
        assertFinallyCalls(source, "private ProviderTarget.BatchStepResult dispatchWirelessBatchStep(",
                "recordAdaptiveBatchStateDirty(target);");
        assertFinallyCalls(source, "private long pushNormalBatch(", "flushPendingAdaptiveBatchSave();");
        assertFinallyCalls(source, "private long pushWirelessBatch(", "flushPendingAdaptiveBatchSave();");
    }

    private static void assertFinallyCalls(String source, String method, String call) {
        int start = source.indexOf(method);
        assertTrue(start >= 0, method);
        int end = source.indexOf("\n    }", start);
        var body = source.substring(start, end);
        int attempt = body.indexOf("try {");
        int cleanup = body.indexOf("finally {", attempt);
        assertTrue(attempt >= 0 && cleanup > attempt, method);
        assertTrue(body.indexOf(call, cleanup) > cleanup, method + " must run " + call);
    }
}
