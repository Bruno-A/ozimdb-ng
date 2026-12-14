package org.ozim.db.api.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Serializable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.QueryException;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.index.TokenizerId;

class QueryConstructionAcceptanceTest {

    private static final FieldAccessor<Model, String> NAME = Model::name;
    private static final FieldAccessor<Model, Integer> RANK = Model::rank;
    private static final FieldRef<Model, String> NAME_FIELD = FieldRef.field(NAME);

    @Test
    void fieldAccessorsRemainSerializableFunctionsAndFieldRefsAreReusable() {
        assertTrue(NAME instanceof Serializable);
        assertEquals("alpha", NAME.apply(new Model("alpha", 1, true)));

        FieldRef<Model, String> field = FieldRef.field(NAME);
        Sort<Model> ascending = field.asc();
        Sort<Model> descending = field.desc();
        assertSame(field, ascending.field());
        assertSame(field, descending.field());
        assertEquals(Sort.Direction.ASC, ascending.direction());
        assertEquals(Sort.Direction.DESC, descending.direction());

        Predicates.NullTest<?> isNull = (Predicates.NullTest<?>) field.isNull();
        Predicates.NullTest<?> isNotNull = (Predicates.NullTest<?>) field.isNotNull();
        assertSame(field, isNull.field());
        assertSame(field, isNotNull.field());
        assertTrue(isNull.expectNull());
        assertFalse(isNotNull.expectNull());
        assertThrows(IllegalArgumentException.class, () -> FieldRef.field(null));
    }

    @Test
    void fieldRefCaptureRejectsNonDirectAccessorsEagerly() {
        QueryException lambda = assertThrows(QueryException.class,
                () -> FieldRef.field((FieldAccessor<Model, String>) model -> model.name()));
        assertEquals(ErrorCode.UNSUPPORTED_FIELD_ACCESSOR, lambda.code());

        Model bound = new Model("bound", 1, true);
        QueryException captured = assertThrows(QueryException.class,
                () -> FieldRef.field((FieldAccessor<Model, String>) bound::shout));
        assertEquals(ErrorCode.UNSUPPORTED_FIELD_ACCESSOR, captured.code());

        QueryException statik = assertThrows(QueryException.class,
                () -> FieldRef.field(Model::nameOf));
        assertEquals(ErrorCode.UNSUPPORTED_FIELD_ACCESSOR, statik.code());

        QueryException constructor = assertThrows(QueryException.class,
                () -> FieldRef.<String, Box>field(Box::new));
        assertEquals(ErrorCode.UNSUPPORTED_FIELD_ACCESSOR, constructor.code());
    }

    @Test
    void fieldRefCaptureRejectsCustomAccessorWithoutInvokingWriteReplace() {
        EvilAccessor.called = false;
        QueryException failure = assertThrows(QueryException.class,
                () -> FieldRef.field(new EvilAccessor()));
        assertEquals(ErrorCode.UNSUPPORTED_FIELD_ACCESSOR, failure.code());
        assertFalse(EvilAccessor.called, "a user writeReplace must never be invoked");
    }

    @Test
    void directBooleanRecordAccessorCapturesWithBoxedReturn() {
        FieldRef<Model, Boolean> active = FieldRef.field(Model::active);
        org.junit.jupiter.api.Assertions.assertNotNull(active.eq(Boolean.TRUE));
        org.junit.jupiter.api.Assertions.assertNotNull(FieldRef.field(Model::name).isNull());
    }

    @Test
    void ordinaryComparisonsRejectNullOperandsWithInvalidQuery() {
        assertInvalidQuery(() -> NAME_FIELD.eq(null));
        assertInvalidQuery(() -> NAME_FIELD.ne(null));
        assertInvalidQuery(() -> NAME_FIELD.gt(null));
        assertInvalidQuery(() -> NAME_FIELD.ge(null));
        assertInvalidQuery(() -> NAME_FIELD.lt(null));
        assertInvalidQuery(() -> NAME_FIELD.le(null));
    }

    @Test
    void predicateCompositionIsImmutableAndRetainsOperandOrder() {
        Predicate<Model> first = NAME_FIELD.eq("first");
        Predicate<Model> second = FieldRef.field(RANK).ge(2);

        Predicate<Model> and = first.and(second);
        Predicates.Junction<?> conjunction = (Predicates.Junction<?>) and;
        assertTrue(conjunction.isAnd());
        assertSame(first, conjunction.left());
        assertSame(second, conjunction.right());
        assertEquals(Predicates.Operator.EQ, ((Predicates.Comparison<?>) first).operator());

        Predicate<Model> or = first.or(second);
        Predicates.Junction<?> disjunction = (Predicates.Junction<?>) or;
        assertFalse(disjunction.isAnd());
        assertSame(first, disjunction.left());
        assertSame(second, disjunction.right());

        Predicate<Model> not = Predicate.not(and);
        assertSame(and, ((Predicates.Not<?>) not).operand());
        assertInvalidQuery(() -> first.and(null));
        assertInvalidQuery(() -> first.or(null));
        assertInvalidQuery(() -> Predicate.not(null));
    }

