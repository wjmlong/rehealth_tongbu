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

    private ServiceCredentialVerifier verifier(Path file, String mode) {
        return new ServiceCredentialVerifier(new InternalServiceAuthProperties(
                "synthetic-inline-value", file.toString(), mode));
    }
}
