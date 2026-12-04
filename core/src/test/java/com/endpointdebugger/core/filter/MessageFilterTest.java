package com.endpointdebugger.core.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.endpointdebugger.core.model.CapturedMessage;
import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.DecodedNode;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class MessageFilterTest {

    static CapturedMessage ok(DecodedNode... fields) {
        return new CapturedMessage(1, Instant.EPOCH, "k", List.of(),
            new DecodeResult.Ok("T", DecodedNode.group("T", "message", List.of(fields))));
    }

    static CapturedMessage failed() {
        return new CapturedMessage(1, Instant.EPOCH, "k", List.of(), new DecodeResult.Failed("boom"));
    }

    static DecodedNode f(String name, String value) {
        return DecodedNode.leaf(name, "string", value);
    }

    static boolean matches(String expr, CapturedMessage m) throws FilterSyntaxException {
        return MessageFilter.parse(expr).test(m);
    }

    @Test void blankMatchesEverything() throws Exception {
        assertThat(matches("  ", failed())).isTrue();
    }

    @Test void equalsString() throws Exception {
        assertThat(matches("symbol = EURUSD", ok(f("symbol", "EURUSD")))).isTrue();
        assertThat(matches("symbol = EURUSD", ok(f("symbol", "GBPUSD")))).isFalse();
    }

    @Test void equalsNumericIgnoresFormatting() throws Exception {
        assertThat(matches("bid = 1.0842", ok(f("bid", "1.08420")))).isTrue();
    }

    @Test void notEquals() throws Exception {
        assertThat(matches("symbol != EURUSD", ok(f("symbol", "GBPUSD")))).isTrue();
        assertThat(matches("symbol != EURUSD", ok(f("symbol", "EURUSD")))).isFalse();
    }

    @Test void greaterAndLess() throws Exception {
        String expr = "qty > 10 AND qty < 20";
        assertThat(matches(expr, ok(f("qty", "15")))).isTrue();
        assertThat(matches(expr, ok(f("qty", "25")))).isFalse();
        assertThat(matches(expr, ok(f("qty", "abc")))).isFalse();
    }

    @Test void containsAndQuotedValue() throws Exception {
        assertThat(matches("note contains \"big order\"", ok(f("note", "a big order here")))).isTrue();
        assertThat(matches("note CONTAINS \"big order\"", ok(f("note", "small")))).isFalse();
    }

    @Test void anyRepeatedEntryMatches() throws Exception {
        CapturedMessage m = ok(DecodedNode.group("levels", "group", List.of(
            DecodedNode.group("[0]", "entry", List.of(f("price", "1.1"))),
            DecodedNode.group("[1]", "entry", List.of(f("price", "1.2"))))));
        assertThat(matches("levels.price > 1.15", m)).isTrue();
        assertThat(matches("levels.price > 1.3", m)).isFalse();
    }

    @Test void failedMessageNeverMatchesFieldFilter() throws Exception {
        assertThat(matches("symbol = EURUSD", failed())).isFalse();
    }

    @Test void incompleteExpressionThrowsSyntaxError() {
        assertThatThrownBy(() -> MessageFilter.parse("symbol ="))
            .isInstanceOf(FilterSyntaxException.class).hasMessageContaining("value");
    }

    @Test void unknownOperatorThrows() {
        assertThatThrownBy(() -> MessageFilter.parse("symbol ~ x"))
            .isInstanceOf(FilterSyntaxException.class).hasMessageContaining("operator");
    }
}
