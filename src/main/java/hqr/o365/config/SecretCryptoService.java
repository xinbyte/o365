package hqr.o365.config;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/**
 * Envelope encryption service (DEK + PBKDF2-derived KEK).
 *
 * - A random 256-bit Data Encryption Key (DEK) encrypts all stored tenant secrets
 *   and sensitive system settings using AES-256-GCM ("enc:v1:...").
 * - The DEK is never persisted in plaintext; instead it is wrapped ("dek:v1:...")
 *   using a Key Encryption Key (KEK) derived from an administrator's password via
 *   PBKDF2WithHmacSHA256.
 * - On restart, the vault starts locked until an administrator authenticates,
 *   unwrapping the DEK into memory. Password changes atomically re-wrap the DEK.
 */
@Component
public class SecretCryptoService {

    public static final String DATA_PREFIX = "enc:v1:";
    public static final String DEK_PREFIX = "dek:v1:";
    private static final int KEY_BYTES = 32;
    private static final int IV_LENGTH = 12;
    private static final int SALT_LENGTH = 16;
    private static final int TAG_BITS = 128;
    private static final int PBKDF2_ITERATIONS = 310_000;

    private static final Set<String> SENSITIVE_SETTINGS = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
            "WX_CALLBACK_TOKEN",
            "WX_CORPSECRET",
            "WX_CALLBACK_AESKEY",
            "CF_AUTH_KEY",
            "CF_AUTH_EMAIL"
    )));

    private static volatile SecretCryptoService INSTANCE;

    private final SecureRandom secureRandom = new SecureRandom();
    private volatile SecretKeySpec activeDek;

    public SecretCryptoService() {
        INSTANCE = this;
    }

    public static SecretCryptoService getInstance() {
        return INSTANCE;
    }

    public static boolean isSensitiveSettingKey(String key) {
        return key != null && SENSITIVE_SETTINGS.contains(key);
    }

    public boolean isUnlocked() {
        return activeDek != null;
    }

    public void lock() {
        this.activeDek = null;
    }

    public boolean isEncrypted(String value) {
        return value != null && value.startsWith(DATA_PREFIX);
    }

    /**
     * Generates a fresh 256-bit DEK in memory and returns its wrapped form
     * encrypted under the supplied administrator password.
     */
    public synchronized String initializeAndWrap(String adminPassword) {
        if (this.activeDek != null) {
            throw new IllegalStateException("Encryption vault already has an active DEK");
        }
        byte[] rawDek = new byte[KEY_BYTES];
        secureRandom.nextBytes(rawDek);
        this.activeDek = new SecretKeySpec(rawDek, "AES");
        return wrapRawDek(rawDek, adminPassword);
    }

    /**
     * Wraps the currently unlocked in-memory DEK for a new or updated admin password.
     */
    public synchronized String wrapCurrentDek(String adminPassword) {
        SecretKeySpec dek = requireDek();
        return wrapRawDek(dek.getEncoded(), adminPassword);
    }

    /**
     * Unwraps a stored DEK using the administrator's password and loads it into memory.
     */
    public synchronized void unlockWithPassword(String wrappedDek, String adminPassword) {
        byte[] rawDek = unwrapRawDek(wrappedDek, adminPassword);
        if (rawDek.length != KEY_BYTES) {
            throw new IllegalStateException("Invalid DEK length");
        }
        this.activeDek = new SecretKeySpec(rawDek, "AES");
    }

    /**
     * Atomically re-wraps an existing wrapped DEK from oldPassword to newPassword.
     */
    public synchronized String rewrapDek(String existingWrappedDek, String oldPassword, String newPassword) {
        byte[] rawDek = unwrapRawDek(existingWrappedDek, oldPassword);
        this.activeDek = new SecretKeySpec(rawDek, "AES");
        return wrapRawDek(rawDek, newPassword);
    }

    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            return plaintext;
        }
        if (isEncrypted(plaintext)) {
            return plaintext;
        }
        SecretKeySpec dek = requireDek();
        return DATA_PREFIX + aesGcmEncrypt(dek, plaintext.getBytes(StandardCharsets.UTF_8));
    }

    public String decrypt(String stored) {
        if (stored == null || stored.isEmpty()) {
            return stored;
        }
        if (!isEncrypted(stored)) {
            // Backward compatibility for legacy plaintext values prior to first admin unlock migration.
            return stored;
        }
        SecretKeySpec dek = requireDek();
        byte[] plain = aesGcmDecrypt(dek, stored.substring(DATA_PREFIX.length()));
        return new String(plain, StandardCharsets.UTF_8);
    }

    private SecretKeySpec requireDek() {
        SecretKeySpec dek = this.activeDek;
        if (dek == null) {
            throw new VaultLockedException("Encryption vault is locked. An administrator must sign in to unlock it.");
        }
        return dek;
    }

    private String wrapRawDek(byte[] rawDek, String password) {
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("Password is required to wrap DEK");
        }
        if (rawDek == null || rawDek.length != KEY_BYTES) {
            throw new IllegalArgumentException("Invalid DEK length");
        }
        byte[] salt = new byte[SALT_LENGTH];
        secureRandom.nextBytes(salt);
        SecretKeySpec kek = deriveKek(password, salt);
        String wrappedPayload = aesGcmEncrypt(kek, rawDek);
        return DEK_PREFIX + Base64.getEncoder().encodeToString(salt) + ":" + wrappedPayload;
    }

    private byte[] unwrapRawDek(String wrappedDek, String password) {
        if (wrappedDek == null || !wrappedDek.startsWith(DEK_PREFIX)) {
            throw new IllegalStateException("Invalid wrapped DEK format");
        }
        String rest = wrappedDek.substring(DEK_PREFIX.length());
        int sep = rest.indexOf(':');
        if (sep <= 0 || sep == rest.length() - 1) {
            throw new IllegalStateException("Malformed wrapped DEK payload");
        }
        byte[] salt = Base64.getDecoder().decode(rest.substring(0, sep));
        String cipherPayload = rest.substring(sep + 1);
        SecretKeySpec kek = deriveKek(password, salt);
        return aesGcmDecrypt(kek, cipherPayload);
    }

    private SecretKeySpec deriveKek(String password, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BYTES * 8);
            try {
                SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
                byte[] keyBytes = factory.generateSecret(spec).getEncoded();
                return new SecretKeySpec(keyBytes, "AES");
            } finally {
                spec.clearPassword();
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to derive KEK", ex);
        }
    }

    private String aesGcmEncrypt(SecretKeySpec key, byte[] plaintext) {
        try {
            byte[] iv = new byte[IV_LENGTH];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext);
            byte[] combined = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);
            return Base64.getEncoder().encodeToString(combined);
        } catch (Exception ex) {
            throw new IllegalStateException("AES-GCM encryption failed", ex);
        }
    }

    private byte[] aesGcmDecrypt(SecretKeySpec key, String base64Combined) {
        try {
            byte[] combined = Base64.getDecoder().decode(base64Combined);
            if (combined.length <= IV_LENGTH) {
                throw new IllegalStateException("Corrupted encrypted payload");
            }
            byte[] iv = Arrays.copyOfRange(combined, 0, IV_LENGTH);
            byte[] ciphertext = Arrays.copyOfRange(combined, IV_LENGTH, combined.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return cipher.doFinal(ciphertext);
        } catch (Exception ex) {
            throw new IllegalStateException("AES-GCM decryption failed", ex);
        }
    }
}
