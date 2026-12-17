package blockchain.body;

/**
 * Body that refers to a logical block target.
 *
 * Canonical rules:
 * - external target: login + forkNumber + blockNumber + blockHash;
 * - own EDIT target: blockNumber + blockHash only;
 * - logical identity NEVER includes forkNumber: login + blockNumber + blockHash;
 * - forkNumber is informational/historical only and must be in 1..999.
 */
public interface BodyHasTarget {
    /** Target login; null for own-chain compact EDIT targets. */
    default String toLogin() { return null; }

    /** Historical fork number recorded by the author; null for compact EDIT targets. */
    default Integer toForkNumber() { return null; }

    /** Runtime-only physical blockchain cache; never serialized in canonical targets. */
    @Deprecated
    default String toBchName() { return null; }

    Integer toBlockGlobalNumber();
    byte[] toBlockHashBytes();
}
