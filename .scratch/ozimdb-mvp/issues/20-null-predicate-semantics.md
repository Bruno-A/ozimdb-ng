# Null Predicate Semantics

Type: grilling
Status: open
Blocked by: 07

## Question

Following [Query API Spike](07-query-api-spike.md), what truth semantics should equality, inequality, range, `AND`, `OR`, and `NOT` follow when field values or comparison operands are null, and how should those semantics affect index matching, residual filters, and scan fallback?
