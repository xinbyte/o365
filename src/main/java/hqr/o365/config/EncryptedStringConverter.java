package hqr.o365.config;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Transparently encrypts sensitive entity columns at rest using SecretCryptoService.
 * When the vault is locked (after restart before an admin logs in), reads preserve
 * the "enc:v1:..." ciphertext so non-secret metadata queries do not fail, while any
 * caller actually consuming the secret must decrypt it via SecretCryptoService.
 */
@Converter
public class EncryptedStringConverter implements AttributeConverter<String, String> {

    @Override
    public String convertToDatabaseColumn(String attribute) {
        if (attribute == null || attribute.isEmpty()) {
            return attribute;
        }
        SecretCryptoService crypto = SecretCryptoService.getInstance();
        if (crypto == null || crypto.isEncrypted(attribute)) {
            return attribute;
        }
        return crypto.encrypt(attribute);
    }

    @Override
    public String convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.isEmpty()) {
            return dbData;
        }
        SecretCryptoService crypto = SecretCryptoService.getInstance();
        if (crypto == null || !crypto.isUnlocked()) {
            return dbData;
        }
        return crypto.decrypt(dbData);
    }
}
