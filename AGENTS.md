# AGENTS.md — ddm-data-factory-client

## Project Overview

`ddm-data-factory-client` is a multi-module Maven library providing Spring Cloud OpenFeign clients
for EPAM Digital Data Platform services. It is consumed by downstream services that need to
interact with the Data Factory REST API, Platform Gateway, Excerpt Service, and User Settings
Service.

---

## Module Structure

```
ddm-data-factory-client/              # aggregator POM
├── ddm-data-factory-feign-config/    # shared decoders, error handling, response models
├── ddm-data-factory-feign-client/    # DataFactoryFeignClient, PlatformGatewayFeignClient
├── ddm-excerpt-feign-client/         # ExcerptFeignClient
└── ddm-settings-feign-client/        # UserSettingsFeignClient
```

The config module (`ddm-data-factory-feign-config`) is a shared dependency of the three client
modules. It owns the Feign decoder configuration, error decoder, response decoder, error enum,
and shared model classes. Never add service-specific logic to it.

---

## Build Commands

```bash
# Compile, run all tests (unit + integration), and package
mvn verify

# Skip tests
mvn verify -DskipTests
```

There is no separate failsafe phase. Both `*Test.java` and `*IT.java` classes run under
`maven-surefire-plugin` in a single execution. Do not introduce `maven-failsafe-plugin`.

Integration test sources live in `src/it/java` and `src/it/resources` (registered via
`build-helper-maven-plugin`). The `src/test/java` tree is used for unit tests only and is
present only in `ddm-data-factory-feign-config`.

---

## Architecture

### Coordinates

- **groupId:** `com.epam.digital.data.platform`
- **Java:** 21
- **Spring Boot:** 4.1.x
- **Spring Cloud BOM:** 2025.1.x
- **Jackson:** 3.x — imports use `tools.jackson.*`, **not** `com.fasterxml.jackson.*`

### Feign Clients

| Interface | Module | URL property | Config class |
|---|---|---|---|
| `DataFactoryFeignClient` | `ddm-data-factory-feign-client` | `${registry-rest-api.url}` | `DataFactoryFeignDecoderConfiguration` |
| `PlatformGatewayFeignClient` | `ddm-data-factory-feign-client` | `${platform-gateway.url}` | `DataFactoryFeignDecoderConfiguration` |
| `ExcerptFeignClient` | `ddm-excerpt-feign-client` | `${excerpt-service-api.url}/excerpts` | `DataFactoryFeignDecoderConfiguration` |
| `UserSettingsFeignClient` | `ddm-settings-feign-client` | `${user-settings-service.url}/api/settings` | `UserSettingsFeignDecoderConfiguration` |

The `*FeignDecoderConfiguration` classes are **not** annotated `@Configuration`. They are
referenced only via the `configuration` attribute of `@FeignClient` and are instantiated by
Feign's own context, not the main Spring application context.

### Error Handling

`DataFactoryFeignDecoderConfiguration` wires two decoders:

- **`DataFactoryResponseDecoder`** — wraps all 2xx responses into `ConnectorResponse`
  (HTTP status + `SpinJsonNode` body + response headers).
- **`DataFactoryErrorDecoder`** — maps 4xx/5xx to typed exceptions from
  `ddm-starter-error-handler`: `ValidationException` (404, 422), `ConstraintViolationException`
  (409), `ForbiddenOperationException` (403), `UnauthorizedException` (401), `SystemException`
  (5xx). Error codes are resolved through `DataFactoryError` enum to i18n message keys following
  the pattern `data-factory.error.<error-name>`.

### HTTP Backend

Feign uses the **Apache HttpComponents 5** (HC5) HTTP backend (`feign-hc5`), not OkHttp.
Do not add OkHttp as a dependency or configure it.

---

## Code Style

### Package Naming

All production code is rooted at `com.epam.digital.data.platform`, then by service domain:

| Module | Package root |
|---|---|
| `ddm-data-factory-feign-config` | `...datafactory.feign` |
| `ddm-data-factory-feign-client` | `...datafactory.factory.client` |
| `ddm-excerpt-feign-client` | `...datafactory.excerpt.client` |
| `ddm-settings-feign-client` | `...datafactory.settings.client` |

Sub-packages follow: `.client`, `.config`, `.decoder`, `.model.request`, `.model.response`, `.enums`.

IT test packages mirror production packages with an `.it` infix (e.g., `...excerpt.it.client`).

### Feign Client Interface Pattern

```java
@FeignClient(
    name = "<logical-name>",
    url = "${property.key}",
    configuration = XxxFeignDecoderConfiguration.class)
public interface XxxFeignClient {

  @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
  ConnectorResponse performGet(
      @PathVariable("id") String id,
      @RequestHeader Map<String, String> headers);
}
```

- Headers are always `@RequestHeader Map<String, String> headers`. Do **not** use
  `HttpHeaders` — it is not supported in this Spring Boot 4 + Spring Cloud context.
- Use Spring MVC mapping annotations (`@GetMapping`, `@PostMapping`, etc.) with explicit
  `path`, `produces`, and where applicable `consumes`.
