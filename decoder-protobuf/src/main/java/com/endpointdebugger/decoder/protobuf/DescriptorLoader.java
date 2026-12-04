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
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Loads message descriptors (keyed by full name, nested included) from .proto, .desc or .pb files. */
final class DescriptorLoader {

    private DescriptorLoader() {}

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

    /** Files in a descriptor set are in dependency order, so each file's imports are already built. */
    private static Map<String, Descriptor> build(FileDescriptorSet set) throws SchemaException {
        Map<String, FileDescriptor> files = new LinkedHashMap<>();
        Map<String, Descriptor> result = new LinkedHashMap<>();
        for (FileDescriptorProto proto : set.getFileList()) {
            FileDescriptor[] deps = new FileDescriptor[proto.getDependencyCount()];
            for (int i = 0; i < deps.length; i++) {
                deps[i] = files.get(proto.getDependency(i));
                if (deps[i] == null) {
                    throw new SchemaException(
                            "missing dependency " + proto.getDependency(i) + " for " + proto.getName());
                }
            }
            try {
                FileDescriptor fd = FileDescriptor.buildFrom(proto, deps);
                files.put(proto.getName(), fd);
                fd.getMessageTypes().forEach(m -> addWithNested(m, result));
            } catch (DescriptorValidationException e) {
                throw new SchemaException("invalid descriptor " + proto.getName() + ": " + e.getMessage(), e);
            }
        }
        return result;
    }

    private static void addWithNested(Descriptor d, Map<String, Descriptor> out) {
        out.put(d.getFullName(), d);
        d.getNestedTypes().forEach(n -> addWithNested(n, out));
    }
}
