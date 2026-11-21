package hqr.o365.config;

/**
 * Thrown when an operation requires decrypting or encrypting stored secrets
 * before an administrator has signed in to unlock the DEK after restart.
 */
public class VaultLockedException extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    public VaultLockedException(String message) {
        super(message);
    }
}
