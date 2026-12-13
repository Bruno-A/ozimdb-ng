package org.ozim.db.internal.schema.codec;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaType;

/**
 * The temporal body grammar of version-1 {@code TemporalValue} (tag {@code 0x11}).
 *
 * <p>Kinds {@code 1} through {@code 11} follow the accepted temporal table in
 * kind-declaration order. Decoding validates every range and never normalizes:
 * an out-of-range component is a codec failure, not a corrected value. A zone
 * ID is resolved through the current tzdb; a zone the runtime does not know is
 * out of range for this decode, and a zoned date-time whose stored offset is
 * not the offset its zone rules give the stored local time is rejected rather
 * than repaired.</p>
 */
final class TemporalCodec {

    private static final long MAX_NANO = 999_999_999L;

    private TemporalCodec() {
    }

    static SchemaType.SimpleType simpleTypeOf(IRValue.TemporalKind kind) {
        return switch (kind) {
            case INSTANT -> SchemaType.SimpleType.INSTANT;
            case DURATION -> SchemaType.SimpleType.DURATION;
            case PERIOD -> SchemaType.SimpleType.PERIOD;
            case LOCAL_DATE -> SchemaType.SimpleType.LOCAL_DATE;
            case LOCAL_DATE_TIME -> SchemaType.SimpleType.LOCAL_DATE_TIME;
            case LOCAL_TIME -> SchemaType.SimpleType.LOCAL_TIME;
            case OFFSET_DATE_TIME -> SchemaType.SimpleType.OFFSET_DATE_TIME;
            case OFFSET_TIME -> SchemaType.SimpleType.OFFSET_TIME;
            case ZONED_DATE_TIME -> SchemaType.SimpleType.ZONED_DATE_TIME;
            case ZONE_ID -> SchemaType.SimpleType.ZONE_ID;
            case ZONE_OFFSET -> SchemaType.SimpleType.ZONE_OFFSET;
        };
    }

    static boolean isTemporalSimple(SchemaType type) {
        return type instanceof SchemaType.SimpleType simple
                && kindOfSimple(simple) != null;
    }

    static IRValue.TemporalKind kindOfSimple(SchemaType.SimpleType simple) {
        return switch (simple) {
            case INSTANT -> IRValue.TemporalKind.INSTANT;
            case DURATION -> IRValue.TemporalKind.DURATION;
            case PERIOD -> IRValue.TemporalKind.PERIOD;
            case LOCAL_DATE -> IRValue.TemporalKind.LOCAL_DATE;
            case LOCAL_DATE_TIME -> IRValue.TemporalKind.LOCAL_DATE_TIME;
            case LOCAL_TIME -> IRValue.TemporalKind.LOCAL_TIME;
            case OFFSET_DATE_TIME -> IRValue.TemporalKind.OFFSET_DATE_TIME;
            case OFFSET_TIME -> IRValue.TemporalKind.OFFSET_TIME;
            case ZONED_DATE_TIME -> IRValue.TemporalKind.ZONED_DATE_TIME;
            case ZONE_ID -> IRValue.TemporalKind.ZONE_ID;
            case ZONE_OFFSET -> IRValue.TemporalKind.ZONE_OFFSET;
            default -> null;
        };
    }

    private static IRValue.TemporalKind kindOf(int kindByte, long offset) {
        return switch (kindByte) {
            case 1 -> IRValue.TemporalKind.INSTANT;
            case 2 -> IRValue.TemporalKind.DURATION;
            case 3 -> IRValue.TemporalKind.PERIOD;
            case 4 -> IRValue.TemporalKind.LOCAL_DATE;
            case 5 -> IRValue.TemporalKind.LOCAL_DATE_TIME;
            case 6 -> IRValue.TemporalKind.LOCAL_TIME;
            case 7 -> IRValue.TemporalKind.OFFSET_DATE_TIME;
            case 8 -> IRValue.TemporalKind.OFFSET_TIME;
            case 9 -> IRValue.TemporalKind.ZONED_DATE_TIME;
            case 10 -> IRValue.TemporalKind.ZONE_ID;
            case 11 -> IRValue.TemporalKind.ZONE_OFFSET;
            default -> throw CodecFailures.unknownTag(kindByte, "a temporal kind", offset);
        };
    }

    static void writeValue(PayloadWriter writer, IRValue.TemporalValue temporal) {
        writer.u8(0x11).u8(temporal.kind().ordinal() + 1);
        switch (temporal.kind()) {
            case INSTANT -> {
                Instant value = (Instant) temporal.value();
                writer.u64(value.getEpochSecond()).u32(value.getNano());
            }
            case DURATION -> {
                Duration value = (Duration) temporal.value();
                writer.u64(value.getSeconds()).u32(value.getNano());
            }
            case PERIOD -> {
                Period value = (Period) temporal.value();
                writer.u32(value.getYears()).u32(value.getMonths()).u32(value.getDays());
            }
            case LOCAL_DATE -> writeDate(writer, (LocalDate) temporal.value());
            case LOCAL_DATE_TIME -> writeDateTime(writer, (LocalDateTime) temporal.value());
            case LOCAL_TIME -> writeTime(writer, (LocalTime) temporal.value());
            case OFFSET_DATE_TIME -> {
                OffsetDateTime value = (OffsetDateTime) temporal.value();
                writeDateTime(writer, value.toLocalDateTime());
                writer.u32(value.getOffset().getTotalSeconds());
            }
            case OFFSET_TIME -> {
                OffsetTime value = (OffsetTime) temporal.value();
                writeTime(writer, value.toLocalTime());
                writer.u32(value.getOffset().getTotalSeconds());
            }
            case ZONED_DATE_TIME -> {
                ZonedDateTime value = (ZonedDateTime) temporal.value();
                writeDateTime(writer, value.toLocalDateTime());
                writer.u32(value.getOffset().getTotalSeconds());
                ScalarLeafCodec.writeText(writer, value.getZone().getId());
            }
            case ZONE_ID -> ScalarLeafCodec.writeText(
                    writer, ((ZoneId) temporal.value()).getId());
            case ZONE_OFFSET -> writer.u32(((ZoneOffset) temporal.value()).getTotalSeconds());
        }
    }

