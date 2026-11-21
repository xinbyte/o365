package hqr.o365.imports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class V1TenantCsvParserTest {

    @Test
    void parsesUtf8CsvAndPreservesCommaInRemarks() {
        String csv = "userid,password,tenantid,appid,secretid,remarks\r\n"
                + "admin@contoso.com,ignored,8f6fff21-9cff-4a80-84b7-4fdb47121ea7,"
                + "607da27c-18cb-49b5-b953-4632e9d80c5b,secret-value,Contoso, production\r\n";

        V1TenantCsvParser.ParseResult result = V1TenantCsvParser.parse(csv.getBytes(StandardCharsets.UTF_8));

        assertEquals("UTF-8", result.encoding);
        assertEquals(1, result.totalRows);
        V1TenantCsvParser.Row row = result.rows.get(0);
        assertNull(row.error);
        assertEquals("admin@contoso.com", row.userId);
        assertEquals("8f6fff21-9cff-4a80-84b7-4fdb47121ea7", row.tenantId);
        assertEquals("607da27c-18cb-49b5-b953-4632e9d80c5b", row.appId);
        assertEquals("secret-value", row.secretId);
        assertEquals("Contoso, production", row.remarks);
    }

    @Test
    void parsesGb18030V1ExportWithQuotedFields() {
        String csv = "userid,password,tenantid,appid,secretid,remarks\n"
                + "admin@contoso.com,ignored,8f6fff21-9cff-4a80-84b7-4fdb47121ea7,"
                + "607da27c-18cb-49b5-b953-4632e9d80c5b,secret-value,\"生产租户, 主租户\"\n";
        byte[] bytes = csv.getBytes(Charset.forName("GB18030"));

        V1TenantCsvParser.ParseResult result = V1TenantCsvParser.parse(bytes);

        assertEquals("GB18030/GB2312", result.encoding);
        assertEquals("生产租户, 主租户", result.rows.get(0).remarks);
    }

    @Test
    void acceptsReorderedAndAliasedHeader() {
        String csv = "tenant_id,app_id,secret,user_id,remarks\n"
                + "8f6fff21-9cff-4a80-84b7-4fdb47121ea7,"
                + "607da27c-18cb-49b5-b953-4632e9d80c5b,secret-value,admin@contoso.com,Main\n";

        V1TenantCsvParser.ParseResult result = V1TenantCsvParser.parse(csv.getBytes(StandardCharsets.UTF_8));

        V1TenantCsvParser.Row row = result.rows.get(0);
        assertNull(row.error);
        assertEquals("8f6fff21-9cff-4a80-84b7-4fdb47121ea7", row.tenantId);
        assertEquals("admin@contoso.com", row.userId);
        assertEquals("Main", row.remarks);
    }

    @Test
    void marksInvalidIdentifiersWithoutDroppingTheRow() {
        String csv = "userid,password,tenantid,appid,secretid,remarks\n"
                + ",,not-a-tenant,not-an-app,secret-value,broken\n"
                + ",,8f6fff21-9cff-4a80-84b7-4fdb47121ea7,"
                + "607da27c-18cb-49b5-b953-4632e9d80c5b,enc:v1:not-v1,broken\n";

        V1TenantCsvParser.ParseResult result = V1TenantCsvParser.parse(csv.getBytes(StandardCharsets.UTF_8));

        assertEquals(2, result.rows.size());
        assertNotNull(result.rows.get(0).error);
        assertNotNull(result.rows.get(1).error);
        assertTrue(result.rows.get(0).error.contains("tenantId"));
        assertTrue(result.rows.get(1).error.contains("v2 encrypted"));
    }
}
