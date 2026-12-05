package com.endpointdebugger.decoder.protobuf;

import com.endpointdebugger.core.decode.PayloadDecoder;
import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.DecodedNode;
import com.google.protobuf.ByteString;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.EnumValueDescriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.DynamicMessage;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Message;
import com.google.protobuf.UnknownFieldSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Decodes payloads as one protobuf message type. Stateless apart from the immutable descriptor. */
class ProtobufDecoder implements PayloadDecoder {

    private final Descriptor type;

    ProtobufDecoder(Descriptor type) {
        this.type = type;
    }

    @Override
    public DecodeResult decode(byte[] payload) {
        try {
            DynamicMessage msg = DynamicMessage.parseFrom(type, payload);
            return new DecodeResult.Ok(type.getFullName(), toGroup(type.getName(), msg));
        } catch (InvalidProtocolBufferException e) {
            return new DecodeResult.Failed("invalid protobuf for " + type.getFullName() + ": " + e.getMessage());
        } catch (RuntimeException e) {
            return new DecodeResult.Failed("decode error: " + e);
        }
    }

    private static DecodedNode toGroup(String name, Message msg) {
        List<DecodedNode> children = new ArrayList<>();
        for (FieldDescriptor f : msg.getDescriptorForType().getFields()) {
            if (!f.isRepeated() && f.hasPresence() && !msg.hasField(f)) {
                continue; // unset oneof members and proto3 optional fields are not shown
            }
            if (f.isRepeated()) {
                List<DecodedNode> items = new ArrayList<>();
                int n = msg.getRepeatedFieldCount(f);
                for (int i = 0; i < n; i++) {
                    items.add(node("[" + i + "]", f, msg.getRepeatedField(f, i)));
                }
                children.add(DecodedNode.group(f.getName(), typeName(f) + "[]", items));
            } else if (f.getJavaType() == FieldDescriptor.JavaType.MESSAGE) {
                if (msg.hasField(f)) {
                    children.add(node(f.getName(), f, msg.getField(f)));
                }
            } else {
                children.add(node(f.getName(), f, msg.getField(f)));
            }
        }
        UnknownFieldSet unknown = msg.getUnknownFields();
        if (!unknown.asMap().isEmpty()) {
            children.add(DecodedNode.leaf("(unknown fields)", "unknown", unknown.toString().strip()));
        }
        return DecodedNode.group(name, msg.getDescriptorForType().getFullName(), children);
    }

    private static DecodedNode node(String name, FieldDescriptor f, Object value) {
        return switch (f.getJavaType()) {
            case MESSAGE -> toGroup(name, (Message) value);
            case ENUM -> DecodedNode.leaf(name, typeName(f), ((EnumValueDescriptor) value).getName());
            case BYTE_STRING -> DecodedNode.leaf(name, "bytes", hex((ByteString) value));
            default -> DecodedNode.leaf(name, typeName(f), scalar(f, value));
        };
    }

    private static String scalar(FieldDescriptor f, Object value) {
        return switch (f.getType()) {
            case UINT32, FIXED32 -> Integer.toUnsignedString((Integer) value);
            case UINT64, FIXED64 -> Long.toUnsignedString((Long) value);
            default -> String.valueOf(value);
        };
    }

    private static String typeName(FieldDescriptor f) {
        return switch (f.getJavaType()) {
            case MESSAGE -> f.getMessageType().getFullName();
            case ENUM -> f.getEnumType().getFullName();
            default -> f.getType().name().toLowerCase(Locale.ROOT);
        };
    }

    private static String hex(ByteString bytes) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < bytes.size(); i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(String.format("%02x", bytes.byteAt(i) & 0xff));
        }
        return sb.toString();
    }
}
