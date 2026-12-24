package com.moakiee.ae2lt.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

final class LargeFactoryRecipeContractTest {
    private static final Path RECIPE_ROOT = Path.of("src/main/resources/data/ae2lt/recipe");

    @Test
    void noLargeFactoryRecipesRemain() throws Exception {
        try (var stream = Files.walk(RECIPE_ROOT)) {
            List<String> remaining = stream
                    .filter(Files::isRegularFile)
                    .map(p -> RECIPE_ROOT.relativize(p).toString().replace('\\', '/'))
                    .filter(rel -> {
                        String name = rel.substring(rel.lastIndexOf('/') + 1);
                        return name.startsWith("large_overload_") || name.startsWith("large_factory_");
                    })
                    .sorted()
                    .toList();
            assertEquals(List.of(), remaining, "Large Factory recipes should be removed");
        }
    }
}
