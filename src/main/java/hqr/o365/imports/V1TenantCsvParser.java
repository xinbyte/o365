package hqr.o365.imports;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import hqr.o365.config.SecretCryptoService;
import hqr.o365.graph.GraphException;
import hqr.o365.graph.GraphInputValidator;

/**
 * Parser for the CSV produced by O365 v1's "Export apps" action.
 *
 * <p>v1 writes {@code export_app_info.csv} in GB2312 with the header
 * {@code userid,password,tenantid,appid,secretid,remarks}. The password column
 * is deliberately ignored by v2; only tenant/app credentials are migrated.</p>
 */
public final class V1TenantCsvParser {

    public static final int MAX_BYTES = 2 * 1024 * 1024;
    public static final int MAX_ROWS = 5000;
    private static final int MAX_SECRET_LENGTH = 1024;
    private static final int MAX_REMARKS_LENGTH = 255;
    private static final int MAX_USER_ID_LENGTH = 255;

    private V1TenantCsvParser() {
    }

    public static ParseResult parse(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new GraphException(400, "INVALID_V1_IMPORT", "The uploaded CSV file is empty");
        }
        if (bytes.length > MAX_BYTES) {
            throw new GraphException(400, "INVALID_V1_IMPORT", "The CSV file exceeds the 2 MB limit");
        }

        Decoded decoded = decode(bytes);
        List<Row> rows = new ArrayList<Row>();
        Map<String, Integer> columns = null;
        boolean firstContentLine = true;
        int totalRows = 0;

        try (BufferedReader reader = new BufferedReader(new StringReader(decoded.text))) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;

                List<String> fields;
                try {
                    fields = parseCsvLine(line);
                } catch (IllegalArgumentException ex) {
                    rows.add(Row.invalid(lineNumber, "Malformed CSV row: " + ex.getMessage()));
                    continue;
                }

                if (firstContentLine) {
                    Map<String, Integer> header = headerColumns(fields);
                    if (header != null) {
                        columns = header;
                        firstContentLine = false;
                        continue;
                    }
                    firstContentLine = false;
                }

