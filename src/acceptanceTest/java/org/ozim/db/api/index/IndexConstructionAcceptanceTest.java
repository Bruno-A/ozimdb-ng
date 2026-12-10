package org.ozim.db.api.index;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;

class IndexConstructionAcceptanceTest {

    private static final FieldAccessor<Model, String> NAME = Model::name;
    private static final FieldAccessor<Model, Integer> RANK = Model::rank;
    private static final Tokenizer TOKENIZER = new Tokenizer() {
        @Override
        public TokenizerId id() {
            return TokenizerId.of("test-tokenizer");
        }

        @Override
        public List<String> tokenize(String text) {
            if (text == null) {
                throw new IllegalArgumentException("Text cannot be null");
            }
            return List.of(text);
        }
    };

    @Test
    void definitionBuilderIsImmutableAndRetainsTheSelectedShape() {
        IndexDefinition.Builder<Model> empty = IndexDefinition.builder(Model.class);
        IndexDefinition.Builder<Model> singleBuilder = empty.singleField(NAME);
        IndexDefinition.Builder<Model> compositeBuilder = singleBuilder.composite(NAME, RANK);
        IndexDefinition.Builder<Model> fullTextBuilder = singleBuilder.fullText(NAME, TOKENIZER);

        assertThrows(IllegalArgumentException.class, empty::build);
        assertEquals(IndexKind.SINGLE_FIELD, singleBuilder.build().kind());
        assertEquals(IndexKind.COMPOSITE, compositeBuilder.build().kind());
        assertEquals(IndexKind.FULL_TEXT, fullTextBuilder.build().kind());
        assertSame(TOKENIZER, fullTextBuilder.build().tokenizer());
        assertNull(singleBuilder.build().tokenizer());
        assertNull(singleBuilder.fullText(NAME).build().tokenizer());
        assertNull(fullTextBuilder.singleField(RANK).build().tokenizer());
        assertSame(Model.class, singleBuilder.build().type());
    }

    @Test
    @SuppressWarnings("unchecked")
    void compositeDefinitionDefensivelyCopiesVarargs() {
        FieldAccessor<Model, ?>[] fields = (FieldAccessor<Model, ?>[]) new FieldAccessor<?, ?>[2];
        fields[0] = NAME;
        fields[1] = RANK;
        IndexDefinition.Builder<Model> builder = IndexDefinition.builder(Model.class).composite(fields);
        fields[0] = RANK;

        IndexDefinition<Model> definition = builder.build();
        assertEquals(List.of(NAME, RANK), definition.fields());
        assertSame(NAME, definition.fields().get(0));
        assertSame(RANK, definition.fields().get(1));
        assertThrows(UnsupportedOperationException.class, () -> definition.fields().clear());
    }

