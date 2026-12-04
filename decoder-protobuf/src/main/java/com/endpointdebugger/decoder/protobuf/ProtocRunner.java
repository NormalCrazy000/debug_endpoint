package com.endpointdebugger.decoder.protobuf;

import com.endpointdebugger.core.decode.SchemaException;
import com.endpointdebugger.core.store.AppPaths;
import com.google.protobuf.DescriptorProtos.FileDescriptorSet;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.TimeUnit;

/** Compiles .proto files to a FileDescriptorSet with protoc (env var, system property, or bundled binary). */
public class ProtocRunner {

    static final String ENV_VAR = "ENDPOINT_DEBUGGER_PROTOC";
    static final String PROPERTY = "endpointdebugger.protoc";
    static final String RESOURCE = "/protoc/protoc";
    static final String BUNDLED_NAME = "protoc-4.36.2";
    private static final long TIMEOUT_SECONDS = 30;

    private final Path extractionDir;

    /** Uses {@code ~/.endpoint-debugger/bin} for the extracted bundled binary. */
    public ProtocRunner() {
        this(AppPaths.defaultDir().resolve("bin"));
    }

    public ProtocRunner(Path extractionDir) {
        this.extractionDir = extractionDir;
    }

    public Path locate() throws SchemaException {
        String env = System.getenv(ENV_VAR);
        if (env != null && !env.isBlank()) {
            return Path.of(env);
        }
        String prop = System.getProperty(PROPERTY);
        if (prop != null && !prop.isBlank()) {
            return Path.of(prop);
        }
        return extractBundled();
    }

    private Path extractBundled() throws SchemaException {
        byte[] bytes;
        try (InputStream in = ProtocRunner.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new SchemaException("bundled protoc not found on classpath; set " + ENV_VAR);
            }
            bytes = in.readAllBytes();
        } catch (IOException e) {
            throw new SchemaException("cannot read bundled protoc: " + e.getMessage(), e);
        }
        Path target = extractionDir.resolve(BUNDLED_NAME);
        try {
            if (Files.isRegularFile(target) && Files.size(target) == bytes.length && Files.isExecutable(target)) {
                return target;
            }
            Files.createDirectories(extractionDir);
            // write to a temp file, then atomically move, so concurrent extractors never see a partial binary
            Path tmp = Files.createTempFile(extractionDir, BUNDLED_NAME, ".tmp");
            try {
                Files.write(tmp, bytes);
                if (!tmp.toFile().setExecutable(true, false)) {
                    throw new IOException("cannot mark " + tmp + " executable");
                }
                try {
                    Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
            return target;
        } catch (IOException e) {
            throw new SchemaException("cannot extract bundled protoc to " + target + ": " + e.getMessage(), e);
        }
    }

    public FileDescriptorSet compile(Path protoFile) throws SchemaException {
        Path abs = protoFile.toAbsolutePath();
        Path protoc = locate();
        Path out = null;
        Path log = null;
        try {
            out = Files.createTempFile("endpoint-debugger-", ".desc");
            log = Files.createTempFile("endpoint-debugger-", ".log");
            // stdout+stderr go to a file, so protoc can never block on a full pipe
            Process p = new ProcessBuilder(
                            protoc.toString(),
                            "--include_imports",
                            "--descriptor_set_out=" + out,
                            "-I" + abs.getParent(),
                            abs.getFileName().toString())
                    .redirectErrorStream(true)
                    .redirectOutput(log.toFile())
                    .start();
            if (!p.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                throw new SchemaException(
                        "protoc timed out after " + TIMEOUT_SECONDS + " s compiling " + abs.getFileName());
            }
            if (p.exitValue() != 0) {
                String msg = Files.readString(log, StandardCharsets.UTF_8).strip();
                throw new SchemaException("protoc failed for " + abs.getFileName() + ": " + msg);
            }
            return FileDescriptorSet.parseFrom(Files.readAllBytes(out));
        } catch (IOException e) {
            throw new SchemaException("cannot run protoc (" + protoc + "): " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SchemaException("interrupted while running protoc", e);
        } finally {
            deleteQuietly(out);
            deleteQuietly(log);
        }
    }

    private static void deleteQuietly(Path p) {
        if (p != null) {
            try {
                Files.deleteIfExists(p);
            } catch (IOException ignored) {
                // best effort
            }
        }
    }
}
