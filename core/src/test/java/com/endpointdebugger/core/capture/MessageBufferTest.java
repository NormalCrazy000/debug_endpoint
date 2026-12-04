package com.endpointdebugger.core.capture;

import static org.assertj.core.api.Assertions.assertThat;

import com.endpointdebugger.core.model.CapturedMessage;
import com.endpointdebugger.core.model.DecodeResult;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class MessageBufferTest {

    static CapturedMessage msg(long seq) {
        return new CapturedMessage(seq, Instant.EPOCH, "k", List.of(), new DecodeResult.Failed("x"));
    }

    @Test
    void evictsOldestWhenFull() {
        MessageBuffer b = new MessageBuffer(3);
        for (long i = 1; i <= 5; i++) {
            b.add(msg(i));
        }
        assertThat(b.snapshot()).extracting(CapturedMessage::seq).containsExactly(3L, 4L, 5L);
        assertThat(b.size()).isEqualTo(3);
    }

    @Test
    void clearEmpties() {
        MessageBuffer b = new MessageBuffer(3);
        b.add(msg(1));
        b.clear();
        assertThat(b.size()).isZero();
        assertThat(b.snapshot()).isEmpty();
    }
}
