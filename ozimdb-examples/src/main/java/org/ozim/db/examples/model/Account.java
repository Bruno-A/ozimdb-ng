package org.ozim.db.examples.model;

/**
 * A record model whose components are all persisted.
 *
 * <p>Every component of a record must be persisted, so the schema definition
 * selects each component explicitly.</p>
 *
 * @param owner the account owner
 * @param balance the account balance
 */
public record Account(String owner, long balance) {
}
