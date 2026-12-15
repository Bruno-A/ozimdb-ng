package org.ozim.db.internal.engine;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaType;

/**
 * The closed Export Document version 1 type and value grammars: recursive
 * schema types and tagged canonical value nodes, with set and map ordering
 * by the UTF-8 bytes of their canonical node JSON.
 */
final class HistoricalExportValues {

    private HistoricalExportValues() {
    }

    // ---- closed type and value grammars ----

    static String typeNode(SchemaType type) {
        StringBuilder out = new StringBuilder();
        appendType(out, type);
        return out.toString();
    }

    static void appendType(StringBuilder out, SchemaType type) {
        if (type instanceof SchemaType.PrimitiveType primitive) {
            out.append("{\"kind\":\"PRIMITIVE\",\"name\":\"").append(primitiveName(primitive)).append("\"}");
        } else if (type instanceof SchemaType.BoxedType boxed) {
            out.append("{\"kind\":\"BOXED\",\"name\":\"").append(boxedName(boxed)).append("\"}");
        } else if (type instanceof SchemaType.SimpleType simple) {
            if (simple == SchemaType.SimpleType.OID_REFERENCE) {
                throw new HistoricalExportDocument.Unrepresentable("the deprecated targetless OID_REFERENCE schema type");
            }
            out.append("{\"kind\":\"").append(simple.name()).append("\"}");
        } else if (type instanceof SchemaType.ReferenceType reference) {
            out.append("{\"kind\":\"REFERENCE\",\"targetClassId\":\"")
                    .append(reference.targetClassId().value()).append("\"}");
        } else if (type instanceof SchemaType.ArrayType array) {
            out.append("{\"kind\":\"ARRAY\",\"element\":");
            appendType(out, array.element());
            out.append('}');
        } else if (type instanceof SchemaType.ListType list) {
            out.append("{\"kind\":\"LIST\",\"element\":");
            appendType(out, list.element());
            out.append('}');
        } else if (type instanceof SchemaType.SetType set) {
            out.append("{\"kind\":\"SET\",\"element\":");
            appendType(out, set.element());
            out.append('}');
        } else if (type instanceof SchemaType.OptionalType optional) {
            out.append("{\"kind\":\"OPTIONAL\",\"element\":");
            appendType(out, optional.value());
            out.append('}');
        } else if (type instanceof SchemaType.MapType map) {
            out.append("{\"kind\":\"MAP\",\"key\":");
            appendType(out, map.key());
            out.append(",\"value\":");
            appendType(out, map.value());
            out.append('}');
        } else {
            throw new HistoricalExportDocument.Unrepresentable("unknown schema type " + type.getClass().getSimpleName());
        }
    }

    static String primitiveName(SchemaType.PrimitiveType primitive) {
        return switch (primitive) {
            case BOOLEAN -> "boolean";
            case BYTE -> "byte";
            case SHORT -> "short";
            case INT -> "int";
            case LONG -> "long";
            case FLOAT -> "float";
            case DOUBLE -> "double";
            case CHAR -> "char";
        };
    }

    static String boxedName(SchemaType.BoxedType boxed) {
        return switch (boxed) {
            case BOOLEAN -> "Boolean";
            case BYTE -> "Byte";
            case SHORT -> "Short";
            case INT -> "Integer";
            case LONG -> "Long";
            case FLOAT -> "Float";
            case DOUBLE -> "Double";
            case CHARACTER -> "Character";
        };
    }

    static String valueNode(IRValue value) {
        StringBuilder out = new StringBuilder();
        appendValue(out, value);
        return out.toString();
    }

