package com.finconsent;

import static org.junit.jupiter.api.Assertions.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finconsent.dto.Api;
import com.finconsent.entity.*;
import com.finconsent.repository.*;
import com.finconsent.security.WebhookSignature;
import com.finconsent.service.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

/** Opt in with -Dit.db=true; uses TEST_DB_URL or a real PostgreSQL Testcontainer. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfSystemProperty(named = "it.db", matches = "true")
class WorkflowIntegrationTest {
  static PostgreSQLContainer<?> postgres;
  static final String SECRET = "integration-test-secret-at-least-32-characters";

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry r) {
    String url = System.getenv("TEST_DB_URL");
    if (url == null) {
      postgres = new PostgreSQLContainer<>("postgres:17-alpine");
      postgres.start();
      url = postgres.getJdbcUrl();
    }
    final String db = url;
    r.add("spring.datasource.url", () -> db);
    r.add(
        "spring.datasource.username",
        () ->
            System.getenv()
                .getOrDefault(
                    "TEST_DB_USER", postgres == null ? "finconsent" : postgres.getUsername()));
    r.add(
        "spring.datasource.password",
        () ->
            System.getenv()
                .getOrDefault(
                    "TEST_DB_PASSWORD",
                    postgres == null ? "test-password" : postgres.getPassword()));
    r.add("app.jwt-secret", () -> SECRET);
    r.add("app.webhook-secret", () -> SECRET);
    r.add("app.bank-token", () -> SECRET);
    r.add("app.seed-demo", () -> "true");
    r.add("app.demo-password", () -> "TestPassword123!");
  }

  @AfterAll
  static void stop() {
    if (postgres != null) postgres.stop();
  }

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper mapper;
  @Autowired UserRepository users;
  @Autowired ConsentRepository consentRepo;
  @Autowired DataRequestRepository requestRepo;
  @Autowired ConsentService consents;
  @Autowired DataRequestService requests;
  @Autowired WebhookService webhooks;
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate transactions;
  @Autowired JwtEncoder encoder;
  @MockitoBean BankClient bank;
  User customer, lender;

  @BeforeEach
  void actors() {
    customer = users.findByEmail("customer@finconsent.demo").orElseThrow();
    lender = users.findByEmail("lender@finconsent.demo").orElseThrow();
    reset(bank);
  }

  String token(String email) throws Exception {
    String json =
        mvc.perform(
                post("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(mapper.writeValueAsString(new Api.Login(email, "TestPassword123!"))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return mapper.readTree(json).get("token").asText();
  }

  Api.ConsentView active() {
    var c =
        consents.create(
            lender,
            new Api.CreateConsent(
                customer.id,
                "Integration loan",
                Scope.TRANSACTIONS,
                LocalDate.now().minusDays(30),
                LocalDate.now(),
                Instant.now().plusSeconds(3600)));
    return consents.transition(customer, c.id(), ConsentStatus.ACTIVE);
  }

  Api.CreateRequest input(UUID c) {
    return new Api.CreateRequest(
        c, Scope.TRANSACTIONS, LocalDate.now().minusDays(10), LocalDate.now(), Simulation.NONE);
  }

  String event(UUID request, UUID id) throws Exception {
    return mapper.writeValueAsString(new Api.BankEvent(id, request, "DATA_READY", Instant.now()));
  }

  void ready(UUID id) {
    doReturn(
            "{\"requestId\":\""
                + id
                + "\",\"accountId\":\"SYN-TEST\",\"currency\":\"INR\",\"balance\":10.00,\"transactions\":[]}")
        .when(bank)
        .data(id);
  }

  @Test
  void authenticationRolesAndRegistration() throws Exception {
    mvc.perform(get("/api/consents")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/consents").header("Authorization", "Bearer invalid"))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"customer@finconsent.demo\",\"password\":\"incorrect\"}"))
        .andExpect(status().isUnauthorized());
    mvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + token(customer.email)))
        .andExpect(status().isForbidden());
    mvc.perform(
            get("/api/admin/users")
                .header("Authorization", "Bearer " + token("admin@finconsent.demo")))
        .andExpect(status().isOk());
    String registration =
        "{\"email\":\"new-"
            + UUID.randomUUID()
            + "@demo.test\",\"name\":\"New Customer\",\"password\":\"LongPassword123!\"}";
    mvc.perform(
            post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registration))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.role").value("CUSTOMER"))
        .andExpect(jsonPath("$.passwordHash").doesNotExist());
    mvc.perform(
            post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registration.replace("}", ",\"role\":\"ADMIN\"}")))
        .andExpect(status().isBadRequest());
  }

  @Test
  void completeWorkflowThenRevocationBlocksFutureReads() throws Exception {
    var c = active();
    var r = requests.create(lender, UUID.randomUUID().toString(), input(c.id()));
    requests.dispatch(lender, r.id());
    ready(r.id());
    String raw = event(r.id(), UUID.randomUUID());
    mvc.perform(
            post("/api/webhooks/bank")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Bank-Signature", WebhookSignature.sign(raw, SECRET))
                .content(raw))
        .andExpect(status().isOk());
    mvc.perform(
            get("/api/data-requests/" + r.id() + "/data")
                .header("Authorization", "Bearer " + token(lender.email)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accountId").value("SYN-TEST"));
    consents.transition(customer, c.id(), ConsentStatus.REVOKED);
    mvc.perform(
            get("/api/data-requests/" + r.id() + "/data")
                .header("Authorization", "Bearer " + token(lender.email)))
        .andExpect(status().isConflict());
  }

  @Test
  void revocationDuringProcessingDiscardsCallbackPayload() throws Exception {
    var c = active();
    var r = requests.create(lender, UUID.randomUUID().toString(), input(c.id()));
    requests.dispatch(lender, r.id());
    consents.transition(customer, c.id(), ConsentStatus.REVOKED);
    String raw = event(r.id(), UUID.randomUUID());
    assertEquals("processed", webhooks.process(raw.getBytes(UTF_8), WebhookSignature.sign(raw, SECRET)));
    assertEquals(RequestStatus.FAILED, requestRepo.findById(r.id()).orElseThrow().status);
    verify(bank, never()).data(any());
    assertEquals(
        0,
        jdbc.queryForObject(
            "select count(*) from financial_data where request_id=?", Integer.class, r.id()));
  }

  @Test
  void concurrentIdempotencyCreatesOneRow() throws Exception {
    var c = active();
    String key = UUID.randomUUID().toString();
    var in = input(c.id());
    try (var pool = Executors.newFixedThreadPool(4)) {
      List<Callable<UUID>> work = new ArrayList<>();
      for (int i = 0; i < 4; i++) work.add(() -> requests.create(lender, key, in).id());
      var results = pool.invokeAll(work);
      Set<UUID> ids = new HashSet<>();
      for (var f : results) ids.add(f.get(15, TimeUnit.SECONDS));
      assertEquals(1, ids.size());
    }
    assertEquals(
        1,
        jdbc.queryForObject(
            "select count(*) from financial_data_requests where lender_id=? and idempotency_key=?",
            Integer.class,
            lender.id,
            key));
    assertThrows(
        com.finconsent.exception.ApiException.class,
        () ->
            requests.create(
                lender,
                key,
                new Api.CreateRequest(
                    c.id(), Scope.BALANCES, in.fromDate(), in.toDate(), Simulation.NONE)));
  }

  @Test
  void concurrentDuplicateWebhooksAreCommittedOnce() throws Exception {
    var c = active();
    var r = requests.create(lender, UUID.randomUUID().toString(), input(c.id()));
    ready(r.id());
    UUID eventId = UUID.randomUUID();
    String raw = event(r.id(), eventId), sig = WebhookSignature.sign(raw, SECRET);
    try (var pool = Executors.newFixedThreadPool(3)) {
      var results =
          pool.invokeAll(
              List.<Callable<String>>of(
                  () -> webhooks.process(raw.getBytes(UTF_8), sig),
                  () -> webhooks.process(raw.getBytes(UTF_8), sig),
                  () -> webhooks.process(raw.getBytes(UTF_8), sig)));
      List<String> values = new ArrayList<>();
      for (var f : results) values.add(f.get(15, TimeUnit.SECONDS));
      assertEquals(1, Collections.frequency(values, "processed"));
      assertEquals(2, Collections.frequency(values, "duplicate"));
    }
    assertEquals(
        1,
        jdbc.queryForObject(
            "select count(*) from webhook_events where event_id=?", Integer.class, eventId));
    assertEquals(
        1,
        jdbc.queryForObject(
            "select count(*) from financial_data where request_id=?", Integer.class, r.id()));
    verify(bank, times(1)).data(r.id());
  }

  @Test
  void badSignatureAndStaleTimestampAreRejected() throws Exception {
    String raw = event(UUID.randomUUID(), UUID.randomUUID());
    mvc.perform(
            post("/api/webhooks/bank")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Bank-Signature", "bad")
                .content(raw))
        .andExpect(status().isUnauthorized());
    String stale =
        mapper.writeValueAsString(
            new Api.BankEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "DATA_READY",
                Instant.now().minusSeconds(600)));
    mvc.perform(
            post("/api/webhooks/bank")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Bank-Signature", WebhookSignature.sign(stale, SECRET))
                .content(stale))
        .andExpect(status().isBadRequest());
  }

  @Test
  void expiredConsentAndOtherLenderCannotRead() throws Exception {
    var c = active();
    var r = requests.create(lender, UUID.randomUUID().toString(), input(c.id()));
    mvc.perform(
            get("/api/data-requests/" + r.id() + "/data")
                .header("Authorization", "Bearer " + token("other-lender@finconsent.demo")))
        .andExpect(status().isForbidden());
    jdbc.update("update consents set expires_at=now()-interval '1 second' where id=?", c.id());
    mvc.perform(
            get("/api/data-requests/" + r.id() + "/data")
                .header("Authorization", "Bearer " + token(lender.email)))
        .andExpect(status().isConflict());
    assertEquals(ConsentStatus.EXPIRED, consentRepo.findById(c.id()).orElseThrow().status);
  }

  @Test
  void eventReservationRollsBackIfBankFetchFails() throws Exception {
    var c = active();
    var r = requests.create(lender, UUID.randomUUID().toString(), input(c.id()));
    UUID eventId = UUID.randomUUID();
    String raw = event(r.id(), eventId), sig = WebhookSignature.sign(raw, SECRET);
    when(bank.data(r.id()))
        .thenThrow(new org.springframework.web.client.ResourceAccessException("offline"));
    assertThrows(
        com.finconsent.exception.ApiException.class, () -> webhooks.process(raw.getBytes(UTF_8), sig));
    assertEquals(
        0,
        jdbc.queryForObject(
            "select count(*) from webhook_events where event_id=?", Integer.class, eventId));
    ready(r.id());
    assertEquals("processed", webhooks.process(raw.getBytes(UTF_8), sig));
  }

  @Test
  void schemaEnforcesUniquenessAndForeignKeys() {
    assertThrows(
        org.springframework.dao.DataIntegrityViolationException.class,
        () ->
            jdbc.update(
                "insert into users select"
                    + " gen_random_uuid(),email,password_hash,name,role,created_at from users limit"
                    + " 1"));
    assertThrows(
        org.springframework.dao.DataIntegrityViolationException.class,
        () ->
            jdbc.update(
                "insert into webhook_events values (?,?,?,?,now())",
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "DATA_READY"));
  }

  @Test
  void competingDispatchesReadFreshStatusAfterWaitingForConsentLock() throws Exception {
    var consent = active();
    var request = requests.create(lender, UUID.randomUUID().toString(), input(consent.id()));
    try (var pool = Executors.newFixedThreadPool(2)) {
      var futures = transactions.execute(status -> {
        consentRepo.lockById(consent.id()).orElseThrow();
        var first = pool.submit(() -> requests.dispatch(lender, request.id()));
        var second = pool.submit(() -> requests.dispatch(lender, request.id()));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
          // Activity views may be cached for the current PostgreSQL transaction.
          jdbc.execute("select pg_stat_clear_snapshot()");
          int waiting = jdbc.queryForObject(
              "select count(*) from pg_stat_activity where datname=current_database()"
                  + " and lower(query) like 'select%consents%for%'"
                  + " and cardinality(pg_blocking_pids(pid)) > 0",
              Integer.class);
          if (waiting >= 2) return List.of(first, second);
          java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(25));
        }
        throw new AssertionError("Expected both dispatches to wait for the locked consent");
      });
      for (var future : futures) {
        assertEquals(RequestStatus.PROCESSING, future.get(10, TimeUnit.SECONDS).status());
      }
      verify(bank, times(1)).submit(any());
    }
  }

  @Test
  void rejectsSignedJwtWithoutExpiryWithExpiredTimeOrInvalidSubject() throws Exception {
    var now = Instant.now();
    var base = JwtClaimsSet.builder().issuer("finconsent").subject(lender.id.toString())
        .issuedAt(now.minusSeconds(600)).claim("role", "LENDER");
    for (var claims : List.of(
        base.build(),
        base.expiresAt(now.minusSeconds(180)).build(),
        base.expiresAt(now.plusSeconds(120)).subject("invalid-subject").build())) {
      var signed = encoder.encode(JwtEncoderParameters.from(
          JwsHeader.with(MacAlgorithm.HS256).build(), claims));
      mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + signed.getTokenValue()))
          .andExpect(status().isUnauthorized());
    }
  }

  @Test
  void oversizedUtf8PasswordIsAnInputError() throws Exception {
    mvc.perform(post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content(mapper.writeValueAsBytes(new Api.Register(
                "long-password@example.com", "é".repeat(37), "Long password"))))
        .andExpect(status().isBadRequest());
  }

  @Test
  void unsupportedHttpMethodAndContentTypeKeepTheirApiStatus() throws Exception {
    mvc.perform(get("/api/auth/login")).andExpect(status().isMethodNotAllowed())
        .andExpect(header().string("Allow", "POST"));
    mvc.perform(post("/api/auth/login").contentType(MediaType.TEXT_PLAIN).content("text"))
        .andExpect(status().isUnsupportedMediaType());
  }

  @Test
  void signedNullAndReencodedWebhookBodiesAreRejected() throws Exception {
    mvc.perform(post("/api/webhooks/bank").contentType(MediaType.APPLICATION_JSON)
            .content("null").header("X-Bank-Signature", WebhookSignature.sign("null", SECRET)))
        .andExpect(status().isBadRequest());
    String raw = "{\"label\":\"é\"}";
    mvc.perform(post("/api/webhooks/bank").contentType("application/json;charset=ISO-8859-1")
            .content(raw.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1))
            .header("X-Bank-Signature", WebhookSignature.sign(raw, SECRET)))
        .andExpect(status().isUnauthorized());
  }
}