    @Test
    void predicateExposesOnlyTheAcceptedCapabilities() throws ReflectiveOperationException {
        Set<String> methods = Arrays.stream(Predicate.class.getDeclaredMethods())
                .map(Method::getName)
                .collect(Collectors.toUnmodifiableSet());
        assertEquals(
                Set.of("and", "or", "not", "fullText", "fullTextAny"),
                methods);
        assertEquals(7, Predicate.class.getDeclaredMethods().length);
        assertFalse(Serializable.class.isAssignableFrom(Predicate.class));
        assertFalse(Serializable.class.isAssignableFrom(NAME_FIELD.eq("x").getClass()));
        assertThrows(NoSuchMethodException.class, () -> Predicate.class.getMethod("test", Object.class));
        assertThrows(NoSuchMethodException.class, () -> Predicate.class.getMethod("describe"));
    }

    @Test
    void fullTextCopiesTermsAndValidatesBuiltInZeroTokens() {
        String[] terms = {"one", "two"};
        Predicate<Model> all = Predicate.fullText(NAME_FIELD, terms);
        terms[0] = "changed";

        Predicates.FullText<?> fullText = (Predicates.FullText<?>) all;
        assertEquals(List.of("one", "two"), fullText.terms());
        assertSame(NAME_FIELD, fullText.field());
        assertTrue(fullText.allTerms());
        assertNull(fullText.tokenizer());
        assertThrows(UnsupportedOperationException.class, () -> fullText.terms().add("three"));

        String[] anyTerms = {"any"};
        Predicates.FullText<?> any = (Predicates.FullText<?>) Predicate.fullTextAny(NAME_FIELD, anyTerms);
        anyTerms[0] = "changed";
        assertEquals(List.of("any"), any.terms());
        assertFalse(any.allTerms());

        assertInvalidQuery(() -> Predicate.fullText(NAME_FIELD, "!!!"));
        assertInvalidQuery(() -> Predicate.fullTextAny(NAME_FIELD, "---"));
    }

    @Test
    void fullTextRejectsNullAndEmptyTermsBeforeExecution() {
        assertInvalidQuery(() -> Predicate.fullText(NAME_FIELD, (String[]) null));
        assertInvalidQuery(() -> Predicate.fullText(NAME_FIELD));
        assertInvalidQuery(() -> Predicate.fullText(NAME_FIELD, (String) null));
        assertInvalidQuery(() -> Predicate.fullText(NAME_FIELD, ""));
        assertInvalidQuery(() -> Predicate.fullTextAny(NAME_FIELD, (String[]) null));
        assertInvalidQuery(() -> Predicate.fullTextAny(NAME_FIELD));
        assertInvalidQuery(() -> Predicate.fullTextAny(NAME_FIELD, "valid", null));
        assertInvalidQuery(() -> Predicate.fullTextAny(NAME_FIELD, "valid", ""));

        Tokenizer tokenizer = tokenizer("explicit", List::of);
        assertInvalidQuery(() -> Predicate.fullText(NAME_FIELD, tokenizer, (String[]) null));
        assertInvalidQuery(() -> Predicate.fullText(NAME_FIELD, tokenizer));
        assertInvalidQuery(() -> Predicate.fullText(NAME_FIELD, tokenizer, ""));
        assertInvalidQuery(() -> Predicate.fullTextAny(NAME_FIELD, tokenizer, (String) null));
        assertThrows(IllegalArgumentException.class, () -> Predicate.fullText(null, "term"));
        assertThrows(IllegalArgumentException.class,
                () -> Predicate.fullText(NAME_FIELD, (Tokenizer) null, "term"));
    }

    @Test
    void explicitTokenizersValidateZeroTokenTermsAndAreRetained() {
        AtomicInteger calls = new AtomicInteger();
        Tokenizer tokenizer = tokenizer(
                "explicit",
                text -> {
                    calls.incrementAndGet();
                    return text.equals("punctuation") ? List.of() : List.of(text);
                });

        Predicate<Model> predicate = Predicate.fullText(NAME_FIELD, tokenizer, "one", "two");
        assertEquals(2, calls.get());
        assertSame(tokenizer, ((Predicates.FullText<?>) predicate).tokenizer());
        assertInvalidQuery(() -> Predicate.fullText(NAME_FIELD, tokenizer, "punctuation"));

        Tokenizer nullTokens = tokenizer("null-token", text -> Arrays.asList((String) null));
        assertInvalidQuery(() -> Predicate.fullTextAny(NAME_FIELD, nullTokens, "term"));
        Tokenizer nullList = tokenizer("null-list", text -> null);
        assertInvalidQuery(() -> Predicate.fullText(NAME_FIELD, nullList, "term"));
    }

