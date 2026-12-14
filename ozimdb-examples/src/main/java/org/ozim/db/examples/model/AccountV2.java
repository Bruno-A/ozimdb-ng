package org.ozim.db.examples.model;

/**
 * Version 2 of the account model: the balance is narrowed from
 * {@code long} to {@code int}.
 *
 * <p>Version 2 is bound to the same Class ID as {@link Account}; the explicit
 * migration path published with this declaration transforms stored version 1
 * balances (with an exact-range check) instead of guessing a conversion.</p>
 *
 * @param owner the account owner
 * @param balance the account balance in whole units, fitting an {@code int}
 */
public record AccountV2(String owner, int balance) {
}
