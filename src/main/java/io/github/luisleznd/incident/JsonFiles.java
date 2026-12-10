package io.github.luisleznd.incident;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.nio.file.*;
import java.util.Map;

public final class JsonFiles {
    public static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private JsonFiles() {}

    /** Atomic replacement: an at-least-once job never appends duplicate reports or notifications. */
    public static synchronized Path write(Path directory, String filename, Map<String, Object> value) throws IOException {
        Files.createDirectories(directory);
        Path target = directory.resolve(filename);
        Path temporary = Files.createTempFile(directory, ".incident-", ".tmp");
        try {
            MAPPER.writeValue(temporary.toFile(), value);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                // Fail closed: the report store must support atomic replacement.
                throw new IOException("Report filesystem must support atomic moves", e);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
        return target;
    }

    public static String key(Map<String, Object> variables, long instanceKey) {
        String id = Policy.text(variables, "incident_id");
        if (!id.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,79}")) throw new IllegalArgumentException("Unsafe incident_id");
        return id + "--" + instanceKey;
    }
}
