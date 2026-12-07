package com.endpointdebugger.core.store;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Shared read / write helper for the JSON stores. */
final class JsonFiles {

    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private JsonFiles() {}

    /**
     * Reads a JSON array. A missing file yields an empty list. A file that is not valid JSON is renamed to
     * {@code <file>.corrupt-<epochMillis>} and an empty list is returned. Other I/O failures propagate.
     */
    static <T> List<T> readList(Path file, Class<T> type) {
        if (!Files.exists(file)) {
            return new ArrayList<>();
        }
        JavaType listType = MAPPER.getTypeFactory().constructCollectionType(List.class, type);
        try {
            List<T> items = MAPPER.readValue(file.toFile(), listType);
            return items == null ? new ArrayList<>() : new ArrayList<>(items);
        } catch (JsonProcessingException e) {
            setAside(file);
            return new ArrayList<>();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Reads one JSON object. A missing file yields {@code null}. A file that is not valid JSON is set aside as in
     * {@link #readList} and {@code null} is returned. Other I/O failures propagate.
     */
    static <T> T read(Path file, Class<T> type) {
        if (!Files.exists(file)) {
            return null;
        }
        try {
            return MAPPER.readValue(file.toFile(), type);
        } catch (JsonProcessingException e) {
            setAside(file);
            return null;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void writeList(Path file, List<?> items) {
        write(file, items);
    }

    /** Writes the value to a temp file in the same directory, then atomically moves it into place. */
    static void write(Path file, Object value) {
        try {
            Path dir = file.toAbsolutePath().getParent();
            Files.createDirectories(dir);
            Path tmp = Files.createTempFile(dir, file.getFileName().toString(), ".tmp");
            try {
                MAPPER.writeValue(tmp.toFile(), value);
                try {
                    Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void setAside(Path file) {
        Path target = file.resolveSibling(file.getFileName() + ".corrupt-" + System.currentTimeMillis());
        try {
            Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
