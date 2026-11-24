# Core Reflection and API-Mediated Module Opening

Records hydrate through their canonical constructors and POJOs through no-arg construction followed by field writes using core reflection. Model modules open private-state packages to the public API module, which delegates the opening to the internal hydration module with `Module.addOpens`; this preserves JPMS encapsulation without `--add-opens`, `Unsafe`, or reverse module dependencies.
