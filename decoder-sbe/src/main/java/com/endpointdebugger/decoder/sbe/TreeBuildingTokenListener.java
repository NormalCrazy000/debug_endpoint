package com.endpointdebugger.decoder.sbe;

import com.endpointdebugger.core.model.DecodedNode;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HexFormat;
import java.util.List;
import org.agrona.DirectBuffer;
import uk.co.real_logic.sbe.PrimitiveType;
import uk.co.real_logic.sbe.ir.Encoding;
import uk.co.real_logic.sbe.ir.Signal;
import uk.co.real_logic.sbe.ir.Token;
import uk.co.real_logic.sbe.otf.TokenListener;
import uk.co.real_logic.sbe.otf.Types;

/** Builds a {@link DecodedNode} tree from OTF token callbacks. One instance per decoded message. */
final class TreeBuildingTokenListener implements TokenListener {

    private static final class Frame {
        final String name;
        final String type;
        final List<DecodedNode> children = new ArrayList<>();

        Frame(String name, String type) {
            this.name = name;
            this.type = type;
        }

        DecodedNode build() {
            return DecodedNode.group(name, type, children);
        }
    }

    private final Deque<Frame> stack = new ArrayDeque<>();
    private DecodedNode root;

    DecodedNode root() {
        return root;
    }

    private void add(DecodedNode node) {
        stack.peek().children.add(node);
    }

    private void closeFrame() {
        DecodedNode node = stack.pop().build();
        if (stack.isEmpty()) {
            root = node;
        } else {
            add(node);
        }
    }

    @Override
    public void onBeginMessage(Token token) {
        stack.push(new Frame(token.name(), "message"));
    }

    @Override
    public void onEndMessage(Token token) {
        closeFrame();
    }

    @Override
    public void onEncoding(Token fieldToken, DirectBuffer buffer, int index, Token typeToken, int actingVersion) {
        Encoding encoding = typeToken.encoding();
        PrimitiveType type = encoding.primitiveType();
        int arrayLength = typeToken.arrayLength();
        String typeName = arrayLength > 1 ? type.primitiveName() + "[" + arrayLength + "]" : type.primitiveName();
        add(DecodedNode.leaf(fieldToken.name(), typeName, encodingValue(buffer, index, encoding, arrayLength)));
    }

    private static String encodingValue(DirectBuffer buffer, int index, Encoding encoding, int arrayLength) {
        PrimitiveType type = encoding.primitiveType();
        if (encoding.presence() == Encoding.Presence.CONSTANT) {
            return encoding.constValue().toString();
        }
        if (arrayLength > 1 && type == PrimitiveType.CHAR) {
            byte[] bytes = new byte[arrayLength];
            buffer.getBytes(index, bytes);
            int end = bytes.length;
            while (end > 0 && bytes[end - 1] == 0) {
                end--;
            }
            return new String(bytes, 0, end, charset(encoding.characterEncoding()));
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.max(arrayLength, 1); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            Types.appendAsString(sb, buffer, index + i * type.size(), encoding);
        }
        return arrayLength > 1 ? "[" + sb + "]" : sb.toString();
    }

    @Override
    public void onEnum(
            Token fieldToken,
            DirectBuffer buffer,
            int index,
            List<Token> tokens,
            int beginIndex,
            int endIndex,
            int actingVersion) {
        Encoding encoding = tokens.get(beginIndex).encoding();
        long raw = Types.getLong(buffer, index, encoding);
        String value = null;
        for (int i = beginIndex + 1; i < endIndex; i++) {
            Token valid = tokens.get(i);
            if (valid.signal() == Signal.VALID_VALUE && valid.encoding().constValue().longValue() == raw) {
                value = valid.name();
                break;
            }
        }
        add(DecodedNode.leaf(fieldToken.name(), "enum", value != null ? value : "UNKNOWN(" + raw + ")"));
    }

    @Override
    public void onBitSet(
            Token fieldToken,
            DirectBuffer buffer,
            int index,
            List<Token> tokens,
            int beginIndex,
            int endIndex,
            int actingVersion) {
        Encoding encoding = tokens.get(beginIndex).encoding();
        long raw = Types.getLong(buffer, index, encoding);
        List<String> set = new ArrayList<>();
        for (int i = beginIndex + 1; i < endIndex; i++) {
            Token choice = tokens.get(i);
            if (choice.signal() == Signal.CHOICE) {
                long bit = choice.encoding().constValue().longValue();
                if ((raw & (1L << bit)) != 0) {
                    set.add(choice.name());
                }
            }
        }
        add(DecodedNode.leaf(fieldToken.name(), "set", String.join(", ", set)));
    }

    @Override
    public void onBeginComposite(Token fieldToken, List<Token> tokens, int fromIndex, int toIndex) {
        stack.push(new Frame(fieldToken.name(), "composite"));
    }

    @Override
    public void onEndComposite(Token fieldToken, List<Token> tokens, int fromIndex, int toIndex) {
        closeFrame();
    }

    @Override
    public void onGroupHeader(Token token, int numInGroup) {
        if (numInGroup == 0) {
            add(new Frame(token.name(), "group").build());
        } else {
            stack.push(new Frame(token.name(), "group"));
        }
    }

    @Override
    public void onBeginGroup(Token token, int groupIndex, int numInGroup) {
        stack.push(new Frame("[" + groupIndex + "]", "entry"));
    }

    @Override
    public void onEndGroup(Token token, int groupIndex, int numInGroup) {
        closeFrame();
        if (groupIndex == numInGroup - 1) {
            closeFrame();
        }
    }

    @Override
    public void onVarData(Token fieldToken, DirectBuffer buffer, int index, int length, Token typeToken) {
        if (length < 0 || index < 0 || (long) index + length > buffer.capacity()) {
            throw new IllegalStateException("invalid var data length " + length + " at offset " + index);
        }
        byte[] bytes = new byte[length];
        buffer.getBytes(index, bytes);
        String characterEncoding = typeToken.encoding().characterEncoding();
        String value = characterEncoding != null && !characterEncoding.isEmpty()
                ? new String(bytes, charset(characterEncoding))
                : HexFormat.of().formatHex(bytes);
        add(DecodedNode.leaf(fieldToken.name(), "data", value));
    }

    private static Charset charset(String name) {
        try {
            return name == null || name.isEmpty() ? StandardCharsets.US_ASCII : Charset.forName(name);
        } catch (RuntimeException e) {
            return StandardCharsets.UTF_8;
        }
    }
}
