package hqr.o365.api;

import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Microsoft Graph skuPartNumber mapping from the official licensing reference.
 * The resource is generated from:
 * https://learn.microsoft.com/entra/identity/users/licensing-service-plan-reference
 */
final class LicenseNameCatalog {

    private static final Map<String, String> NAMES = load();
    private static final Map<String, String> ID_NAMES = idNames();

    private LicenseNameCatalog() {
    }

    static String name(String partNumber, String fallback) {
        if (partNumber == null || partNumber.isEmpty()) return fallback == null ? "" : fallback;
        String name = NAMES.get(partNumber);
        return name == null || name.isEmpty() ? (fallback == null ? partNumber : fallback) : name;
    }

    static String nameById(String skuId, String fallback) {
        if (skuId == null || skuId.isEmpty()) return fallback == null ? "" : fallback;
        String name = ID_NAMES.get(skuId.toLowerCase(java.util.Locale.ROOT));
        return name == null || name.isEmpty() ? (fallback == null ? skuId : fallback) : name;
    }

    static String codeById(String skuId, String fallback) {
        if (skuId == null || skuId.isEmpty()) return fallback == null ? "" : fallback;
        if ("8fc2205d-4e51-4401-97f0-5c89ef1aafbb".equalsIgnoreCase(skuId)) return "E3";
        return fallback == null ? skuId : fallback;
    }

    private static Map<String, String> idNames() {
        Map<String, String> names = new LinkedHashMap<String, String>();
        names.put("8fc2205d-4e51-4401-97f0-5c89ef1aafbb", "Office 365 E3 for students");
        return Collections.unmodifiableMap(names);
    }

    static String code(String partNumber) {
        if (partNumber == null || partNumber.isEmpty()) return "";
        if ("ENTERPRISEPACK".equalsIgnoreCase(partNumber)) return "E3";
        if ("ENTERPRISEPREMIUM".equalsIgnoreCase(partNumber)) return "E5";
        if ("DEVELOPERPACK_E5".equalsIgnoreCase(partNumber)) return "E5";
        if ("SPE_E3".equalsIgnoreCase(partNumber)) return "E3";
        if ("SPE_E5".equalsIgnoreCase(partNumber)) return "E5";
        if ("SPE_F1".equalsIgnoreCase(partNumber)) return "F3";
        if ("STANDARDPACK".equalsIgnoreCase(partNumber)) return "E1";
        if ("STANDARDWOFFPACK".equalsIgnoreCase(partNumber)
                || partNumber.startsWith("STANDARDWOFFPACK_")) return "A1";
        if (partNumber.startsWith("M365EDU_A1")) return "A1";
        if (partNumber.startsWith("M365EDU_A3")) return "A3";
        if (partNumber.startsWith("M365EDU_A5")) return "A5";
        return partNumber;
    }

    private static Map<String, String> load() {
        try (InputStream in = LicenseNameCatalog.class.getResourceAsStream("/license-names.json")) {
            if (in == null) return Collections.emptyMap();
            Map<String, String> values = new ObjectMapper().readValue(
                    in, new TypeReference<Map<String, String>>() {});
            return Collections.unmodifiableMap(new LinkedHashMap<String, String>(values));
        } catch (Exception ignored) {
            return Collections.emptyMap();
        }
    }
}
