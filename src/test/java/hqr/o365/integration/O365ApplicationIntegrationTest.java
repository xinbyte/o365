package hqr.o365.integration;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Date;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import hqr.o365.api.JobService;
import hqr.o365.config.SecretCryptoService;
import hqr.o365.config.VaultLockedException;
import hqr.o365.dao.TaInviteInfoRepo;
import hqr.o365.dao.TaJobRepo;
import hqr.o365.domain.TaInviteInfo;
import hqr.o365.domain.TaJob;
import hqr.o365.service.CreateOfficeUserByInviteCd;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:o365inttest;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class O365ApplicationIntegrationTest {

    private static final String ORIGIN = "http://localhost";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JobService jobService;

    @Autowired
    private TaJobRepo jobRepo;

    @Autowired
    private TaInviteInfoRepo inviteRepo;

    @Autowired
    private CreateOfficeUserByInviteCd inviteRedeemService;

    @Autowired
    private SecretCryptoService crypto;

    @Test
    @Order(1)
    void unauthenticatedApiRequestIsRejectedWith401Unauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/tenants").header("Origin", ORIGIN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code", is("UNAUTHORIZED")));
    }

    @Test
    @Order(2)
    void setupLoginPasswordStepUpAndRbacFlow() throws Exception {
        // 1. Setup available initially
        mockMvc.perform(get("/api/v1/auth/setup").header("Origin", ORIGIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.available", is(true)));

        // 2. Setup with short password succeeds per project decision
        mockMvc.perform(post("/api/v1/auth/setup")
                        .header("Origin", ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok", is(true)));

        // 3. Duplicate setup is closed
        mockMvc.perform(post("/api/v1/auth/setup")
                        .header("Origin", ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin2\",\"password\":\"1234\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code", is("SETUP_CLOSED")));

        // 4. Login as admin unlocks vault
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .header("Origin", ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vaultUnlocked", is(true)))
                .andReturn();
        MockHttpSession adminSession = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertNotNull(adminSession);

        // 5. Wrong current password returns 401 INVALID_CREDENTIALS
        mockMvc.perform(post("/api/v1/auth/password")
                        .session(adminSession)
                        .header("Origin", ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"wrong\",\"newPassword\":\"5678\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code", is("INVALID_CREDENTIALS")));

        // 6. Change password to 5678 succeeds
        mockMvc.perform(post("/api/v1/auth/password")
                        .session(adminSession)
                        .header("Origin", ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"1234\",\"newPassword\":\"5678\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok", is(true)));

        // 7. High-risk endpoint requires step-up
        mockMvc.perform(post("/api/v1/platform/users")
                        .session(adminSession)
                        .header("Origin", ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"viewer1\",\"password\":\"abcd\",\"role\":\"VIEWER\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code", is("STEP_UP_REQUIRED")));

        // 8. Wrong step-up password returns 401 REAUTH_FAILED
        mockMvc.perform(post("/api/v1/auth/step-up")
                        .session(adminSession)
                        .header("Origin", ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code", is("REAUTH_FAILED")));

        // 9. Valid step-up allows creating VIEWER user
        mockMvc.perform(post("/api/v1/auth/step-up")
                        .session(adminSession)
                        .header("Origin", ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"5678\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/platform/users")
                        .session(adminSession)
                        .header("Origin", ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"viewer1\",\"password\":\"abcd\",\"role\":\"VIEWER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username", is("viewer1")))
                .andExpect(jsonPath("$.data.role", is("VIEWER")));

        // 10. VIEWER RBAC: can read tenants/usage, forbidden on write/admin endpoints
        MvcResult viewerLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .header("Origin", ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"viewer1\",\"password\":\"abcd\"}"))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession viewerSession = (MockHttpSession) viewerLogin.getRequest().getSession(false);

        mockMvc.perform(get("/api/v1/tenants").session(viewerSession).header("Origin", ORIGIN))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/overview/usage").session(viewerSession).header("Origin", ORIGIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.scope", is("portfolio")));
        mockMvc.perform(post("/api/v1/tenants")
                        .session(viewerSession)
                        .header("Origin", ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/platform/users")
                        .session(viewerSession)
                        .header("Origin", ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @Order(3)
    void jobServiceRecoversInterruptedJobsAndCancelsQueuedJob() {
        TaJob running = new TaJob();
        running.setId("job-running-1");
        running.setType("user.sync");
        running.setTenantId("1");
        running.setStatus("RUNNING");
        running.setCreatedAt(new Date());
        jobRepo.save(running);

        TaJob queued = new TaJob();
        queued.setId("job-queued-1");
        queued.setType("user.sync");
        queued.setTenantId("1");
        queued.setStatus("QUEUED");
        queued.setCreatedAt(new Date());
        jobRepo.save(queued);

        TaJob succeeded = new TaJob();
        succeeded.setId("job-done-1");
        succeeded.setType("user.sync");
        succeeded.setTenantId("1");
        succeeded.setStatus("SUCCEEDED");
        succeeded.setCreatedAt(new Date());
        jobRepo.save(succeeded);

        jobService.recoverInterruptedJobs();

        TaJob recoveredRunning = jobRepo.findById("job-running-1").orElseThrow();
        assertEquals("FAILED", recoveredRunning.getStatus());
        assertEquals("Interrupted by server restart", recoveredRunning.getError());
        assertNotNull(recoveredRunning.getFinishedAt());

        TaJob recoveredQueued = jobRepo.findById("job-queued-1").orElseThrow();
        assertEquals("FAILED", recoveredQueued.getStatus());

        assertEquals("SUCCEEDED", jobRepo.findById("job-done-1").orElseThrow().getStatus());

        // Cancel a queued job directly
        TaJob cancelTarget = new TaJob();
        cancelTarget.setId("job-cancel-1");
        cancelTarget.setType("user.sync");
        cancelTarget.setTenantId("1");
        cancelTarget.setStatus("QUEUED");
        cancelTarget.setCreatedAt(new Date());
        jobRepo.save(cancelTarget);

        assertTrue(jobService.cancel("job-cancel-1"));
        assertEquals("CANCELLED", jobRepo.findById("job-cancel-1").orElseThrow().getStatus());
        assertFalse(jobService.cancel("job-cancel-1"));
    }

    @Test
    @Order(4)
    void publicInviteStatusAndVaultLockedProtectionDoNotConsumeInvite() throws Exception {
        mockMvc.perform(get("/api/v1/invitations/register/NONEXISTENT999").header("Origin", ORIGIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.valid", is(false)));

        TaInviteInfo invite = new TaInviteInfo();
        invite.setInviteId("INV-TEST-2026");
        invite.setInviteStatus("1");
        invite.setSeqNo(1);
        invite.setStartDt(new Date(System.currentTimeMillis() - 60_000L));
        invite.setEndDt(new Date(System.currentTimeMillis() + 3600_000L));
        inviteRepo.save(invite);

        crypto.lock();
        try {
            assertThrows(VaultLockedException.class,
                    () -> inviteRedeemService.createCommonUser("alice", "Alice", "INV-TEST-2026", "pass1234"));
            assertEquals("1", inviteRepo.findById("INV-TEST-2026").orElseThrow().getInviteStatus());
        } finally {
            crypto.unlockWithPassword(crypto.initializeAndWrap("5678"), "5678");
        }
    }
}