    @Test
    void queryConstructionValidatesNullsAndNegativePagination() {
        QueryValue<Model> query = new QueryValue<>();
        assertThrows(IllegalArgumentException.class, () -> query.offset(-1));
        assertThrows(IllegalArgumentException.class, () -> query.offset(Long.MIN_VALUE));
        assertThrows(IllegalArgumentException.class, () -> query.limit(-1));
        assertThrows(IllegalArgumentException.class, () -> query.limit(Long.MIN_VALUE));
        assertInvalidQuery(() -> query.where(null));
        assertThrows(IllegalArgumentException.class, () -> query.orderBy((Sort<Model>[]) null));
        assertThrows(IllegalArgumentException.class,
                () -> query.orderBy((Sort<Model>) null));

        QueryValue<Model> zero = (QueryValue<Model>) query.offset(0).limit(0);
        assertEquals(0L, zero.offset());
        assertEquals(0L, zero.limit().longValue());
        assertEquals(0L, query.offset());
        assertNull(query.limit());
    }

    @Test
    @SuppressWarnings("unchecked")
    void queryConstructionCopiesSortsAndCombinesPredicatesWithoutMutation() {
        QueryValue<Model> original = new QueryValue<>();
        Predicate<Model> first = NAME_FIELD.eq("first");
        Predicate<Model> second = FieldRef.field(RANK).gt(1);
        Sort<Model>[] sorts = (Sort<Model>[]) new Sort<?>[1];
        sorts[0] = NAME_FIELD.asc();

        QueryValue<Model> result = (QueryValue<Model>) original
                .where(first)
                .orderBy(sorts)
                .where(second)
                .orderBy(NAME_FIELD.desc())
                .offset(4)
                .limit(9);
        sorts[0] = NAME_FIELD.desc();

        Predicates.Junction<?> predicate = (Predicates.Junction<?>) result.predicate();
        assertSame(first, predicate.left());
        assertSame(second, predicate.right());
        assertEquals(2, result.sorts().size());
        assertEquals(Sort.Direction.ASC, result.sorts().get(0).direction());
        assertEquals(Sort.Direction.DESC, result.sorts().get(1).direction());
        assertEquals(4L, result.offset());
        assertEquals(9L, result.limit().longValue());
        assertThrows(UnsupportedOperationException.class, () -> result.sorts().clear());

        assertNull(original.predicate());
        assertEquals(List.of(), original.sorts());
        assertEquals(0L, original.offset());
        assertNull(original.limit());
    }

    @Test
    void fieldAndSortTypesKeepTheAcceptedSurface() {
        assertEquals(
                Set.of("field", "eq", "ne", "gt", "ge", "lt", "le", "isNull", "isNotNull", "asc", "desc"),
                Arrays.stream(FieldRef.class.getDeclaredMethods())
                        .map(Method::getName)
                        .collect(Collectors.toUnmodifiableSet()));
        assertEquals(0, FieldAccessor.class.getDeclaredMethods().length);
        assertEquals(
                Set.of("field", "direction"),
                Arrays.stream(Sort.class.getDeclaredMethods())
                        .map(Method::getName)
                        .collect(Collectors.toUnmodifiableSet()));
        assertEquals(List.of(Sort.Direction.ASC, Sort.Direction.DESC),
                Arrays.asList(Sort.Direction.values()));
    }

    @Test
    void queryInterfaceKeepsTheAcceptedAbstractSurface() {
        Set<String> methods = Arrays.stream(Query.class.getDeclaredMethods())
                .map(Method::getName)
                .collect(Collectors.toUnmodifiableSet());
        assertEquals(Set.of("where", "orderBy", "offset", "limit", "list"), methods);
        for (Method method : Query.class.getDeclaredMethods()) {
            assertTrue(Modifier.isAbstract(method.getModifiers()), method.getName());
        }
    }

    private static void assertInvalidQuery(Executable executable) {
        QueryException exception = assertThrows(QueryException.class, executable);
        assertEquals(ErrorCode.INVALID_QUERY, exception.code());
    }

    private static Tokenizer tokenizer(String id, Function<String, List<String>> function) {
        return new Tokenizer() {
            @Override
            public TokenizerId id() {
                return TokenizerId.of(id);
            }

            @Override
            public List<String> tokenize(String text) {
                if (text == null) {
                    throw new IllegalArgumentException("Text cannot be null");
                }
                return function.apply(text);
            }
        };
    }

    private record Model(String name, int rank, boolean active) {

        static String nameOf(Model model) {
            return model.name();
        }

        String shout(Model other) {
            return other.name();
        }
    }

    private record Box(String value) {}

    private static final class EvilAccessor implements FieldAccessor<Model, String> {

        private static final long serialVersionUID = 1L;

        private static boolean called;

        @Override
        public String apply(Model model) {
            return model.name();
        }

        private Object writeReplace() {
            called = true;
            throw new AssertionError("user writeReplace invoked");
        }
    }
}
