# Query API Spike

Type: prototype
Status: resolved
Blocked by:

## Question

What minimal Java query API best demonstrates ergonomic field references, composable predicates, logical combinators, sorting, pagination, and materialized snapshot-consistent results without code generation or a text query language?

## Answer

Accepted by Bruno on 2026-11-24.

Use an **immutable, snapshot-bound fluent query API with inline typed field references**:

```java
List<Person> matches = transaction.query(Person.class)
        .where(field(Person::name).eq("Ada")
                .or(field(Person::age).ge(80))
                .and(Predicate.not(field(Person::city).isNull())))
        .orderBy(field(Person::name).desc(), field(Person::id).asc())
        .offset(10)
        .limit(25)
        .list();
```

The validated API shape is:

1. `field(T::accessor)` creates a typed field reference without per-entity declarations, code generation, or textual property names.
2. Field references provide `eq`, `ne`, `gt`, `ge`, `lt`, `le`, `isNull`, and `isNotNull`.
3. Predicates compose through `and`, `or`, and `not`, preserving explicit grouping.
4. Field references provide `asc` and `desc` sort keys. Multiple keys form a lexicographic ordering; nulls sort first ascending and last descending.
5. `ReadTransaction.query(Class<T>)` returns an immutable `Query<T>` pinned to that transaction's Read Snapshot.
6. `where` calls combine with `AND`; `orderBy` calls append keys; `offset` and `limit` apply after filtering and sorting.
7. `list()` eagerly evaluates the query and returns an unmodifiable materialized list. The list remains valid after later commits and after the read transaction closes.

Artifact: `prototypes/query-api-spike/` at commit `7e3e12e31cb4d176bada7efd2f101f73f2998b37` on `prototype/query-api-spike`. Run `./prototypes/query-api-spike/run.sh` on that branch.

Verified on OpenJDK `17.0.21.1`, compiled with `--release 17`; `javac -Xlint:all` reports no warnings.

This resolves the API-shape question only. It does not resolve planner or index selection, full-text query behavior, module naming, or public API compatibility guarantees. The prototype extracts accessor names from serialized lambdas for display only; production identity now follows [Field Reference Binding](19-field-reference-binding.md), and its hybrid null behavior is superseded by [Null Predicate Semantics](20-null-predicate-semantics.md).
