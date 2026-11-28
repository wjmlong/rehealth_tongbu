package org.jeecg.modules.rehealth.auth;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InternalServiceAuthPropertiesTest {
    @TempDir Path directory;

    @Test
    void mountedFileWinsAndBlankUnusableFilesNeverUseInlineFallback() throws Exception {
        Path file = directory.resolve("credential");
        Files.writeString(file, "synthetic-file-value\n");
        assertTrue(verifier(file, "production").matches("synthetic-file-value"));
        assertFalse(verifier(file, "development").matches("synthetic-inline-value"));
        assertFalse(verifier(directory, "development").matches("synthetic-inline-value"));
        assertFalse(verifier(directory.resolve("missing"), "development").matches("synthetic-inline-value"));
        Files.writeString(file, " \n");
        assertFalse(verifier(file, "production").matches("synthetic-file-value"));
        assertFalse(new ServiceCredentialVerifier(new InternalServiceAuthProperties(
                "synthetic-inline-value", "", "staging")).matches("synthetic-inline-value"));
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs({org.junit.jupiter.api.condition.OS.LINUX, org.junit.jupiter.api.condition.OS.MAC})
    void unreadableMountedFileRejectsBothCredentials() throws Exception {
        Path file = Files.writeString(directory.resolve("unreadable"), "fixture-value");
        var original = Files.getPosixFilePermissions(file);
        try {
            Files.setPosixFilePermissions(file, java.util.Set.of());
            org.junit.jupiter.api.Assumptions.assumeFalse(Files.isReadable(file), "process can bypass file permissions");
            var verifier = verifier(file, "development");
            assertFalse(verifier.matches("fixture-value"));
            assertFalse(verifier.matches("synthetic-inline-value"));
        } finally {
            Files.setPosixFilePermissions(file, original);
        }
    }

    private ServiceCredentialVerifier verifier(Path file, String mode) {
        return new ServiceCredentialVerifier(new InternalServiceAuthProperties(
                "synthetic-inline-value", file.toString(), mode));
    }
}