    /** Creates an accessor array of the given size. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static FieldAccessor<Model, ?>[] accessors(int size) {
        return (FieldAccessor<Model, ?>[]) new FieldAccessor[size];
    }

    @Test
    @SuppressWarnings("unchecked")
    void compositeDefinitionValidatesOnlyArityAndNulls() {
        assertThrows(IllegalArgumentException.class,
                () -> IndexDefinition.builder(Model.class).composite((FieldAccessor<Model, ?>[]) null));
        assertThrows(IllegalArgumentException.class,
                () -> IndexDefinition.builder(Model.class).composite(NAME));
        assertThrows(IllegalArgumentException.class,
                () -> IndexDefinition.builder(Model.class)
                        .composite(NAME, (FieldAccessor<Model, ?>) null));

        FieldAccessor<Model, ?>[] tooMany = accessors(33);
        Arrays.fill(tooMany, NAME);
        assertThrows(IllegalArgumentException.class,
                () -> IndexDefinition.builder(Model.class).composite(tooMany));

        FieldAccessor<Model, ?>[] maximum = accessors(32);
        Arrays.fill(maximum, NAME);
        assertEquals(32, IndexDefinition.builder(Model.class).composite(maximum).build().fields().size());
        assertEquals(2, IndexDefinition.builder(Model.class).composite(NAME, NAME).build().fields().size());
    }

    @Test
    void definitionBuilderRejectsNullArgumentsAndIncompleteDefinitions() {
        assertThrows(IllegalArgumentException.class, () -> IndexDefinition.builder(null));
        assertThrows(IllegalArgumentException.class,
                () -> IndexDefinition.builder(Model.class).singleField(null));
        assertThrows(IllegalArgumentException.class,
                () -> IndexDefinition.builder(Model.class).fullText(null));
        assertThrows(IllegalArgumentException.class,
                () -> IndexDefinition.builder(Model.class).fullText(NAME, (Tokenizer) null));
        assertThrows(IllegalArgumentException.class,
                () -> IndexDefinition.builder(Model.class).build());
        assertEquals(0, IndexDefinition.class.getConstructors().length);
        assertEquals(0, IndexCatalog.class.getConstructors().length);
    }

    @Test
    void descriptorHasTheExactRecordShapeAndCopiesOrderedFields() {
        assertEquals(
                List.of("indexId", "classId", "kind", "fieldIds", "tokenizerId"),
                Arrays.stream(IndexDescriptor.class.getRecordComponents())
                        .map(RecordComponent::getName)
                        .collect(Collectors.toList()));

        FieldId first = FieldId.of(9);
        FieldId second = FieldId.of(2);
        List<FieldId> fields = new ArrayList<>(List.of(first, second));
        IndexDescriptor descriptor = new IndexDescriptor(
                IndexId.of(1), ClassId.of(1), IndexKind.COMPOSITE, fields, null);
        fields.clear();

        assertEquals(List.of(first, second), descriptor.fieldIds());
        assertThrows(UnsupportedOperationException.class, () -> descriptor.fieldIds().clear());
        assertEquals(IndexKind.COMPOSITE, descriptor.kind());
        assertNull(descriptor.tokenizerId());
    }

    @Test
    void descriptorEnforcesNullAndTokenizerRules() {
        IndexId indexId = IndexId.of(1);
        ClassId classId = ClassId.of(1);
        FieldId fieldId = FieldId.of(1);
        TokenizerId tokenizerId = TokenizerId.of("tokenizer");

        IndexDescriptor fullText = new IndexDescriptor(
                indexId, classId, IndexKind.FULL_TEXT, List.of(fieldId), tokenizerId);
        assertEquals(tokenizerId, fullText.tokenizerId());
        assertThrows(IllegalArgumentException.class,
                () -> new IndexDescriptor(indexId, classId, IndexKind.FULL_TEXT, List.of(fieldId), null));
        assertThrows(IllegalArgumentException.class,
                () -> new IndexDescriptor(indexId, classId, IndexKind.SINGLE_FIELD, List.of(fieldId), tokenizerId));
        assertThrows(IllegalArgumentException.class,
                () -> new IndexDescriptor(indexId, classId, IndexKind.COMPOSITE, List.of(fieldId), tokenizerId));
        assertThrows(IllegalArgumentException.class,
                () -> new IndexDescriptor(null, classId, IndexKind.SINGLE_FIELD, List.of(fieldId), null));
        assertThrows(IllegalArgumentException.class,
                () -> new IndexDescriptor(indexId, null, IndexKind.SINGLE_FIELD, List.of(fieldId), null));
        assertThrows(IllegalArgumentException.class,
                () -> new IndexDescriptor(indexId, classId, null, List.of(fieldId), null));
        assertThrows(IllegalArgumentException.class,
                () -> new IndexDescriptor(indexId, classId, IndexKind.SINGLE_FIELD, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new IndexDescriptor(indexId, classId, IndexKind.SINGLE_FIELD,
                        Arrays.asList((FieldId) null), null));
    }

    @Test
    void catalogIsAnImmutableSnapshotWithClassAndIdentityLookups() {
        ClassId firstClass = ClassId.of(1);
        ClassId secondClass = ClassId.of(2);
        IndexDescriptor first = new IndexDescriptor(
                IndexId.of(1), firstClass, IndexKind.SINGLE_FIELD, List.of(FieldId.of(1)), null);
        IndexDescriptor second = new IndexDescriptor(
                IndexId.of(2), firstClass, IndexKind.FULL_TEXT, List.of(FieldId.of(2)),
                TokenizerId.of("tokenizer"));
        IndexDescriptor third = new IndexDescriptor(
                IndexId.of(3), secondClass, IndexKind.SINGLE_FIELD, List.of(FieldId.of(3)), null);
        List<IndexDescriptor> source = new ArrayList<>(List.of(first, second, third));

        IndexCatalog catalog = new IndexCatalog(source);
        source.clear();

        assertEquals(List.of(first, second, third), catalog.all());
        assertEquals(List.of(first, second), catalog.forClass(firstClass));
        assertEquals(List.of(third), catalog.forClass(secondClass));
        assertEquals(List.of(), catalog.forClass(ClassId.of(99)));
        assertEquals(Optional.of(first), catalog.find(IndexId.of(1)));
        assertEquals(Optional.empty(), catalog.find(IndexId.of(99)));
        assertThrows(UnsupportedOperationException.class, () -> catalog.all().clear());
        assertThrows(UnsupportedOperationException.class, () -> catalog.forClass(firstClass).clear());
        assertThrows(IllegalArgumentException.class, () -> catalog.forClass(null));
        assertThrows(IllegalArgumentException.class, () -> catalog.find(null));
        assertThrows(IllegalArgumentException.class, () -> new IndexCatalog(null));
        assertThrows(IllegalArgumentException.class,
                () -> new IndexCatalog(Arrays.asList((IndexDescriptor) null)));
    }

    @Test
    void descriptorValidatesKindArityAndDistinctFieldIds() {
        IndexId indexId = IndexId.of(1);
        ClassId classId = ClassId.of(1);
        FieldId first = FieldId.of(1);
        FieldId second = FieldId.of(2);

        assertThrows(IllegalArgumentException.class,
                () -> new IndexDescriptor(indexId, classId, IndexKind.SINGLE_FIELD, List.of(), null));
        assertThrows(IllegalArgumentException.class,
                () -> new IndexDescriptor(indexId, classId, IndexKind.SINGLE_FIELD,
                        List.of(first, second), null));
        assertThrows(IllegalArgumentException.class,
                () -> new IndexDescriptor(indexId, classId, IndexKind.COMPOSITE,
                        List.of(first, first), null));
        assertThrows(IllegalArgumentException.class,
                () -> new IndexDescriptor(indexId, classId, IndexKind.FULL_TEXT,
                        List.of(first, second), TokenizerId.of("tokenizer")));
    }

    @Test
    void catalogRejectsDuplicateStructuralIds() {
        ClassId classId = ClassId.of(1);
        IndexDescriptor first = new IndexDescriptor(
                IndexId.of(1), classId, IndexKind.SINGLE_FIELD, List.of(FieldId.of(1)), null);
        IndexDescriptor duplicate = new IndexDescriptor(
                IndexId.of(1), classId, IndexKind.SINGLE_FIELD, List.of(FieldId.of(2)), null);

        assertThrows(IllegalArgumentException.class,
                () -> new IndexCatalog(List.of(first, duplicate)));
    }

    @Test
    void publicIndexTypesExposeOnlyTheAcceptedDeclarations() {
        assertEquals(
                java.util.Set.of("builder"),
                Arrays.stream(IndexDefinition.class.getDeclaredMethods())
                        .filter(method -> java.lang.reflect.Modifier.isPublic(method.getModifiers()))
                        .map(java.lang.reflect.Method::getName)
                        .collect(Collectors.toUnmodifiableSet()));
        assertEquals(
                java.util.Set.of("singleField", "composite", "fullText", "build"),
                Arrays.stream(IndexDefinition.Builder.class.getDeclaredMethods())
                        .filter(method -> java.lang.reflect.Modifier.isPublic(method.getModifiers()))
                        .map(java.lang.reflect.Method::getName)
                        .collect(Collectors.toUnmodifiableSet()));
        assertEquals(
                java.util.Set.of("all", "forClass", "find"),
                Arrays.stream(IndexCatalog.class.getDeclaredMethods())
                        .filter(method -> java.lang.reflect.Modifier.isPublic(method.getModifiers()))
                        .map(java.lang.reflect.Method::getName)
                        .collect(Collectors.toUnmodifiableSet()));
    }

    @Test
    void extensionInterfacesRetainTheAcceptedSurface() {
        assertEquals(
                java.util.Set.of("id", "tokenize"),
                Arrays.stream(Tokenizer.class.getDeclaredMethods())
                        .map(java.lang.reflect.Method::getName)
                        .collect(Collectors.toUnmodifiableSet()));
        assertEquals(
                java.util.Set.of("define", "drop"),
                Arrays.stream(IndexRegistry.class.getDeclaredMethods())
                        .map(java.lang.reflect.Method::getName)
                        .collect(Collectors.toUnmodifiableSet()));
        assertEquals(
                List.of(IndexKind.SINGLE_FIELD, IndexKind.COMPOSITE, IndexKind.FULL_TEXT),
                Arrays.asList(IndexKind.values()));
        assertTrue(TOKENIZER.tokenize("value").equals(List.of("value")));
        assertThrows(IllegalArgumentException.class, () -> TOKENIZER.tokenize(null));
    }

    private record Model(String name, int rank) {}
}
