package com.moakiee.ae2lt.client.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ProviderCompatibilityTest {
    @Test
    void compatibilityProfileUsesTheRequestedOptionalModClasspath() {
        var expected = System.getProperty("ae2lt.test.expectAppFlux");
        if (expected != null) {
            var appFluxClass = getClass().getClassLoader().getResource(
                    "com/glodblock/github/appflux/mixins/MixinPatternProviderScreen.class");
            assertEquals(Boolean.parseBoolean(expected), appFluxClass != null);
        }
    }
}
