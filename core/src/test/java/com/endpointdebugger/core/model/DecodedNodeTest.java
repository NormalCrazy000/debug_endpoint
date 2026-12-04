package com.endpointdebugger.core.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class DecodedNodeTest {

    DecodedNode root = DecodedNode.group("MarketData", "message", List.of(
        DecodedNode.leaf("symbol", "char[6]", "EURUSD"),
        DecodedNode.group("levels", "group", List.of(
            DecodedNode.group("[0]", "entry", List.of(DecodedNode.leaf("price", "double", "1.1"))),
            DecodedNode.group("[1]", "entry", List.of(DecodedNode.leaf("price", "double", "1.2")))))));

    @Test void findsDirectChild() {
        assertThat(root.findAll("symbol")).extracting(DecodedNode::value).containsExactly("EURUSD");
    }

    @Test void indexNodesAreTransparent() {
        assertThat(root.findAll("levels.price")).extracting(DecodedNode::value).containsExactly("1.1", "1.2");
    }

    @Test void unknownPathIsEmpty() {
        assertThat(root.findAll("nope.x")).isEmpty();
    }

    @Test void rawMessagePayloadIsLastFrame() {
        assertThat(new RawMessage(1, Instant.EPOCH, "t", List.of("t".getBytes(), new byte[]{9}), null).payload())
            .containsExactly(9);
    }

    @Test void malformedRawMessageHasNoPayload() {
        assertThat(new RawMessage(1, Instant.EPOCH, "t", List.of(new byte[]{1}), "expected 2 frames, got 1").payload())
            .isNull();
    }
}
