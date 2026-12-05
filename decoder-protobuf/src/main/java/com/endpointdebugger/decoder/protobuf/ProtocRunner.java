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
import java.util.ArrayList;
import java.util.List;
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

    /** Well-known .proto files shipped inside protobuf-java; extracted so imports like timestamp.proto resolve. */
    static final List<String> WELL_KNOWN = List.of(
            "any", "api", "descriptor", "duration", "empty", "field_mask", "source_context", "struct", "timestamp",
            "type", "wrappers");
    private static final int MAX_ANCESTORS = 10;

    /** Extracts the bundled google/protobuf/*.proto files once and returns the include root. */
    Path extractIncludes() throws SchemaException {
        Path root = extractionDir.resolve("include");
        Path dir = root.resolve("google").resolve("protobuf");
        try {
            Files.createDirectories(dir);
            for (String name : WELL_KNOWN) {
                Path target = dir.resolve(name + ".proto");
                if (Files.isRegularFile(target)) {
                    continue;
                }
                byte[] bytes;
                try (InputStream in = ProtocRunner.class.getResourceAsStream("/google/protobuf/" + name + ".proto")) {
                    if (in == null) {
                        continue; // not shipped by this protobuf-java version
                    }
                    bytes = in.readAllBytes();
                }
                Path tmp = Files.createTempFile(dir, name, ".tmp");
                try {
                    Files.write(tmp, bytes);
                    try {
                        Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (AtomicMoveNotSupportedException e) {
                        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                } finally {
                    Files.deleteIfExists(tmp);
                }
            }
        } catch (IOException e) {
            throw new SchemaException("cannot extract well-known protos to " + dir + ": " + e.getMessage(), e);
        }
        return root;
    }

    public FileDescriptorSet compile(Path protoFile) throws SchemaException {
        Path abs = protoFile.toAbsolutePath();
        Path parent = abs.getParent();
        Path protoc = locate();
        Path includes = extractIncludes();
        List<Path> roots = new ArrayList<>(List.of(parent, includes));
        try {
            return run(protoc, abs, roots);
        } catch (ProtocFailure first) {
            if (!first.isImportError()) {
                throw first.asSchemaException();
            }
            // retry once with ancestor directories as extra import roots (project-root style imports)
            List<Path> retry = new ArrayList<>(roots);
            int added = 0;
            for (Path a = parent.getParent(); a != null && added < MAX_ANCESTORS; a = a.getParent(), added++) {
                retry.add(retry.size() - 1, a); // keep the include dir last
            }
            try {
                return run(protoc, abs, retry);
            } catch (ProtocFailure second) {
                throw first.asSchemaException();
            }
        }
    }

    private static final class ProtocFailure extends Exception {
        private final String file;
        private final String output;

        ProtocFailure(String file, String output) {
            super(output, null, false, false);
            this.file = file;
            this.output = output;
        }

        boolean isImportError() {
            return output.contains("File not found") || output.contains("not found or had errors");
        }

        SchemaException asSchemaException() {
            return new SchemaException("protoc failed for " + file + ": " + output);
        }
    }

    private FileDescriptorSet run(Path protoc, Path abs, List<Path> roots) throws SchemaException, ProtocFailure {
        Path out = null;
        Path log = null;
        try {
            out = Files.createTempFile("endpoint-debugger-", ".desc");
            log = Files.createTempFile("endpoint-debugger-", ".log");
            List<String> cmd = new ArrayList<>();
            cmd.add(protoc.toString());
            cmd.add("--include_imports");
            cmd.add("--descriptor_set_out=" + out);
            for (Path r : roots) {
                cmd.add("-I" + r);
            }
            cmd.add(abs.getFileName().toString());
            // stdout+stderr go to a file, so protoc can never block on a full pipe
            Process p = new ProcessBuilder(cmd)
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
                throw new ProtocFailure(abs.getFileName().toString(), msg);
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
