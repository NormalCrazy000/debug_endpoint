package com.endpointdebugger.decoder.protobuf;

import com.endpointdebugger.core.decode.SchemaException;
import com.google.protobuf.DescriptorProtos.FileDescriptorProto;
import com.google.protobuf.DescriptorProtos.FileDescriptorSet;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.DescriptorValidationException;
import com.google.protobuf.Descriptors.FileDescriptor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Loads message descriptors (keyed by full name, nested included) from .proto, .desc or .pb files. */
public final class DescriptorLoader {

    /** Built-in descriptors, used when a descriptor set omits google/protobuf/* dependencies. */
    private static final Map<String, FileDescriptor> WELL_KNOWN = Map.of(
            "google/protobuf/timestamp.proto", com.google.protobuf.TimestampProto.getDescriptor(),
            "google/protobuf/duration.proto", com.google.protobuf.DurationProto.getDescriptor(),
            "google/protobuf/any.proto", com.google.protobuf.AnyProto.getDescriptor(),
            "google/protobuf/empty.proto", com.google.protobuf.EmptyProto.getDescriptor(),
            "google/protobuf/struct.proto", com.google.protobuf.StructProto.getDescriptor(),
            "google/protobuf/wrappers.proto", com.google.protobuf.WrappersProto.getDescriptor(),
            "google/protobuf/field_mask.proto", com.google.protobuf.FieldMaskProto.getDescriptor());

    private DescriptorLoader() {}

    /** Loads descriptors using the bundled protoc. */
    public static Map<String, Descriptor> load(Path schema) throws SchemaException {
        return load(schema, new ProtocRunner());
    }

    static Map<String, Descriptor> load(Path schema, ProtocRunner runner) throws SchemaException {
        String name = schema.getFileName().toString().toLowerCase(Locale.ROOT);
        FileDescriptorSet set;
        if (name.endsWith(".desc") || name.endsWith(".pb")) {
            try {
                set = FileDescriptorSet.parseFrom(Files.readAllBytes(schema));
            } catch (IOException e) {
                throw new SchemaException("cannot read descriptor set " + schema + ": " + e.getMessage(), e);
            }
        } else {
            set = runner.compile(schema);
        }
        return build(set);
    }

    /** Builds files recursively from their imports, so any order and diamond imports work. */
    private static Map<String, Descriptor> build(FileDescriptorSet set) throws SchemaException {
        Map<String, FileDescriptorProto> protos = new HashMap<>();
        for (FileDescriptorProto proto : set.getFileList()) {
            protos.put(proto.getName(), proto);
        }
        Map<String, FileDescriptor> built = new LinkedHashMap<>();
        Set<String> inProgress = new HashSet<>();
        for (FileDescriptorProto proto : set.getFileList()) {
            buildFile(proto.getName(), protos, built, inProgress);
        }
        Map<String, Descriptor> result = new LinkedHashMap<>();
        for (FileDescriptor fd : built.values()) {
            fd.getMessageTypes().forEach(m -> addWithNested(m, result));
        }
        return result;
    }

    private static FileDescriptor buildFile(
            String name,
            Map<String, FileDescriptorProto> protos,
            Map<String, FileDescriptor> built,
            Set<String> inProgress)
            throws SchemaException {
        FileDescriptor done = built.get(name);
        if (done != null) {
            return done;
        }
        FileDescriptorProto proto = protos.get(name);
        if (proto == null) {
            FileDescriptor wellKnown = WELL_KNOWN.get(name);
            if (wellKnown != null) {
                built.put(name, wellKnown);
                return wellKnown;
            }
            throw new SchemaException("missing dependency " + name);
        }
        if (!inProgress.add(name)) {
            throw new SchemaException("circular import involving " + name);
        }
        FileDescriptor[] deps = new FileDescriptor[proto.getDependencyCount()];
        for (int i = 0; i < deps.length; i++) {
            deps[i] = buildFile(proto.getDependency(i), protos, built, inProgress);
        }
        try {
            FileDescriptor fd = FileDescriptor.buildFrom(proto, deps);
            built.put(name, fd);
            inProgress.remove(name);
            return fd;
        } catch (DescriptorValidationException e) {
            throw new SchemaException("invalid descriptor " + name + ": " + e.getMessage(), e);
        }
    }

    private static void addWithNested(Descriptor d, Map<String, Descriptor> out) {
        out.put(d.getFullName(), d);
        d.getNestedTypes().forEach(n -> addWithNested(n, out));
    }
}
