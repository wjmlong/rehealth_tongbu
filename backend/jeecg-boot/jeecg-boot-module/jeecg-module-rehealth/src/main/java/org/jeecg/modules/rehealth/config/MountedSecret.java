package org.jeecg.modules.rehealth.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class MountedSecret {
    private MountedSecret() {
    }

    public static String read(String file) {
        try {
            Path path = Path.of(file);
            return Files.isRegularFile(path) ? Files.readString(path).strip() : "";
        } catch (IOException | IllegalArgumentException | SecurityException exception) {
            return "";
        }
    }

    public static String resolve(String file, String inline) {
        return file == null || file.isBlank() ? (inline == null ? "" : inline) : read(file);
    }
}
