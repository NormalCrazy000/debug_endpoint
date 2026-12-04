package com.endpointdebugger.core.model;

import java.util.ArrayList;
import java.util.List;

/** One node of a decoded message tree. Groups have a null value; leaves have no children. */
public record DecodedNode(String name, String type, String value, List<DecodedNode> children) {

    public DecodedNode {
        children = children == null ? List.of() : List.copyOf(children);
    }

    public static DecodedNode leaf(String name, String type, String value) {
        return new DecodedNode(name, type, value, List.of());
    }

    public static DecodedNode group(String name, String type, List<DecodedNode> children) {
        return new DecodedNode(name, type, null, children);
    }

    /**
     * Finds all descendants matching a dotted path. Each segment matches children by exact name;
     * children whose name starts with '[' (repeated-group entries) are descended into transparently.
     */
    public List<DecodedNode> findAll(String dottedPath) {
        List<DecodedNode> result = new ArrayList<>();
        collect(this, dottedPath.split("\\."), 0, result);
        return result;
    }

    private static void collect(DecodedNode node, String[] segments, int index, List<DecodedNode> out) {
        for (DecodedNode child : node.children) {
            if (child.name != null && child.name.startsWith("[")) {
                collect(child, segments, index, out);
            } else if (segments[index].equals(child.name)) {
                if (index == segments.length - 1) {
                    out.add(child);
                } else {
                    collect(child, segments, index + 1, out);
                }
            }
        }
    }
}
