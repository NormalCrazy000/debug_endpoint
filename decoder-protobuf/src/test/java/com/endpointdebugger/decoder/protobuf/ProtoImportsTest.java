package com.endpointdebugger.decoder.protobuf;

import static org.assertj.core.api.Assertions.assertThat;

import com.endpointdebugger.core.model.DecodeResult;
import com.google.protobuf.DescriptorProtos.FileDescriptorProto;
import com.google.protobuf.DescriptorProtos.FileDescriptorSet;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.DynamicMessage;
import com.google.protobuf.Timestamp;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProtoImportsTest {

    @TempDir Path tmp;

    private ProtocRunner runner;

    @BeforeEach
    void setUp() {
        runner = new ProtocRunner(tmp.resolve("bin"));
    }

    private Path write(String rel, String content) throws Exception {
        Path p = tmp.resolve("src").resolve(rel);
        Files.createDirectories(p.getParent());
        Files.writeString(p, content);
        return p;
    }

    private static final String TS_PROTO =
            """
            syntax = "proto3";
            import "google/protobuf/timestamp.proto";
            message Event { string id = 1; google.protobuf.Timestamp at = 2; }
            """;

    @Test
    void wellKnownTypeImportCompilesAndDecodes() throws Exception {
        Path proto = write("event.proto", TS_PROTO);
        Map<String, Descriptor> types = DescriptorLoader.load(proto, runner);
        Descriptor event = types.get("Event");
        byte[] bytes = DynamicMessage.newBuilder(event)
                .setField(event.findFieldByName("id"), "e1")
                .setField(
                        event.findFieldByName("at"),
                        DynamicMessage.newBuilder(Timestamp.getDescriptor())
                                .setField(Timestamp.getDescriptor().findFieldByName("seconds"), 42L)
                                .build())
                .build()
                .toByteArray();
        var result = new ProtobufDecoder(event).decode(bytes);
        assertThat(result).isInstanceOf(DecodeResult.Ok.class);
        assertThat(((DecodeResult.Ok) result).root().findAll("at.seconds").get(0).value())
                .isEqualTo("42");
    }

    @Test
    void descriptorSetWithoutWellKnownFileStillLoads() throws Exception {
        FileDescriptorSet full = runner.compile(write("event.proto", TS_PROTO));
        FileDescriptorSet.Builder stripped = FileDescriptorSet.newBuilder();
        for (FileDescriptorProto f : full.getFileList()) {
            if (!f.getName().startsWith("google/protobuf/")) {
                stripped.addFile(f);
            }
        }
        assertThat(stripped.getFileCount()).isEqualTo(1);
        Path desc = tmp.resolve("event.desc");
        Files.write(desc, stripped.build().toByteArray());
        assertThat(DescriptorLoader.load(desc, runner)).containsKey("Event");
    }

    @Test
    void importsResolveFromAncestorRoot() throws Exception {
        write("root/com/acme/common.proto", "syntax = \"proto3\";\npackage acme;\nmessage Money { int64 units = 1; }\n");
        Path trade = write(
                "root/com/acme/trade.proto",
                "syntax = \"proto3\";\npackage acme;\nimport \"com/acme/common.proto\";\n"
                        + "message Trade { Money price = 1; }\n");
        assertThat(DescriptorLoader.load(trade, runner)).containsKeys("acme.Trade", "acme.Money");
    }

    @Test
    void presenceTrackedScalarsAreSkippedWhenUnset() throws Exception {
        Path proto = write(
                "p.proto",
                """
                syntax = "proto3";
                message P {
                  string plain = 1;
                  optional int32 opt = 2;
                  oneof kind { string a = 3; int32 b = 4; }
                }
                """);
        Descriptor p = DescriptorLoader.load(proto, runner).get("P");
        var unset = (DecodeResult.Ok) new ProtobufDecoder(p).decode(new byte[0]);
        assertThat(unset.root().children().stream().map(n -> n.name()).toList()).containsExactly("plain");
        byte[] bytes = DynamicMessage.newBuilder(p)
                .setField(p.findFieldByName("b"), 9)
                .build()
                .toByteArray();
        DecodeResult.Ok ok = (DecodeResult.Ok) new ProtobufDecoder(p).decode(bytes);
        var names = ok.root().children().stream().map(n -> n.name()).toList();
        assertThat(names).containsExactly("plain", "b");
    }
}
