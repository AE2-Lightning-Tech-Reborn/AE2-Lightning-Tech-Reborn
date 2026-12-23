package com.moakiee.ae2lt.compat;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.apache.maven.artifact.versioning.VersionRange;
import org.junit.jupiter.api.Test;

class Forge120DependencyFloorTest {
    @Test
    void productionUsesCurrentForgeReleaseAndRejectsIncompatibleOlderBetas() throws Exception {
        var properties = properties();
        var currentVersion = properties.getProperty("thunderbolt_version");
        assertNotNull(currentVersion);
        assertFalse(currentVersion.isBlank());
        assertEquals("thunderbolt-reborn-forge-1.20.1", properties.getProperty("thunderbolt_artifact_id"));
        var range = VersionRange.createFromVersionSpec(properties.getProperty("thunderbolt_version_range"));
        assertTrue(range.containsVersion(new DefaultArtifactVersion(currentVersion)));
        assertTrue(range.getRestrictions().stream().allMatch(r -> r.getUpperBound() != null),
                "thunderbolt_version_range should declare an upper bound");
        assertFalse(range.containsVersion(new DefaultArtifactVersion("2.0.3")));
        assertFalse(range.containsVersion(new DefaultArtifactVersion("2.0.4-beta")));
        assertFalse(range.containsVersion(new DefaultArtifactVersion("2.0.4")));
        assertFalse(range.containsVersion(new DefaultArtifactVersion("2.0.5-beta")));
        assertFalse(range.containsVersion(new DefaultArtifactVersion("2.0.3-beta2")));
        assertFalse(range.containsVersion(new DefaultArtifactVersion("2.0.3-beta3")));
        assertFalse(range.containsVersion(new DefaultArtifactVersion("2.0.3-beta4")));
        assertFalse(range.containsVersion(new DefaultArtifactVersion("2.0.3-beta")));
        assertFalse(range.containsVersion(new DefaultArtifactVersion("2.0.3-beta1")));
        assertFalse(range.containsVersion(new DefaultArtifactVersion("2.0.5")));
    }

    @Test
    void forgeFloorMatchesRuntimeWithAdvancedAeLivingBreatheEvent() throws Exception {
        var properties = properties();
        var forgeVersion = new DefaultArtifactVersion(properties.getProperty("forge_version"));
        var minForge = new DefaultArtifactVersion("47.1.47");
        assertTrue(forgeVersion.compareTo(minForge) >= 0,
                "forge_version must be at least 47.1.47");
        var range = VersionRange.createFromVersionSpec(properties.getProperty("forge_version_range"));
        assertTrue(range.containsVersion(forgeVersion));
        assertFalse(range.containsVersion(new DefaultArtifactVersion("47.1.0")));
    }

    private static Properties properties() throws Exception {
        var properties = new Properties();
        try (var reader = Files.newBufferedReader(Path.of("gradle.properties"))) {
            properties.load(reader);
        }
        return properties;
    }
}
