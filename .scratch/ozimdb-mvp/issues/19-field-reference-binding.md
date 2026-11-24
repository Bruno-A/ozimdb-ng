# Field Reference Binding

Type: grilling
Status: open
Blocked by: 05, 07

## Question

Following [Query API Spike](07-query-api-spike.md) and [Schema Compatibility Matrix](05-schema-compatibility-matrix.md), how should an inline query Field Reference bind to registered Class IDs and Field IDs so it remains correct across class, package, and field renames, inheritance, overloaded or derived accessors, and schema evolution, and at what point should ambiguous or missing bindings fail?
