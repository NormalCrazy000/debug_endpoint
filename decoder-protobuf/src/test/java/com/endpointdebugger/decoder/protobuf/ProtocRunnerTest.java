package com.endpointdebugger.decoder.protobuf;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.protobuf.DescriptorProtos.FileDescriptorProto;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProtocRunnerTest {

    @TempDir Path tmp;

    @Test
    void bundledProtocIsLocatedAndRuns() throws Exception {
        Path trade = Path.of(getClass().getResource("/proto/trade.proto").toURI());
        var set = new ProtocRunner(tmp).compile(trade);
        assertThat(set.getFileList()).extracting(FileDescriptorProto::getName).contains("trade.proto", "common.proto");
    }

    @Test
    void extractionIsReusedWhenSizeMatches() throws Exception {
        ProtocRunner runner = new ProtocRunner(tmp);
        Path first = runner.locate();
        long modified = Files.getLastModifiedTime(first).toMillis();
        assertThat(runner.locate()).isEqualTo(first);
        assertThat(Files.getLastModifiedTime(first).toMillis()).isEqualTo(modified);
        assertThat(first.getParent()).isEqualTo(tmp);
    }
}