- `@PathVariable` values must always include the name explicitly.

### Lombok

Use `@Builder` + `@Getter` on model and DTO classes. Use `@Builder.Default` for fields that
need default values. Use `@RequiredArgsConstructor` on classes with injected final fields.
Use `@SneakyThrows` only in decoder internals, not in client interfaces.

---

## Testing Conventions

### Test Types

- **Unit tests** (`src/test/java`, class suffix `Test`) — pure JUnit 5 + Mockito, no Spring
  context. Only present in `ddm-data-factory-feign-config`.
- **Integration tests** (`src/it/java`, class suffix `IT`) — Spring Boot test context with
  WireMock. Present in each of the three client modules.

### Integration Test Structure

Each client module contains exactly four test-infrastructure classes:

| Class | Role |
|---|---|
| `BaseIT` (abstract) | Spring Boot test base; bootstraps context, provides `mockXxx()` helpers |
| `WireMockConfig` | `@Configuration`; creates and starts `WireMockServer` bean(s) |
| `WireMockUtil` | Utility; extracts port from URL string to bind `WireMockServer` |
| `StubRequest` | Lombok `@Builder` DSL for describing stubbed request/response |

`BaseIT` annotations:

```java
@ActiveProfiles("test")
@SpringBootTest(classes = {XxxDecoderConfiguration.class, WireMockConfig.class})
@EnableAutoConfiguration
@EnableFeignClients(clients = XxxFeignClient.class)
public abstract class BaseIT { ... }
```

No `@SpringBootApplication` class is needed. `@EnableAutoConfiguration` activates Spring Boot
auto-configuration directly.

### WireMock Approach

WireMock servers are started programmatically in `WireMockConfig`. Each server reads the target
service URL from `application-test.yml` via `@Value`, extracts the port, and binds to it.
The bean declares `destroyMethod = "stop"`. Do **not** use `@WireMockTest` or the JUnit 5
WireMock extension.

### StubRequest DSL

```java
StubRequest.builder()
    .path("/api/resource/id")
    .method(HttpMethod.GET)
    .requestHeaders(Map.of("X-Access-Token", "token", "Content-Type", "application/json"))
    .status(200)
    .responseHeaders(Map.of("Content-Type", List.of("application/json")))
    .responseBody("{\"key\": \"value\"}")
    .build()
```

`requestHeaders` is `Map<String, String>` (single value per header name). `responseHeaders` is
`Map<String, List<String>>` (multi-value, forwarded directly to WireMock's `withHeader`).

### Test Properties

Each client module has `src/it/resources/application-test.yml`. Default ports:

| Module | Property | Default port |
|---|---|---|
| `ddm-data-factory-feign-client` | `registry-rest-api.url` | `8777` |
| `ddm-data-factory-feign-client` | `platform-gateway.url` | `9779` |
| `ddm-excerpt-feign-client` | `excerpt-service-api.url` | `9799` |
| `ddm-settings-feign-client` | `user-settings-service.url` | `8778` |

### Writing IT Tests

```java
class MyFeignClientIT extends BaseIT {

  @Autowired
  private MyFeignClient myFeignClient;

  @Test
  void shouldPerformGet() {
    Map<String, String> headers = new HashMap<>();
    headers.put("Content-Type", "application/json");
    headers.put("X-Access-Token", "token");

    mockMyFeignClient(StubRequest.builder()
        .path("/resource/id")
        .method(HttpMethod.GET)
        .requestHeaders(headers)
        .status(200)
        .responseHeaders(Map.of("Content-Type", List.of("application/json")))
        .responseBody("{\"key\": \"value\"}")
        .build());

    var response = myFeignClient.performGet("id", headers);

    assertThat(response).isNotNull();
  }
}
```

- Construct headers with `new HashMap<>()` + `put()`. Do **not** use `new HttpHeaders()`.
- Use `assertThat` from AssertJ, `assertThrows` / `assertDoesNotThrow` from JUnit 5.
- Do not mock the Feign client itself; test it against a real WireMock server.

---

## Adding a New Feign Client

1. Create a new Maven module following the naming pattern `ddm-<service>-feign-client`.
2. Add a dependency on `ddm-data-factory-feign-config`.
3. Declare the `@FeignClient` interface in `.client` sub-package.
4. Reuse `DataFactoryFeignDecoderConfiguration` from the config module unless custom decoding
   is required.
5. Add the module to the root `pom.xml` `<modules>` list.
6. Add the required URL property to the library consumer's YAML (document it in `README.md`).
7. Mirror the IT test structure: `BaseIT`, `WireMockConfig`, `WireMockUtil`, `StubRequest`,
   `application-test.yml`.

---

## CI/CD

Jenkins EDP Library pipelines are defined in the repo root:

| File | Pipeline |
|---|---|
| `build.groovy` | EDP Build |
| `code-review.groovy` | EDP CodeReview |
| `create-release.groovy` | EDP CreateRelease |

All three use `@Library(['edp-library-stages', 'edp-library-pipelines'])`. There is no
GitHub Actions workflow. Do not add one without confirming with the team.