                if (totalRows >= MAX_ROWS) {
                    throw new GraphException(400, "INVALID_V1_IMPORT",
                            "The CSV contains more than " + MAX_ROWS + " rows");
                }
                totalRows++;
                rows.add(parseRow(lineNumber, fields, columns));
            }
        } catch (IOException ex) {
            throw new GraphException(400, "INVALID_V1_IMPORT", "Unable to read the CSV file");
        }

        if (rows.isEmpty()) {
            throw new GraphException(400, "INVALID_V1_IMPORT", "The CSV contains no data rows");
        }
        return new ParseResult(decoded.encoding, totalRows, rows);
    }

    private static Row parseRow(int lineNumber, List<String> fields, Map<String, Integer> columns) {
        if (columns != null) {
            String userId = value(fields, columns, "userid");
            String tenantId = value(fields, columns, "tenantid");
            String appId = value(fields, columns, "appid");
            String secretId = value(fields, columns, "secretid");
            String remarks = value(fields, columns, "remarks");
            if (columns.containsKey("remarks")) {
                int remarksIndex = columns.get("remarks");
                if (remarksIndex >= 0 && remarksIndex < fields.size() - 1) {
                    // Old exports do not quote fields. Preserve commas that belong
                    // to an unquoted remarks value.
                    remarks = joinFrom(fields, remarksIndex);
                }
            }
            return validate(lineNumber, userId, tenantId, appId, secretId, remarks);
        }

        if (fields.size() < 5) {
            return Row.invalid(lineNumber, "Expected at least 5 columns: userid,password,tenantid,appid,secretid");
        }
        String userId = fields.get(0);
        String tenantId = fields.get(2);
        String appId = fields.get(3);
        String secretId = fields.get(4);
        String remarks = fields.size() > 5 ? joinFrom(fields, 5) : "";
        return validate(lineNumber, userId, tenantId, appId, secretId, remarks);
    }

    private static Row validate(int lineNumber, String userId, String tenantId, String appId,
                                String secretId, String remarks) {
        String cleanUserId = trim(userId);
        String cleanTenantId = trim(tenantId);
        String cleanAppId = trim(appId);
        String cleanSecret = trim(secretId);
        String cleanRemarks = trim(remarks);

        if (cleanTenantId.isEmpty()) {
            return Row.invalid(lineNumber, "tenantid is required");
        }
        if (cleanAppId.isEmpty()) {
            return Row.invalid(lineNumber, "appid is required");
        }
        if (cleanSecret.isEmpty()) {
            return Row.invalid(lineNumber, "secretid is required");
        }
        if (cleanSecret.length() > MAX_SECRET_LENGTH) {
            return Row.invalid(lineNumber, "secretid is longer than " + MAX_SECRET_LENGTH + " characters");
        }
        if (cleanSecret.startsWith(SecretCryptoService.DATA_PREFIX)) {
            return Row.invalid(lineNumber, "secretid contains a v2 encrypted value, not a v1 plaintext secret");
        }
        if (cleanUserId.length() > MAX_USER_ID_LENGTH) {
            return Row.invalid(lineNumber, "userid is longer than " + MAX_USER_ID_LENGTH + " characters");
        }
        try {
            cleanTenantId = GraphInputValidator.validateTenantId(cleanTenantId);
            cleanAppId = GraphInputValidator.validateUuid(cleanAppId, "appId");
        } catch (GraphException ex) {
            return Row.invalid(lineNumber, ex.getMessage());
        }
        if (cleanRemarks.length() > MAX_REMARKS_LENGTH) {
            cleanRemarks = cleanRemarks.substring(0, MAX_REMARKS_LENGTH);
        }
        return Row.valid(lineNumber, cleanUserId, cleanTenantId, cleanAppId, cleanSecret, cleanRemarks);
    }

    private static String value(List<String> fields, Map<String, Integer> columns, String name) {
        Integer index = columns.get(name);
        if (index == null || index < 0 || index >= fields.size()) return "";
        return fields.get(index);
    }

    private static String joinFrom(List<String> fields, int start) {
        if (start >= fields.size()) return "";
        StringBuilder result = new StringBuilder();
        for (int i = start; i < fields.size(); i++) {
            if (result.length() > 0) result.append(',');
            result.append(fields.get(i));
        }
        return result.toString();
    }

    private static Map<String, Integer> headerColumns(List<String> fields) {
        Map<String, Integer> columns = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < fields.size(); i++) {
            String key = normalizeHeader(fields.get(i));
            if (key.isEmpty()) continue;
            if (key.equals("userid") || key.equals("user")
                    || key.equals("tenantid") || key.equals("tenant")
                    || key.equals("appid") || key.equals("applicationid")
                    || key.equals("secretid") || key.equals("secret")
                    || key.equals("remarks") || key.equals("remark")) {
                columns.put(canonicalHeader(key), i);
            }
        }
        if (columns.containsKey("tenantid") && columns.containsKey("appid")
                && columns.containsKey("secretid")) {
            return columns;
        }
        return null;
    }

    private static String canonicalHeader(String key) {
        if ("user".equals(key)) return "userid";
        if ("tenant".equals(key)) return "tenantid";
        if ("applicationid".equals(key)) return "appid";
        if ("secret".equals(key)) return "secretid";
        if ("remark".equals(key)) return "remarks";
        return key;
    }

    private static String normalizeHeader(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT)
                .replace("_", "").replace(" ", "").replace("-", "");
    }

    private static List<String> parseCsvLine(String line) {
        List<String> fields = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (ch == ',' && !inQuotes) {
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        if (inQuotes) {
            throw new IllegalArgumentException("unterminated quoted field");
        }
        fields.add(current.toString());
        return fields;
    }

    private static Decoded decode(byte[] bytes) {
        int offset = 0;
        if (bytes.length >= 3 && (bytes[0] & 0xff) == 0xef
                && (bytes[1] & 0xff) == 0xbb && (bytes[2] & 0xff) == 0xbf) {
            offset = 3;
        }
        byte[] payload = offset == 0 ? bytes : java.util.Arrays.copyOfRange(bytes, offset, bytes.length);
        try {
            return new Decoded(decodeStrict(payload, StandardCharsets.UTF_8), "UTF-8");
        } catch (CharacterCodingException ignored) {
            try {
                return new Decoded(decodeStrict(payload, Charset.forName("GB18030")), "GB18030/GB2312");
            } catch (CharacterCodingException ex) {
                throw new GraphException(400, "INVALID_V1_IMPORT",
                        "The CSV is neither valid UTF-8 nor GB18030/GB2312");
            }
        }
    }

    private static String decodeStrict(byte[] bytes, Charset charset) throws CharacterCodingException {
        return charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString();
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    public static final class ParseResult {
        public final String encoding;
        public final int totalRows;
        public final List<Row> rows;

        private ParseResult(String encoding, int totalRows, List<Row> rows) {
            this.encoding = encoding;
            this.totalRows = totalRows;
            this.rows = Collections.unmodifiableList(rows);
        }
    }

    public static final class Row {
        public final int line;
        public final String userId;
        public final String tenantId;
        public final String appId;
        public final String secretId;
        public final String remarks;
        public final String error;

        private Row(int line, String userId, String tenantId, String appId,
                    String secretId, String remarks, String error) {
            this.line = line;
            this.userId = userId;
            this.tenantId = tenantId;
            this.appId = appId;
            this.secretId = secretId;
            this.remarks = remarks;
            this.error = error;
        }

        private static Row valid(int line, String userId, String tenantId, String appId,
                                 String secretId, String remarks) {
            return new Row(line, userId, tenantId, appId, secretId, remarks, null);
        }

        private static Row invalid(int line, String error) {
            return new Row(line, "", "", "", "", "", error);
        }
    }

    private static final class Decoded {
        private final String text;
        private final String encoding;

        private Decoded(String text, String encoding) {
            this.text = text;
            this.encoding = encoding;
        }
    }
}
