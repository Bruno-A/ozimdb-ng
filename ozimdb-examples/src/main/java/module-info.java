module ozimdb.examples {
    requires ozimdb;

    exports org.ozim.db.examples;
    exports org.ozim.db.examples.model;

    opens org.ozim.db.examples to ozimdb.api;
    opens org.ozim.db.examples.model to ozimdb.api;
}