    static void appendValue(StringBuilder out, IRValue value) {
        if (value instanceof IRValue.NullValue) {
            out.append("{\"type\":\"NULL\"}");
        } else if (value instanceof IRValue.BooleanValue booleanValue) {
            out.append("{\"type\":\"BOOLEAN\",\"value\":").append(booleanValue.value()).append('}');
        } else if (value instanceof IRValue.IntegralValue integral) {
            appendIntegral(out, integral);
        } else if (value instanceof IRValue.FloatingValue floating) {
            String text = floating.width() == IRValue.FloatingWidth.FLOAT
                    ? Float.toString((float) floating.value())
                    : Double.toString(floating.value());
            out.append("{\"type\":\"").append(floating.width().name()).append("\",\"value\":");
            HistoricalExportDocument.appendJsonString(out, text);
            out.append('}');
        } else if (value instanceof IRValue.DecimalValue decimal) {
            String text = decimal.value() instanceof BigDecimal bigDecimal
                    ? bigDecimal.toPlainString()
                    : ((BigInteger) decimal.value()).toString();
            out.append("{\"type\":\"").append(decimal.kind().name()).append("\",\"value\":");
            HistoricalExportDocument.appendJsonString(out, text);
            out.append('}');
        } else if (value instanceof IRValue.StringValue string) {
            out.append("{\"type\":\"STRING\",\"value\":");
            HistoricalExportDocument.appendJsonString(out, string.value());
            out.append('}');
        } else if (value instanceof IRValue.EnumValue enumValue) {
            out.append("{\"type\":\"ENUM\",\"value\":");
            HistoricalExportDocument.appendJsonString(out, enumValue.value());
            out.append('}');
        } else if (value instanceof IRValue.UuidValue uuid) {
            out.append("{\"type\":\"UUID\",\"value\":");
            HistoricalExportDocument.appendJsonString(out, uuid.value().toString());
            out.append('}');
        } else if (value instanceof IRValue.BytesValue bytes) {
            out.append("{\"type\":\"BYTE_ARRAY\",\"encoding\":\"BASE64\",\"value\":\"")
                    .append(Base64.getEncoder().encodeToString(bytes.value())).append("\"}");
        } else if (value instanceof IRValue.TemporalValue temporal) {
            out.append("{\"type\":\"").append(temporal.kind().name()).append("\",\"value\":");
            HistoricalExportDocument.appendJsonString(out, temporalText(temporal));
            out.append('}');
        } else if (value instanceof IRValue.OidReference reference) {
            out.append("{\"type\":\"OID_REFERENCE\",\"value\":\"").append(reference.oid().value()).append("\"}");
        } else if (value instanceof IRValue.OpaqueValue opaque) {
            out.append("{\"type\":\"OPAQUE\",\"adapterId\":");
            HistoricalExportDocument.appendJsonString(out, opaque.adapterId().value());
            out.append(",\"adapterVersion\":").append(opaque.adapterVersion())
                    .append(",\"encoding\":\"BASE64\",\"value\":\"")
                    .append(Base64.getEncoder().encodeToString(opaque.value())).append("\"}");
        } else if (value instanceof IRValue.ArrayValue array) {
            appendValues(out, "ARRAY", new ArrayList<>(array.values()));
        } else if (value instanceof IRValue.ListValue list) {
            appendValues(out, "LIST", new ArrayList<>(list.values()));
        } else if (value instanceof IRValue.SetValue set) {
            List<String> nodes = new ArrayList<>();
            for (IRValue element : set.values()) {
                nodes.add(valueNode(element));
            }
            nodes.sort(Comparator.comparing(node -> node.getBytes(StandardCharsets.UTF_8),
                    HistoricalExportValues::compareBytes));
            out.append("{\"type\":\"SET\",\"values\":[");
            for (int index = 0; index < nodes.size(); index++) {
                if (index > 0) {
                    out.append(',');
                }
                out.append(nodes.get(index));
            }
            out.append("]}");
        } else if (value instanceof IRValue.MapValue map) {
            List<Map.Entry<String, String>> entries = new ArrayList<>();
            map.values().forEach((key, entryValue) -> entries.add(Map.entry(valueNode(key), valueNode(entryValue))));
            entries.sort(Comparator.comparing(
                    entry -> entry.getKey().getBytes(StandardCharsets.UTF_8),
                    HistoricalExportValues::compareBytes));
            out.append("{\"type\":\"MAP\",\"entries\":[");
            for (int index = 0; index < entries.size(); index++) {
                if (index > 0) {
                    out.append(',');
                }
                out.append("{\"key\":").append(entries.get(index).getKey())
                        .append(",\"value\":").append(entries.get(index).getValue()).append('}');
            }
            out.append("]}");
        } else if (value instanceof IRValue.OptionalValue optional) {
            if (optional.value() instanceof IRValue.NullValue) {
                out.append("{\"type\":\"OPTIONAL_EMPTY\"}");
            } else {
                out.append("{\"type\":\"OPTIONAL\",\"value\":");
                appendValue(out, optional.value());
                out.append('}');
            }
        } else {
            throw new HistoricalExportDocument.Unrepresentable("unknown IR value " + value.getClass().getSimpleName());
        }
    }

    static void appendValues(StringBuilder out, String kind, List<IRValue> values) {
        out.append("{\"type\":\"").append(kind).append("\",\"values\":[");
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                out.append(',');
            }
            appendValue(out, values.get(index));
        }
        out.append("]}");
    }

    static void appendIntegral(StringBuilder out, IRValue.IntegralValue integral) {
        if (integral.width() == IRValue.IntegralWidth.CHAR) {
            out.append("{\"type\":\"CHAR\",\"value\":");
            HistoricalExportDocument.appendJsonString(out, new String(Character.toChars(Math.toIntExact(integral.value()))));
            out.append('}');
            return;
        }
        out.append("{\"type\":\"").append(integral.width().name()).append("\",\"value\":\"")
                .append(integral.value()).append("\"}");
    }

    static String temporalText(IRValue.TemporalValue temporal) {
        Object value = temporal.value();
        if (value instanceof Instant instant) {
            return instant.toString();
        }
        if (value instanceof ZoneId zoneId) {
            return zoneId.getId();
        }
        if (value instanceof ZoneOffset zoneOffset) {
            return zoneOffset.getId();
        }
        return value.toString();
    }

    static int compareBytes(byte[] left, byte[] right) {
        int common = Math.min(left.length, right.length);
        for (int index = 0; index < common; index++) {
            int comparison = Integer.compare(left[index] & 0xFF, right[index] & 0xFF);
            if (comparison != 0) {
                return comparison;
            }
        }
        return Integer.compare(left.length, right.length);
    }

}