    static IRValue.TemporalValue readValue(PayloadReader reader, SchemaType expected, long tagOffset) {
        if (!isTemporalSimple(expected)) {
            throw CodecFailures.mismatch(
                    "the temporal tag does not match the SchemaType " + expected, tagOffset);
        }
        long kindOffset = reader.position();
        IRValue.TemporalKind kind = kindOf(reader.u8(), kindOffset);
        if (simpleTypeOf(kind) != expected) {
            throw CodecFailures.mismatch(
                    "the temporal kind " + kind + " does not match the SchemaType " + expected,
                    kindOffset);
        }
        Object value = switch (kind) {
            case INSTANT -> readInstant(reader);
            case DURATION -> readDuration(reader);
            case PERIOD -> Period.of(reader.i32(), reader.i32(), reader.i32());
            case LOCAL_DATE -> readDate(reader);
            case LOCAL_DATE_TIME -> readDateTime(reader);
            case LOCAL_TIME -> readTime(reader);
            case OFFSET_DATE_TIME -> OffsetDateTime.of(readDateTime(reader), readOffset(reader));
            case OFFSET_TIME -> OffsetTime.of(readTime(reader), readOffset(reader));
            case ZONED_DATE_TIME -> readZonedDateTime(reader);
            case ZONE_ID -> readZoneId(reader);
            case ZONE_OFFSET -> readOffset(reader);
        };
        return new IRValue.TemporalValue(kind, value);
    }

    private static Instant readInstant(PayloadReader reader) {
        long secondsOffset = reader.position();
        long seconds = reader.i64();
        int nano = readNano(reader);
        try {
            return Instant.ofEpochSecond(seconds, nano);
        } catch (DateTimeException exception) {
            throw CodecFailures.outOfRange("An Instant epoch second is out of range", secondsOffset);
        }
    }

    private static Duration readDuration(PayloadReader reader) {
        long secondsOffset = reader.position();
        long seconds = reader.i64();
        int nano = readNano(reader);
        try {
            return Duration.ofSeconds(seconds, nano);
        } catch (ArithmeticException exception) {
            throw CodecFailures.outOfRange("A Duration is out of range", secondsOffset);
        }
    }

    private static LocalDate readDate(PayloadReader reader) {
        long offset = reader.position();
        int year = reader.i32();
        int month = reader.u8();
        int day = reader.u8();
        try {
            return LocalDate.of(year, month, day);
        } catch (DateTimeException exception) {
            throw CodecFailures.outOfRange(
                    "A local date is not a valid calendar date: " + year + "-" + month + "-" + day,
                    offset);
        }
    }

    private static LocalTime readTime(PayloadReader reader) {
        long offset = reader.position();
        int hour = reader.u8();
        int minute = reader.u8();
        int second = reader.u8();
        int nano = readNano(reader);
        try {
            return LocalTime.of(hour, minute, second, nano);
        } catch (DateTimeException exception) {
            throw CodecFailures.outOfRange(
                    "A local time is out of range: " + hour + ":" + minute + ":" + second, offset);
        }
    }

    private static LocalDateTime readDateTime(PayloadReader reader) {
        LocalDate date = readDate(reader);
        LocalTime time = readTime(reader);
        return LocalDateTime.of(date, time);
    }

    private static ZoneOffset readOffset(PayloadReader reader) {
        long offset = reader.position();
        int seconds = reader.i32();
        try {
            return ZoneOffset.ofTotalSeconds(seconds);
        } catch (DateTimeException exception) {
            throw CodecFailures.outOfRange(
                    "An offset of " + seconds + " seconds is out of range", offset);
        }
    }

    private static ZonedDateTime readZonedDateTime(PayloadReader reader) {
        LocalDateTime local = readDateTime(reader);
        ZoneOffset offset = readOffset(reader);
        ZoneId zone = readZoneId(reader);
        try {
            return ZonedDateTime.ofStrict(local, offset, zone);
        } catch (DateTimeException exception) {
            throw CodecFailures.outOfRange(
                    "The stored offset does not match the zone rules for the stored local time",
                    null);
        }
    }

    private static ZoneId readZoneId(PayloadReader reader) {
        long offset = reader.position();
        String text = ScalarLeafCodec.readText(reader);
        try {
            return ZoneId.of(text);
        } catch (DateTimeException exception) {
            throw CodecFailures.outOfRange(
                    "The zone ID " + text + " is not known to this runtime", offset);
        }
    }

    private static int readNano(PayloadReader reader) {
        long offset = reader.position();
        long nano = reader.u32();
        if (nano > MAX_NANO) {
            throw CodecFailures.outOfRange(
                    "Nanoseconds are 0..999999999 but were " + nano, offset);
        }
        return (int) nano;
    }

    private static void writeDate(PayloadWriter writer, LocalDate date) {
        writer.u32(date.getYear()).u8(date.getMonthValue()).u8(date.getDayOfMonth());
    }

    private static void writeTime(PayloadWriter writer, LocalTime time) {
        writer.u8(time.getHour()).u8(time.getMinute()).u8(time.getSecond()).u32(time.getNano());
    }

    private static void writeDateTime(PayloadWriter writer, LocalDateTime dateTime) {
        writeDate(writer, dateTime.toLocalDate());
        writeTime(writer, dateTime.toLocalTime());
    }
}
