package com.example.itextevent;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/**
 * Resolves settings without hard-coding paths.
 * Priority: environment variable > JVM system property > ./poc.properties.
 *
 *   ITEXT_LICENSE_FILE / -Ditext.license.file / itext.license.file : trial license JSON
 *   POC_OUTPUT_DIR     / -Dpoc.output.dir     / poc.output.dir     : output directory (default ./out)
 */
final class PocConfig {
    private final Properties fileProps = new Properties();

    PocConfig() {
        Path p = Paths.get("poc.properties");
        if (Files.isRegularFile(p)) {
            try (InputStream in = Files.newInputStream(p)) {
                fileProps.load(in);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read poc.properties", e);
            }
        }
    }

    String get(String envName, String propName, String def) {
        String v = System.getenv(envName);
        if (v == null || v.isBlank()) {
            v = System.getProperty(propName);
        }
        if (v == null || v.isBlank()) {
            v = fileProps.getProperty(propName);
        }
        return (v == null || v.isBlank()) ? def : v.trim();
    }

    String licenseFile() {
        return get("ITEXT_LICENSE_FILE", "itext.license.file", null);
    }

    Path outputDir() {
        return Paths.get(get("POC_OUTPUT_DIR", "poc.output.dir", "out"));
    }
}
