# Contributing

Everything a new team member needs to get set up and start adding coverage.
For CLI flags/profiles see [`README.md`](README.md); for tagging/writing
conventions see [`GHERKIN_GUIDE.md`](GHERKIN_GUIDE.md); for credentials see
[`SECRETS.md`](SECRETS.md); for unstable tests see
[`FLAKY_TESTS.md`](FLAKY_TESTS.md). This doc focuses on what those don't
cover: environment setup, Grid/cloud execution, the full config-key
reference, and how to add a new page/screen/API client/step.

## Prerequisites

- **JDK 21** and **Maven 3.9+**
- **Git**
- **Google Chrome** installed, for `@web` scenarios (the default suite) —
  [WebDriverManager](https://github.com/bonigarcia/webdrivermanager) (already
  a dependency) downloads a matching chromedriver automatically; you only
  need the browser binary itself
- Optional, only if you'll touch the areas they cover:
  - **Node.js** — to install the Allure CLI (`npm install -g
    allure-commandline`) for generating/viewing reports locally
  - **Docker** — to run the suite containerized (see README.md "Running in
    Docker"), or to spin up a local Selenium Grid (see below)
  - **Appium + Android SDK/emulator** (or a real device) — only for
    `@android` scenarios; no iOS environment exists on this team yet (see
    "Mobile screens" below)
  - **Windows host + Appium NovaWindows driver** — only for `@desktop`
    scenarios; see `DESKTOP_AUTOMATION_SETUP.md`

## Setup

1. Clone the repo and `cd` into it.
2. `cp .env.example .env`, fill in real values (see
   [`SECRETS.md`](SECRETS.md) for what each key means and where to get it).
   `.env` is gitignored — it never gets committed.
3. `mvn -q clean compile test-compile` — confirms the toolchain, dependencies,
   and Checkstyle rules are all happy before you touch anything.
4. `mvn test -Psmoke` — runs the fast `@smoke` suite end to end as a sanity
   check that your machine can actually drive a browser.

## Running the tests

### Locally

See [`README.md` "Running the suite"](README.md#running-the-suite) for the
full CLI flag table, Maven profiles, and examples — `-Denv`, `-Dbrowser`,
`-Dheadless`, `-Dcucumber.filter.tags`, `-Dparallel.mode`/`-Dthread.count`,
and `-Psmoke`/`-Pregression`/`-Papi`/`-Pweb`/`-Pmobile`.

### On a Selenium Grid

Web only (`executionMode=grid`/`remote` — both names are accepted as
aliases, see `DriverFactory.createRemoteDriver`). **There's no grid running
by default** — spin one up first, e.g. locally via Docker:

```bash
docker run -d -p 4444:4444 --shm-size=2g selenium/standalone-chrome:latest
```

Then point the suite at it:

```bash
mvn test -DexecutionMode=grid -DgridUrl=http://localhost:4444/wd/hub
```

None of `config/{env}.properties` ship a `gridUrl` today (qa/staging set
`executionMode=remote` but fall back to the hardcoded
`http://localhost:4444/wd/hub` default in `DriverFactory`) — until a real
shared grid exists, always pass `-DgridUrl=...` explicitly rather than
assuming the qa/staging default points anywhere real.

### On the cloud (BrowserStack)

- **Mobile** (`@android`/`@ios`): set `executionMode=cloud` plus the
  `BROWSERSTACK_USERNAME`/`BROWSERSTACK_ACCESS_KEY` secrets (see
  `SECRETS.md`). `MobileDriverFactory` then builds the BrowserStack hub URL,
  auto-uploads your local `appPath` via `CloudAppUploader` (unless `appUrl`
  is already set), and reports pass/fail back to BrowserStack at scenario
  end (`CloudStatusReporter`, wired in `Hooks.tearDownUi`).

  ```bash
  mvn test -Pmobile -DexecutionMode=cloud -DappPath=/path/to/app.apk
  ```

- **Web**: there's no BrowserStack-specific code path for web — it reuses
  the same grid/remote path as above. Point `-DgridUrl` at BrowserStack's
  hub URL with embedded credentials
  (`https://<user>:<key>@hub-cloud.browserstack.com/wd/hub`) and set
  `-DexecutionMode=cloud` (or `grid`/`remote` — identical behavior for web
  today).

### In CI

GitHub Actions (`.github/workflows/ci.yml`) runs on push/PR, builds the
image in `.github/workflows/docker.yml` on Dockerfile/pom.xml changes, and
publishes the Allure report to GitHub Pages — see `README.md` for the full
pipeline parameters (`env`/`platform`/`tags`/`browser`/`min_pass_rate`/`db`
`workflow_dispatch` inputs). A separate `desktop` job runs `@desktop`
scenarios on a self-hosted Windows runner, manual-only (`workflow_dispatch`
with `platform: desktop`/`all`) and `continue-on-error: true` until that
runner is provisioned — see `DESKTOP_AUTOMATION_SETUP.md` ("CI: self-hosted
Windows runner") for the provisioning checklist.

The main `test` job runs on GitHub-hosted `ubuntu-latest`, which ships a
Docker daemon out of the box — so manually dispatching the workflow with
`db: container` (see "Testing against a fresh container database" below)
works there with no extra provisioning. Any future self-hosted runner added
for this job would need Docker confirmed available the same way; the
`desktop` job's self-hosted Windows runner never needs it, since `@desktop`
scenarios don't touch `db.*`.

## Configuration key reference

Every `ConfigReader.get("key")` actually read in code today (see
`config.ConfigReader` for the full sysprop → env var → `.env` → properties
file → default resolution order). Keys use camelCase in code; the
equivalent env var is `SCREAMING_SNAKE_CASE` (e.g. `apiClientId` →
`API_CLIENT_ID`).

| Key | Used by | Notes |
|---|---|---|
| `env` | `TestDataReader`, `AllureReportSetup` | Selects `config/{env}.properties` and `testdata/{env}/...` |
| `platform` | `AllureReportSetup`, `DriverFactory.initDesktopDriver` | Reported into the Allure environment widget always; for `@desktop` scenarios it also selects the desktop OS driver (`windows` today) — defaults to `web` in the properties files, so `@desktop` runs need an explicit `-Dplatform=windows` override. Which platform family (web/android/ios/desktop) actually runs is still tag-based, see `GHERKIN_GUIDE.md` |
| `browser` | `Hooks.setUpWeb`, `DriverFactory` | `chrome`/`firefox`/`edge` |
| `headless` | `DriverFactory` | `true`/`false` |
| `executionMode` | `DriverFactory`, `MobileDriverFactory`, `Hooks.tearDownUi`, `AllureReportSetup` | `local` (default) / `grid`/`remote` (web) / `cloud` (BrowserStack, web or mobile) |
| `gridUrl` | `DriverFactory` | Web Grid/cloud hub URL; defaults to `http://localhost:4444/wd/hub` if unset — **not shipped** in any `.properties` file, always pass explicitly |
| `platformName` | `DriverFactory` | Optional `platformName` capability for remote web sessions |
| `baseUrl` | `DriverFactory.launchApp` | Web app URL `@web` scenarios open |
| `apiBaseUrl` | `RequestSpecFactory.baseSpec()` | Default base URI for API clients built off the no-arg `baseSpec()` |
| `restfulApiBaseUrl` | `ObjectClient` | Base URI for the `restful-api.dev` sandbox specifically |
| `apiToken` | `Hooks.globalSetup`, `AuthManager` | Static bearer token, used only if `authUrl` is blank |
| `authUrl` | `AuthManager` | If set, switches `AuthManager` to OAuth2 `client_credentials` instead of a static token |
| `apiClientId` / `apiClientSecret` | `AuthManager` | OAuth2 credentials, only relevant when `authUrl` is set |
| `explicitTimeout` | `WaitUtils` | Seconds; the only one of the four timeout-looking keys that's actually read — `timeout`/`implicitTimeout`/`pageLoadTimeout` exist in `ConfigReader`'s `DEFAULTS` but aren't consumed anywhere today |
| `appiumServerUrl` | `MobileDriverFactory` | Local Appium server, default `http://127.0.0.1:4723` |
| `deviceName`, `platformVersion`, `udid`, `avd`, `appPackage`, `appActivity`, `bundleId` | `MobileDriverFactory` | Optional Appium capabilities, blank-skipped; `avd`/`appPackage`/`appActivity` are Android-only, `bundleId` iOS-only |
| `appPath` | `MobileDriverFactory` | Local `.apk`/`.ipa` path; auto-uploaded to BrowserStack when `executionMode=cloud` and `appUrl` isn't already set |
| `appUrl` | `MobileDriverFactory` | Pre-uploaded cloud app URL (`bs://...`) — skips the upload step if set |
| `browserstackUsername` / `browserstackAccessKey` | `MobileDriverFactory`, `CloudAppUploader` | **Not** a generic `cloud*` key — BrowserStack-specific; see `SECRETS.md` |
| `cloudProjectName` / `cloudBuildName` / `cloudSessionName` | `MobileDriverFactory` (`bstack:options`) | Optional BrowserStack dashboard grouping/labels |
| `desktopAppPath` | `DriverFactory.initDesktopDriver` | `.exe` path or UWP AUMID for `@desktop` scenarios; see `DESKTOP_AUTOMATION_SETUP.md` |
| `desktopAppArguments` / `desktopAppWorkingDir` | `DriverFactory.initDesktopDriver` | Optional NovaWindows capabilities, blank-skipped |
| `desktopDelayBeforeClick` / `desktopDelayAfterClick` | `DriverFactory.initDesktopDriver` | Milliseconds; NovaWindows' own documented fix for its PowerShell-backed input occasionally landing before a control has focus — default `150` each |
| `dbUrl` | `db.DbClient` | JDBC URL (`jdbc:postgresql://...`, `jdbc:mysql://...`, `jdbc:sqlserver://...`, `jdbc:oracle:thin:@...`); scheme selects the driver, all four ship on the classpath |
| `dbUsername` / `dbPassword` | `db.DbClient` | **Secrets** — never put these in a `.properties` file, see `SECRETS.md` |
| `dbMaxPoolSize` / `dbMinIdle` / `dbConnectionTimeoutMs` / `dbIdleTimeoutMs` / `dbMaxLifetimeMs` | `db.DbClient` | Optional HikariCP pool tuning; defaults are `10` / `2` / `30000` / `600000` / `1800000` |
| `mongoUri` / `mongoDatabase` | `db.MongoClientWrapper` | Left blank on dev — `hooks.NoSqlTestInfraHooks` then auto-starts an embedded fake MongoDB instead; see "Validating NoSQL stores" |
| `redisHost` / `redisPort` / `redisMaxPoolSize` | `db.RedisClient` | Same auto-fallback as `mongoUri` when `redisHost` is blank |
| `redisPassword` | `db.RedisClient` | **Secret** — never put this in a `.properties` file, see `SECRETS.md` |
| `buildNumber` | `AllureReportSetup` | Defaults to `"local"`; CI should override so Allure's history/trend graphs line up builds correctly |
| `loginUsername` / `loginPassword` | `tests.LoginTest` (plain TestNG only) | Not used by the Cucumber `LoginSteps` flow, which reads test accounts from `testdata/{env}/users.json` instead |

Known unused/placeholder config, called out so you don't go looking for
where they're wired in: `browsers` (comma-list, intended for a
not-yet-built cross-browser parallel runner), `timeout`/`implicitTimeout`/
`pageLoadTimeout` (reserved, only `explicitTimeout` is live), and the
root-level `src/test/resources/config.properties` file (a stale leftover —
`ConfigReader` only ever loads `config/{env}.properties`, never this file).

For tags (`@web`/`@android`/`@ios`/`@desktop`/`@api` platform tags,
`@smoke`/`@regression`/`@wip`/`@flaky` suite tags), see
[`GHERKIN_GUIDE.md`](GHERKIN_GUIDE.md) — that's the canonical reference,
not repeated here.

## Project structure

| Package | Purpose |
|---|---|
| `base` | `BasePage` (web POM base), `BaseScreen` (mobile Appium screen base), `DesktopBaseScreen` (desktop/NovaWindows screen base), `BaseTest` (plain TestNG base) |
| `pages` | Web Page Objects, extend `base.BasePage`, incl. `DownloadPage`, `UploadPage` |
| `screens.mobile` | Mobile Screen Objects, extend `base.BaseScreen` |
| `screens.desktop` | Desktop Screen Objects, extend `base.DesktopBaseScreen` |
| `api.clients` | REST Assured clients returning typed POJOs |
| `api.specs` | Reusable RestAssured request/response spec builders |
| `api.filters` | `ApiLoggingFilter` — auto-logs every API call to Log4j + Allure |
| `api.models(.request/.response)` | API request/response POJOs |
| `config` | `ConfigReader` |
| `db` | `DbClient` (HikariCP-pooled JDBC query/update utility), `RowMapper` (functional interface for mapping a row to a POJO), `QueryLoader` (loads `.sql` files from `resources/queries`), `SqlIdentifiers` (validates table/column names before templating), `ProductionWriteGuard` (blocks writes that look like production), `DbTestDataManager` (tracks/cleans up seeded rows per scenario), `MongoClientWrapper` (MongoDB document queries/writes), `RedisClient` (Redis key/cache queries/writes) |
| `context` | `ScenarioContext` (per-scenario, DI'd state), `GlobalContext` (process-wide static state) |
| `drivers` | `MobileDriverFactory`, `CloudAppUploader` |
| `utils` | `DriverFactory`, `WaitUtils`, `ScreenshotUtil`, `RetryHelper`, `SoftAssertionsWrapper`, `StringHelper`, `DateHelper`, `FileHelper`, `CloudStatusReporter`, `ZipUtil` (create/extract/list `.zip` archives, incl. password-protected/AES, via Zip4j), `ZipExtractionManager` (tracks/cleans up temp extraction folders per scenario), `PdfUtil` (create/extract text/page-count/metadata from/Allure-attach `.pdf` files via Apache PDFBox), `ExcelUtil` (create/read sheets/cells/row counts/column lookups on `.xlsx` reports via Apache POI), `CsvUtil` (same, for `.csv` reports, via OpenCSV), `DownloadUtil` (retrieves a downloaded file locally or off a Grid/cloud node via `se:downloadsEnabled`), `DownloadManager` (tracks/cleans up downloaded files per scenario), `NetworkMockUtil` (WebDriver BiDi Network module wrapper — mocks backend responses, handles basic auth), `JsErrorMonitor` (WebDriver BiDi LogInspector module wrapper — captures console logs/uncaught JS exceptions, filters known-harmless ones via an allow-list), `NetworkPerformanceMonitor` (WebDriver BiDi Network module wrapper — passively times/records every request's status, reports the slowest and any 4xx/5xx/network failures, filters known-harmless ones via an allow-list) |
| `testdata` | `TestDataReader` (JSON/CSV/Excel), `TestDataGenerator` (Datafaker), `ApiTestDataManager` (cleanup tracking); `testdata.model` holds data POJOs |
| `exceptions` | Custom runtime exceptions, also drive Allure's `categories.json` |
| `reporting` | `AllureReportSetup` |
| `listeners` | `TestListener` (plain-TestNG Allure wiring) |

Test-side (`src/test/java`): `hooks` (`Hooks` — Cucumber hooks;
`DbSeedHooks` — tag-driven DB seed/cleanup; `NoSqlTestInfraHooks` —
starts/stops the embedded fake MongoDB/Redis for `@nosql`), `runners`
(`CucumberTestRunner`/`RerunTestRunner`), `steps` (step definitions,
including `DbSteps`, `NoSqlSteps`, `FileSteps`, `PdfSteps`, `ReportSteps`, `DownloadSteps`, `UploadSteps`, `NetworkMockSteps`, `ConsoleLogSteps`, and `NetworkPerformanceSteps`), `tests` (the plain-TestNG
`LoginTest`), `db` (`DbClientTest`, `ProductionWriteGuardTest` — plain
TestNG; `ContainerDatabaseSuiteListener` — TestNG `ISuiteListener`,
registered in `testng.xml`, starts/stops a throwaway Postgres via
Testcontainers under `-Ddb=container`; `ContainerDatabaseTest` — asserts
the container's schema/seed actually applied, self-skips otherwise).

## Adding things

### A web page

Add a class under `pages/` extending `base.BasePage`:

```java
public class SearchResultsPage extends BasePage {
    public SearchResultsPage(WebDriver driver) {
        super(driver);
    }

    @FindBy(css = ".result-item")
    private List<WebElement> results;

    public int getResultCount() {
        return results.size();
    }
}
```

Prefer `@FindBy` for elements with a stable `id`/attribute; fall back to a
`private static final By` constant only for shared/dynamic elements (see
`LoginPage`'s `FLASH_MESSAGE` for the pattern). Use `BasePage`'s inherited
`click`/`type`/`getText`/etc. — they're all wait-backed; never add
`Thread.sleep()` (Checkstyle will fail the build).

### A mobile screen

Add a class under `screens/mobile/` extending `base.BaseScreen`. Annotate every
field with **both** `@AndroidFindBy` and `@iOSXCUITFindBy` even if you only
have Android locators verified right now (see `LoginScreen` — its iOS
locators are explicitly documented as unverified placeholders, since no iOS
environment exists yet):

```java
public class CheckoutScreen extends BaseScreen {
    @AndroidFindBy(id = "checkoutBtn")
    @iOSXCUITFindBy(accessibility = "Checkout")
    private WebElement checkoutButton;

    public CheckoutScreen(WebDriver driver) {
        super(driver);
    }

    public OrderConfirmationScreen checkout() {
        tap(checkoutButton);
        return new OrderConfirmationScreen(driver);
    }
}
```

Methods that navigate return the next screen object (fluent navigation),
same idiom as the web pages.

### A desktop screen

Add a class under `screens/desktop/` extending `base.DesktopBaseScreen`.
There's no Windows-specific `@FindBy` annotation (unlike mobile's
`@AndroidFindBy`/`@iOSXCUITFindBy`), so locate elements via plain `By`
fields built from `automationId(...)` instead of annotated `WebElement`
fields (see `DesktopLoginScreen`):

```java
public class SettingsScreen extends DesktopBaseScreen {
    private final By saveButton = automationId("btnSave");

    public SettingsScreen(WebDriver driver) {
        super(driver);
    }

    public void save() {
        click(saveButton);
    }
}
```

Same fluent-navigation idiom as web/mobile. See `DESKTOP_AUTOMATION_SETUP.md`
for the window-handling/keyboard-shortcut helpers `DesktopBaseScreen`
provides, and its "Known limitations" section before relying on per-step
screenshots or rapid click/type sequences.

### An API client

Add a class under `api.clients`. Build requests off
`RequestSpecFactory.baseSpec()` (or `authenticatedSpec()` for bearer-token
endpoints); return a typed POJO on the happy path, plus a `...Raw` twin
returning the unasserted `Response` for negative-path tests (see
`ObjectClient`):

```java
public class WidgetClient {
    private RequestSpecification spec() {
        return RequestSpecFactory.baseSpec(ConfigReader.get("widgetsApiBaseUrl"));
    }

    public WidgetResponse getWidget(String id) {
        return RestAssured.given().spec(spec())
                .get("/widgets/{id}", id)
                .then().statusCode(200)
                .extract().as(WidgetResponse.class);
    }

    public Response getWidgetRaw(String id) {
        return RestAssured.given().spec(spec()).get("/widgets/{id}", id);
    }
}
```

Add request/response POJOs under `api.models.request`/`api.models.response`.
`ApiLoggingFilter` is already wired into `baseSpec()` — every call through
it gets logged to Log4j and attached to the live Allure report
automatically; you don't add logging yourself.

### Querying the database

Use `db.DbClient` directly from a step/test — it's a static utility backed
by one HikariCP-pooled `DataSource`, lazily initialized from the `dbUrl` /
`dbUsername` / `dbPassword` config on first use (see "Configuration key
reference" above and `SECRETS.md` for the credentials):

```java
// Rows as List<Map<columnLabel, value>> — fine for ad hoc assertions
List<Map<String, Object>> rows = DbClient.query(
        "SELECT id, status FROM orders WHERE customer_id = ?", customerId);

// Or map straight to a POJO via a RowMapper
List<Order> orders = DbClient.query(
        "SELECT id, status FROM orders WHERE customer_id = ?",
        rs -> new Order(rs.getLong("id"), rs.getString("status")),
        customerId);

// Single-row convenience
Optional<Map<String, Object>> order = DbClient.queryForSingleRow(
        "SELECT * FROM orders WHERE id = ?", orderId);

// INSERT/UPDATE/DELETE — returns the affected row count
DbClient.update("UPDATE orders SET status = ? WHERE id = ?", "SHIPPED", orderId);
```

Always use the `?` parameterised form above — never string-concatenate
values into SQL. Don't call `DbClient.closeAll()` yourself; the pool is
shared process-wide and is already closed once, in `Hooks.globalTeardown`'s
`@AfterAll`. See `db.DbClientTest` for a runnable example backed by an
in-memory H2 database (no live DB server needed to run it).

Generic, schema-agnostic assertion steps already exist in `steps.DbSteps` —
`the "<table>" table should contain a record where "<col>" is "<value>"`,
a `DataTable` variant for multiple conditions, a column-equality step, and a
step comparing an API response field (any POJO stashed in `ScenarioContext`)
against a DB column. Reuse those from a new feature before writing another
one-off assertion step. The underlying SQL lives in `.sql` files under
`resources/queries` (loaded via `db.QueryLoader`), not as Java string
literals — add new query files there rather than inlining SQL in a step.

Every `DbClient.update(...)` call is blocked by `db.ProductionWriteGuard`
if `env` or `dbUrl` looks like production (a case-insensitive `"prod"`
substring match on either) — see `db.ProductionWriteGuardTest`. There's no
override; tests must never write to a production database.

#### Seeding and cleaning up test data directly in the database

For fast, isolated setup that skips the UI/API entirely, seed fixture rows
straight into the database with a `@seed-<thing>` tag instead of a `Given`
step. `hooks.DbSeedHooks` is the pattern to copy — see its `@seed-orders`
tag and `database_seed_cleanup.feature`:

```java
@Before("@seed-orders")
public void seedOrders() {
    DbClient.update(QueryLoader.load("create_orders_table"));
    String orderId = "seed-" + UUID.randomUUID();
    DbClient.update(QueryLoader.load("seed_order"), orderId, "Seeded Customer", "PENDING");
    dbTestDataManager.track(scenarioContext, "orders", "id", orderId);
    scenarioContext.set("seededOrderId", orderId);
}

@After("@seed-orders")
public void cleanupSeededData() {
    dbTestDataManager.cleanup(scenarioContext);
}
```

`db.DbTestDataManager.track(scenarioContext, table, idColumn, idValue)`
records every row a scenario seeds; its `cleanup(scenarioContext)` deletes
them all (most-recently-seeded first) regardless of whether the scenario
passed or failed, the same pattern `testdata.ApiTestDataManager` already
uses for API-created entities. Adding a new `@seed-<thing>` tag means: add
its own `@Before` here, track what it inserts, and extend the `@After` tag
expression to include it. `Hooks.globalTeardown` also logs a warning if
`orders` isn't empty at the very end of the run, as a last-resort leak
detector — it should never fire if every seed hook's cleanup ran.

#### Validating NoSQL stores (MongoDB / Redis)

`db.MongoClientWrapper` and `db.RedisClient` extend the same pattern to
document stores and caches — lazily-initialized, process-wide clients, used
from `steps.NoSqlSteps`'s generic `the "<collection>" collection should
contain a document where ...` / `the "<key>" key should exist in Redis`
style steps (see `database_nosql.feature` for the full set, tagged
`@nosql`). Every write (`insertOne`/`deleteMany`/`set`/`delete`) goes
through the same `db.ProductionWriteGuard` as `DbClient.update`.

Tagging a scenario `@nosql` also activates `hooks.NoSqlTestInfraHooks`,
which — only when `mongoUri`/`redisHost` are blank — starts an in-process,
pure-Java fake MongoDB (`mongo-java-server`) and fake Redis (`jedis-mock`)
once per run and points the clients at them via system properties, so these
steps run with zero external setup on dev, the same idea as `dbUrl`'s H2
default. Point `mongoUri`/`redisHost`/`redisPort` at a real instance via
config (dev.properties, `-D`, or env vars) to run the exact same steps
against it instead — `NoSqlTestInfraHooks` then does nothing.

#### Testing against a fresh container database (CI / pipeline runs)

By default every `db.*` test/scenario shares one process-wide `DbClient`
pool pointed at the H2 in-memory default (`dev.properties`) — fast, but not
a fully isolated, repeatable environment for a pipeline. Pass `-Ddb=container`
to instead run against a throwaway, fully isolated Postgres container, fresh
for every run:

```bash
mvn test -Pdatabase -Ddb=container
```

`db.ContainerDatabaseSuiteListener` (registered as a suite-level
`ISuiteListener` in `testng.xml`, not a `@BeforeSuite` method, so it's
guaranteed to run once before every `<test>` block regardless of the
suite's `parallel="methods"` mode) does the work when it sees `-Ddb=container`:

1. Starts a `postgres:16-alpine` Testcontainers container.
2. Points `dbUrl`/`dbUsername`/`dbPassword` at it via `System.setProperty`
   (highest-priority source in `ConfigReader`'s resolution order — see
   "Configuration key reference" above), before `DbClient`'s lazily-built
   pool can be reached by anything else in the suite.
3. Applies schema (`CREATE TABLE IF NOT EXISTS ...`, reusing the same
   `.sql` files `DbSeedHooks`/`database_validation.feature` already use)
   and seeds one row into a dedicated `container_health_check` table, so
   `db.ContainerDatabaseTest` has something real to assert on as proof the
   container path actually ran.
4. Stops the container at the end of the suite (`onFinish`).

Needs a Docker daemon reachable from wherever `mvn test` runs — see "In CI"
above. Without `-Ddb=container`, this listener (and `ContainerDatabaseTest`,
which self-skips) does nothing, so a bare `mvn test` never needs Docker.

### File handling

`utils.ZipUtil` creates, extracts, and lists `.zip` archives via Zip4j —
including password-protected, AES-256 encrypted ones:

```java
// Zip a file or whole directory (recursively)
File zip = ZipUtil.zip("src/test/resources/files/sample_source", "target/zip-fixtures/sample.zip");

// Same, AES-256 encrypted
ZipUtil.zip(sourcePath, destZipPath, "Secret123!");

// Extract (password only needed if the archive is encrypted)
ZipUtil.unzip(zipPath, "target/zip-extractions/" + UUID.randomUUID());
ZipUtil.unzip(zipPath, destDir, "Secret123!");

// Inspect without extracting — reading the central directory never needs a password,
// only extracting entry contents does
List<String> entries = ZipUtil.listContents(zipPath);
int fileCount = ZipUtil.fileCount(zipPath);
```

Generic, schema-agnostic assertion steps already exist in `steps.FileSteps` —
`the zip archive should contain file "<name>"` (also exposed as `the
downloaded zip should contain file "<name>"`, so a scenario asserting on a
real downloaded file's path reads naturally), a file-count step, and
extraction + extracted-contents steps — see `file_handling.feature` (tagged
`@files`, built from the small fixture directory at
`resources/files/sample_source` since the framework has no browser-download
plumbing today; point a step at a real downloaded file's path instead once
one exists).

#### Auto-cleaning temporary extraction folders

`steps.FileSteps.extractZip(...)` extracts into a fresh,
UUID-named directory under `target/zip-extractions/` and tracks it via
`utils.ZipExtractionManager.track(scenarioContext, path)` — the same
track/cleanup-per-scenario pattern as `db.DbTestDataManager`/
`testdata.ApiTestDataManager`. `Hooks.cleanupZipExtractions` (an untagged
`@After`, since any platform could in principle extract a zip) calls
`cleanup(scenarioContext)` after every scenario, deleting every folder it
tracked regardless of pass/fail — a no-op, and therefore free, for any
scenario that never touched a zip.

#### PDF validation

`utils.PdfUtil` creates (for test fixtures), extracts text/page-count/
metadata from, and Allure-attaches `.pdf` files via Apache PDFBox:

```java
// Build a fixture PDF — one page per entry in `pages`, lines drawn top to bottom
File pdf = PdfUtil.createPdf("target/pdf-fixtures/invoice-1001.pdf", "Invoice #1001",
        "Billing System", List.of(List.of("Invoice #1001", "Total Due: $249.99")));

String text = PdfUtil.extractText(pdf.getPath());
int pages = PdfUtil.pageCount(pdf.getPath());
PDDocumentInformation info = PdfUtil.metadata(pdf.getPath()); // PDFBox's own type — info.getTitle(), info.getAuthor(), ...

PdfUtil.attachToAllure("Generated PDF", pdf.getPath());
```

Generic steps already exist in `steps.PdfSteps` — `the PDF should have
<N> page(s)`, `the PDF text should contain "<text>"`, `the PDF metadata
title/author should be "<value>"`, and `the PDF is attached to the Allure
report` — see `pdf_validation.feature` (tagged `@pdf`), which also shows the
two `Given` steps that generate the sample PDF a scenario then asserts on
(no real invoicing feature exists in this framework yet; point the same
`Then` steps at a real generated PDF's path once one does).

#### Excel and CSV validation

`utils.ExcelUtil` (Apache POI, `.xlsx`) and `utils.CsvUtil` (OpenCSV, `.csv`)
share the same shape — create (for test fixtures), read the header row,
read every data row keyed by header, read one cell by data-row-index +
column name, row count, and column lookup:

```java
// Excel
File xlsx = ExcelUtil.createExcel("target/report-fixtures/objects.xlsx", "Objects",
        List.of("id", "name", "price"), List.of(List.of("1", "MacBook Pro", "1849.99")));
List<String> headers = ExcelUtil.headers(xlsx.getPath(), "Objects");
int rows = ExcelUtil.rowCount(xlsx.getPath(), "Objects");
String price = ExcelUtil.readCell(xlsx.getPath(), "Objects", 0, "price");
List<String> allPrices = ExcelUtil.columnValues(xlsx.getPath(), "Objects", "price");

// CSV — same methods, no sheet name
File csv = CsvUtil.createCsv("target/report-fixtures/objects.csv",
        List.of("id", "name", "price"), List.of(List.of("1", "MacBook Pro", "1849.99")));
String csvPrice = CsvUtil.readCell(csv.getPath(), 0, "price");
```

Generic steps already exist in `steps.ReportSteps` — `the exported report
header row should be:` (a single-row `DataTable`), `the exported report
should contain <N> data row(s)`, `the "<col>" column of row <N> in the
exported report should be "<value>"`, and a direct comparison back against
the API response the report was exported from: `the "<col>" column of the
exported report should equal the "<field>" field of "<contextKey>"` (same
`ScenarioContext`-stashed-POJO convention as `db.DbSteps`'s API-vs-DB
comparison step). See `report_validation.feature` (tagged `@reports`) for
the full create-object → export → validate round trip against both formats
— no real report-export feature exists in this framework yet, so the `And`
steps that generate the CSV/Excel file are the pattern to point at a real
exported file's path once one exists.

#### Downloading files on Grid and cloud

`utils.DownloadUtil` retrieves a downloaded file the right way for wherever
the browser session actually ran, so callers never branch on execution mode
themselves:

```java
// Blocks until the download finishes — on Grid/cloud this pulls the file off the remote
// node first (Selenium's se:downloadsEnabled API); locally it just polls the filesystem,
// skipping any in-progress .crdownload/.part file
Path downloaded = DownloadUtil.waitForDownload(DriverFactory.getDriver(), "some-file.txt");

// Lower-level Grid/cloud-only calls, if a step needs them directly
List<String> remoteFiles = DownloadUtil.listRemoteFiles(driver);
DownloadUtil.deleteRemoteFiles(driver);
```

`DriverFactory` makes both sides of this work without any step-level
config: local Chrome/Firefox/Edge sessions get `download.default_directory`
(Chromium) / `browser.download.dir` (Firefox) prefs pointed at
`DownloadUtil.downloadDir()` (config key `downloadDir`, default
`target/downloads`) with no save-as prompt; Grid/cloud sessions instead get
`setEnableDownloads(true)`, Selenium 4's `se:downloadsEnabled` capability,
which is what exposes the remote-file API above.

Generic steps already exist in `steps.DownloadSteps` — `the user downloads
the file "<name>"`, `the downloaded file should exist`, and `the downloaded
file should not be empty` — see `file_downloads.feature` (tagged
`@downloads`), which drives the-internet's `/download` page. That page is a
shared public demo app (its file list varies run to run), so the sample
scenario's `When` step picks whatever's first rather than a hardcoded name;
point `theUserDownloadsTheFile` at a known file name once a real
download feature exists. `Hooks.cleanupDownloads` (`@After("@web")`,
declared after `tearDownUi` so it runs *before* the driver quits — Cucumber
runs `@After` hooks in reverse declaration order) calls
`utils.DownloadManager.cleanup(scenarioContext)` after every `@web`
scenario, deleting every file it tracked locally and clearing anything left
on the remote node.

#### Uploading files on remote sessions

Upload steps need no local/remote branching at all:
`DriverFactory.createRemoteDriver` registers a `LocalFileDetector` on every
`RemoteWebDriver` it builds —

```java
remoteDriver.setFileDetector(new LocalFileDetector());
```

— so `sendKeys(absolutePath)` on a file input transparently ships that
local file to the Grid node before Selenium types its path in, exactly as
if the session were local.

Fixture files for upload scenarios live under
`resources/testdata/uploads/` (not env-specific like `testdata/{env}/` —
these are static files to upload, not environment-driven test data), and
are resolved off the classpath the same way `FileSteps` resolves its zip
fixture directory. `steps.UploadSteps`/`pages.UploadPage` drive
the-internet's `/upload` page — `the user uploads the file "<name>"` then
`the uploaded file name should be displayed as "<name>"` — see
`file_uploads.feature` (tagged `@uploads`).

### Advanced Web BiDi — network mocking

`DriverFactory` requests WebDriver BiDi on every Chrome/Firefox/Edge session,
local or remote, by setting the `webSocketUrl` capability to `true` — that's
what makes the driver actually open a BiDi WebSocket. `utils.NetworkMockUtil`
wraps BiDi's Network module (`org.openqa.selenium.bidi.module.Network`) to
fabricate backend responses for edge-case testing, without the real backend
ever seeing the request:

```java
NetworkMockUtil networkMockUtil = new NetworkMockUtil(DriverFactory.getDriver());

// The real backend is never contacted for this exact URL — provideResponse fully
// fabricates the response during BEFORE_REQUEST_SENT, before anything is sent
networkMockUtil.mockResponse("https://api.example.com/orders", 500, "{\"error\": \"Service unavailable\"}");

// AUTH_REQUIRED only — supplies credentials so no native browser credential prompt appears
networkMockUtil.handleBasicAuth("admin", "admin");

networkMockUtil.close(); // removes every intercept this instance registered
```

Only one `BEFORE_REQUEST_SENT` intercept is ever registered (added lazily on
the first `mockResponse` call) — every mock after that shares it, and a
single dispatcher falls back to `continueRequest` for anything that doesn't
match a registered mock. Skipping that fallback would strand every *other*
request on the page (including its own navigation) waiting on a
continuation that never arrives — this is the one gotcha to keep if you
touch this class.

Generic steps already exist in `steps.NetworkMockSteps` — `network mocking
is enabled`, `the API "<url>" returns status <code>` (optionally `with this
mock body:`), `basic auth is handled with username "<u>" and password
"<p>"` — see `network_mocking.feature` (tagged `@bidi`), which also shows
`the browser fetches "<url>"` (a JS `fetch()` run via
`executeAsyncScript`, since no page in this framework makes its own API
call yet — point it at a real page's own call once one exists).
`Hooks.cleanupNetworkMocks` (`@After("@web")`, declared after `tearDownUi`
for the same before-the-driver-quits reason as `cleanupDownloads`) closes
it after every scenario.

**BiDi API still evolving — check before upgrading.** This Selenium
version (`selenium.version` in `pom.xml`) ships two parallel
network-interception APIs: `org.openqa.selenium.bidi.module.Network` (used
here — the stable, callback-based shape from Selenium's own
`NetworkCommandsTest`) and a newer `org.openqa.selenium.bidi.protocol.module.Network`
(event-object based, still settling). A class disappearing from one
package and reappearing in the other on a version bump is expected, not a
bug — re-check both package names against whatever version is installed.
Separately, each browser's own BiDi network implementation is
independently still maturing: a mismatched Selenium/browser build pairing
(e.g. a very recent Chrome release the installed Selenium's bundled
CDP/BiDi support hasn't caught up to yet) can make an intercepted request
simply never fire its event — indistinguishable from a script timeout on
the Java side, and not something this code can detect or work around.
`network_mocking.feature`'s own description documents the exact version
mismatch hit while building this.

### Advanced Web BiDi — console/JS error capture

`utils.JsErrorMonitor` wraps BiDi's `LogInspector` module
(`org.openqa.selenium.bidi.module.LogInspector`) to subscribe to the
browser's own console output and uncaught JavaScript exceptions for every
`@web` scenario — no page instrumentation needed, same `webSocketUrl`
capability `DriverFactory` already requests for `NetworkMockUtil` above.
`hooks.Hooks` wires it automatically: `setUpWeb` creates one per scenario,
and `captureJsErrors` (`@After("@web")`, declared last so it runs *first*
among the `@web` `@After` hooks) reads it before the driver quits:

```java
JsErrorMonitor jsErrorMonitor = new JsErrorMonitor(DriverFactory.getDriver());
// ... interact with the page ...
jsErrorMonitor.consoleLogText();      // every console.*/exception line captured, in order
jsErrorMonitor.unignoredJsErrors();   // console.error() text + uncaught exceptions, minus the allow-list
jsErrorMonitor.close();               // detaches the BiDi listeners
```

`captureJsErrors` attaches the full console log to Allure whenever the
scenario is already failed (same place `tearDownUi` attaches the failure
screenshot/page source) **or** when a JS error is about to fail the build
(see below) — not on every green scenario, to avoid a wall of noise in the
report. Two config keys (`config/dev.properties`, overridable via `-D...`)
control the rest:

- `failOnJsError` (default `false`) — when `true`, any unignored JS error
  throws an `AssertionError` from the `@After` hook, which Cucumber treats
  as a scenario failure (and `tearDownUi`, which runs *after* this hook,
  then takes its usual failure screenshot too, since the scenario is
  already marked failed by then). Left `false` by default so turning this
  feature on doesn't retroactively fail an existing suite the moment it's
  enabled — flip it once the pages in scope are known to be clean.
- `jsErrorAllowList` — a comma-separated, case-insensitive list of
  substrings matched against each error's text; anything matching is still
  captured in the console-log attachment but never counted as a failure
  (e.g. a known, harmless third-party script error). Ships with
  `favicon.ico,ERR_BLOCKED_BY_CLIENT` as a starting example.

Generic steps already exist in `steps.ConsoleLogSteps` — `the page logs a
console error "<msg>"`, `the page throws an uncaught JavaScript error
"<msg>"`, `the browser console should report a JS error containing
"<text>"` / `an uncaught JS error` / `no JS errors`, `the browser console
log should contain "<text>"` — see `js_error_capture.feature` (tagged
`@bidi`). Its "uncaught exception" scenario only asserts *that* an error
was captured, not its message: a real run showed Chrome's BiDi bridge
reports uncaught exceptions as a bare `"Uncaught Error"`, dropping the
thrown `Error`'s own message entirely — another concrete instance of the
"BiDi API still evolving" caveat above, not a bug in this code.

### Advanced Web BiDi — network performance assertions

`utils.NetworkPerformanceMonitor` wraps BiDi's Network module
(`org.openqa.selenium.bidi.module.Network` — same module `NetworkMockUtil`
uses) to passively time and record the status of every request/response a
`@web` scenario makes, by correlating `onBeforeRequestSent`/
`onResponseCompleted`/`onFetchError` events on their shared `requestId`.
Unlike `NetworkMockUtil`, it never calls `addIntercept` — it only
subscribes to plain event notifications, which fire regardless of any
intercept — so it keeps working even in an environment hitting the
Chrome/Selenium BiDi-version gap documented above, which is specific to
*blocking* interception.

`hooks.Hooks` wires it the same way as `JsErrorMonitor`: `setUpWeb` creates
one per scenario, and a new `captureNetworkPerformance` (`@After("@web")`,
declared last of all) reads it before the driver quits — but unlike
`captureJsErrors`, it attaches a "Network Performance" report (request
count, the 5 slowest requests, and any failed ones) to Allure for **every**
`@web` scenario, not only a failed one, since the DoD here is "slow or
failing calls are visible in every web run":

```java
NetworkPerformanceMonitor networkPerformanceMonitor = new NetworkPerformanceMonitor(DriverFactory.getDriver());
// ... interact with the page ...
networkPerformanceMonitor.slowest(5);                 // top N slowest completed requests
networkPerformanceMonitor.slowerThan(10_000);          // completed requests over a given threshold (ms)
networkPerformanceMonitor.failedRequests();            // 4xx/5xx + network-level failures, minus the allow-list
networkPerformanceMonitor.close();                     // detaches the BiDi listeners
```

Generic steps already exist in `steps.NetworkPerformanceSteps` — `no
request should take longer than <n> seconds`, `no network response should
be a 4xx or 5xx error`, and `a 4xx or 5xx response should have been
detected` — see `network_performance.feature` (tagged `@bidi`). No setup
step is needed first (unlike `NetworkMockSteps`' `network mocking is
enabled`) — every `@web` scenario already has a monitor running.

A real run against `the-internet.herokuapp.com` (this suite's own test
site) surfaced a genuine, reproducible third-party noise source: it fires
an Optimizely analytics beacon on every page load that fails DNS
resolution (`ERR_NAME_NOT_RESOLVED`) in this sandbox. `networkErrorAllowList`
(`config/dev.properties`, same comma-separated/case-insensitive-substring
convention as `JsErrorMonitor`'s `jsErrorAllowList`) filters that out of
`failedRequests()` — without it, `network_performance.feature`'s "no
failed responses" scenario would be flaky depending on exactly when that
beacon's failure event happened to arrive relative to the assertion.

### Self-healing locators (Healenium)

`utils.DriverFactory` can wrap a `@web` driver in
[Healenium](https://github.com/healenium/healenium-web)'s `SelfHealingDriver`
proxy, so a locator that breaks because the DOM changed gets a best-effort
replacement at runtime instead of just failing the scenario — and every
attempt (healed or not) is recorded in Healenium's own backend for a human to
review, rather than silently patched and forgotten.

**It's off by default.** Set `selfHealingEnabled=true` in
`config/<env>.properties` (`utils.DriverFactory#maybeWrapForSelfHealing`) to
turn it on for `@web` scenarios — mobile/desktop drivers are never wrapped.
Turning it off again (the default) means `DriverFactory` hands back the plain
driver, so nothing about Healenium is even on the classpath at runtime for
those scenarios.

**Backend setup (one-time, local or CI):**

```bash
docker compose -f docker-compose-healenium.yml up -d
```

This starts `hlm-backend` (port 7878) and its Postgres store. Pin an exact
`healenium/hlm-backend` tag (see the file's own comment) before relying on
this in CI — it currently runs `latest` for local-dev convenience only.

**Library tuning** lives in `src/test/resources/healenium.properties`
(`recovery-tries`, `score-cap`, `hlm.server.url`, etc. — read from the
classpath, separate from this project's own `config/*.properties`). `heal-
enabled` there is Healenium's own flag and only matters once
`selfHealingEnabled=true` actually wrapped the driver; it can also be
overridden per-run without editing the file via `-Dheal-enabled=false`.

**Reviewing healing reports** — this is the actual Definition of Done here
("healed locators are reported and tracked, not silently ignored"), so it
needs a habit, not just the toggle: after a self-healing run, check
`hlm-backend`'s report (`http://localhost:7878`, or the
[`healenium-report-mvn`](https://github.com/healenium/healenium-report-mvn)
plugin's output for a Maven-driven run) for anything it healed, and update
the real `@FindBy`/`@AndroidFindBy` locator in the page/screen object to
match — treat a healed locator as a TODO, not a fix. A locator that keeps
getting healed run after run means the underlying page/app changed and the
source should be updated, not left to Healenium indefinitely.

**Known, not-yet-verified caveat:** this project's own BiDi features
(`NetworkMockUtil`/`JsErrorMonitor`/`NetworkPerformanceMonitor`, all wired
into every `@web` scenario via `hooks.Hooks`) haven't been exercised together
with a wrapped `SelfHealingDriver` against a live `hlm-backend` in this
environment (no Docker available here to run the backend). Before relying on
both at once, confirm `NetworkPerformanceMonitor`'s
`org.openqa.selenium.bidi.module.Network` module still initializes correctly
against the wrapped driver — see the comment on
`DriverFactory#maybeWrapForSelfHealing`.

### AI-assisted failure triage

Every run's failed/broken scenarios are automatically grouped by likely root
cause into five categories: **Product bug**, **Locator problems**,
**Timeout problems**, **Environment problems**, **Data problems** (plus
Allure's own **Ignored tests** bucket for skips). This happens two ways, kept
in sync by hand:

- **`src/test/resources/allure/categories.json`** — Allure's native
  categories feature. Open the generated Allure report's "Categories" tab
  after any run to see failures grouped this way, no extra step needed.
- **`reporting.FailureTriageReport`** — re-applies the same regexes itself
  (scanning `target/allure-results/*-result.json` directly) and writes one
  consolidated `target/allure-results/failure-triage-summary.json` for the
  whole run, logging a per-category count. Wired into
  `hooks.Hooks#globalTeardown` (`@AfterAll`), so a plain `mvn test` always
  produces it — this is what actually satisfies the DoD ("every failed run
  includes a categorised failure summary"), with no LLM, network call, or
  config needed.

Category logic (see the `Category` enum in `FailureTriageReport` and the
matching entries in `categories.json` — **update both together**):

| Category | Matched on |
|---|---|
| Product bug | `AssertionError` anywhere in the trace — the app's actual behavior violated an expectation |
| Locator problems | A direct Selenium element exception (`NoSuchElementException`, `StaleElementReferenceException`, etc.), or a `TimeoutException` raised from inside `utils.WaitUtils` — this framework's explicit-wait helper, so a wait timing out there means "the locator/element wasn't there/ready," not a slow network |
| Timeout problems | A `TimeoutException` raised from a raw WebDriver command (`RemoteWebDriver.get`, `executeAsyncScript`, `JdkHttpClient`) rather than through `WaitUtils` — a slow page load or script, not a bad locator |
| Environment problems | `ConfigurationException`, `RetryExhaustedException`, `WebDriverException`, `SessionNotCreatedException`, a connection-level exception (`ConnectException`/`UnknownHostException`/etc.) |
| Data problems | `TestDataException`, malformed JSON/number parsing from a test data file |

This is a heuristic, not a guarantee — e.g. a broken locator that happens to
hang on a raw command instead of a `WaitUtils` call would land in "Timeout
problems" instead of "Locator problems." Treat a mis-categorised failure as a
sign the regex needs tightening, not as the triage being wrong to trust.

Because `hooks.Hooks#globalTeardown` only fires once Cucumber's own suite
finishes, its summary may miss failures from other `testng.xml` test classes
(e.g. `tests.LoginTest`) still running in a different parallel thread. For a
summary covering the *entire* run, re-run it after `mvn test` exits:

```bash
mvn exec:java -Dexec.mainClass=reporting.FailureTriageReport
```

**Optional LLM summary** (checklist item: "optionally send failure logs to
an LLM for summaries") — `ai.LlmFailureSummarizer` turns
`failure-triage-summary.json` into a short natural-language write-up (likely
root cause + suggested next step per category). It is **off by default**
(`aiFailureSummaryEnabled=false`) and, per [`CLAUDE.md`](CLAUDE.md)
"Keeping AI out of CI," **never runs automatically** — it's a manual,
development-time step, not a hook or Maven-phase binding:

```bash
mvn exec:java -Dexec.mainClass=ai.LlmFailureSummarizer
```

To use it: set `aiFailureSummaryEnabled=true` plus `llmApiUrl`/`llmModel` in
`config/<env>.properties` (or via `-D`), and `LLM_API_KEY` as a real
environment variable or local `.env` entry — **never** in a committed
`.properties` file, see [`SECRETS.md`](SECRETS.md). It targets a generic
OpenAI-compatible `/chat/completions` request/response shape (also spoken by
Azure OpenAI and many self-hosted LLM gateways); adjust
`LlmFailureSummarizer.buildRequestBody`/`extractReply` if your endpoint's
schema differs. With the toggle off, or any of those three missing, it logs
why it's skipping and exits cleanly — it never errors a build over a missing
or misconfigured LLM endpoint.

### Accessibility testing (axe-core)

`utils.AccessibilityChecker` runs an [axe-core](https://github.com/dequelabs/axe-core-maven-html)
scan (`com.deque.html.axe-core:selenium`) against the current page and
filters the result down to violations at or above the impact levels this
project treats as build-relevant. `steps.AccessibilitySteps` exposes it as a
single generic step:

```gherkin
@web @a11y
Scenario: The login page has no critical accessibility violations
  Given the user is on the login page
  Then the page should have no critical accessibility violations
```

- **Rule set**: `a11yTags` (`config/dev.properties`) — axe-core's own tag
  names, comma-separated. Default: `wcag2a,wcag2aa,wcag21aa,best-practice`.
- **Impact level**: `a11yFailImpacts` — which impact levels actually fail the
  step's assertion. Default: `critical,serious` — anything axe-core finds
  below that (e.g. `moderate`/`minor`) is still in the attached report, it
  just doesn't fail the scenario.
- **Allure report**: every violation axe-core found (not just the
  fail-worthy ones) is attached as a JSON file — "Accessibility Violations
  (axe-core)" — by `hooks.Hooks#attachAccessibilityReport` (`@After("@a11y")`),
  regardless of whether the scenario passed or failed, so a borderline
  (`moderate`) issue below the fail threshold is still visible for review.
- **Dedicated suite**: tag any accessibility scenario `@a11y` alongside its
  platform tag (`@web @a11y`) — see `GHERKIN_GUIDE.md`'s suite tags table.
  Run just that suite with `-Pa11y` or
  `-Dcucumber.filter.tags="@a11y"` (see `src/test/resources/features/accessibility.feature`
  for the two scenarios covering this suite's key pages today — the login
  page and the secure area reached after logging in).

### Visual regression testing (AShot)

`utils.VisualRegressionChecker` takes a page/element screenshot via
[AShot](https://github.com/pazone/ashot) (`ru.yandex.qatools.ashot:ashot`)
and pixel-diffs it against a committed baseline image. **Open source** was
chosen over a paid Applitools/Percy-style service — no extra account, no
per-run cost, but also no hosted dashboard, so baseline storage/approval is
handled as plain files instead:

- **Baseline storage**: `src/test/resources/visual-baselines/<name>.png` —
  committed to git like any other test fixture.
- **Approval process**: there's no separate UI — a baseline is approved the
  same way as any other code change, as a diff in a pull request.
  - A baseline that doesn't exist yet is created automatically on first run
    (nothing to compare against) — the scenario **passes**, but the new PNG
    still needs a human to look at and commit.
  - To intentionally replace an existing baseline after a real UI change,
    re-run with `updateVisualBaselines=true` (`config/dev.properties` or
    `-DupdateVisualBaselines=true`), then review and commit the changed
    file(s) — leave this `false` day to day, or a real regression would
    silently become the new "correct" baseline instead of failing.

```gherkin
@web @visual
Scenario: The login page matches its visual baseline
  Given the user is on the login page
  Then the page should match its visual baseline "login-page"
```

- **Page or element**: `the page should match its visual baseline "<name>"`
  diffs the whole page; `the "<css selector>" element should match its
  visual baseline "<name>"` diffs just that element (a raw CSS selector,
  not a page-object reference — a deliberate, generic utility step usable
  against any page, the same pattern as `steps.NetworkMockSteps`' `the user
  visits "<url>"`).
- **Ignoring dynamic areas** (dates, ads, anything that legitimately
  changes between runs): add `ignoring:` plus a single-column data table of
  CSS selectors —

  ```gherkin
  Then the page should match its visual baseline "dynamic-content-page" ignoring:
    | #content |
  ```

  See `src/test/resources/features/visual_regression.feature` for a real
  example against a page whose own content is randomised on every load.
- **Tolerance**: `visualDiffThreshold` (`config/dev.properties`) — max
  differing pixels still counted as a match, for anti-aliasing/font-render
  noise between runs/machines. Default `0` (any detected difference fails).
- **Allure report**: on a real (non-baseline-creating) comparison, the
  baseline, actual, and (if it didn't match) marked-diff PNGs are all
  attached to Allure by `hooks.Hooks#attachVisualRegressionReport`
  (`@After("@visual")`) — whether the scenario passed or failed.
- **Dedicated suite**: tag any visual scenario `@visual` alongside its
  platform tag (`@web @visual`) — see `GHERKIN_GUIDE.md`'s suite tags table.
  Run just that suite with `-Pvisual` or `-Dcucumber.filter.tags="@visual"`.

### Email, OTP and 2FA automation

`email.EmailReader` fetches a received email over **real IMAP** (Jakarta
Mail + Angus Mail — the actual protocol implementation, the same library a
production app would use), searches by recipient/subject, and extracts a
verification link/code from the body. `utils.TotpGenerator` implements the
real TOTP (RFC 6238) algorithm, so it generates the exact 6-digit code a
real authenticator app (Google Authenticator, Authy, etc.) would be showing
right now for a given shared secret.

```gherkin
@api @email @smoke
Scenario: A new user's registration email is received and its link/code are extracted
  When a new user registers with email "new.user@example.test"
  Then a confirmation email should arrive for "new.user@example.test" with subject "Confirm your account"
  And the confirmation email's verification link should start with "https://"
  And the confirmation email's verification code should be a 6-digit number
```

Tagging a scenario `@email` activates `hooks.EmailTestInfraHooks`, which
starts an in-process, pure-Java fake SMTP/IMAP server
([GreenMail](https://github.com/greenmail-mail-test/greenmail)) once per
run — no native binary, no Docker — and points `email.EmailReader` at it via
`smtpPort`/`mailImapHost`/`mailImapPort` system properties, the same "zero
setup on dev" idea as `hooks.NoSqlTestInfraHooks`'s embedded fake
MongoDB/Redis. Point `mailImapHost`/`mailImapPort` at a real mailbox via
config to run the exact same steps against it instead.

- `steps.EmailSteps`' `a new user registers with email "<address>"` stands
  in for a real application's backend sending this email on sign-up — this
  framework has no application of its own to drive, the same reasoning as
  `steps.NoSqlSteps`' `a document is inserted into the "<collection>"
  collection` standing in for a real app writing to the database. It also
  registers the recipient as a mailbox user (`hooks.EmailTestInfraHooks
  .registerMailbox`) — GreenMail accepts SMTP mail for any address, but
  **real IMAP login still needs a registered user/password**, so this has
  to happen before the step that reads it back.
- `EmailReader.extractLinks(body)` / `EmailReader.extractVerificationCode(body)`
  are plain regex (`https?://\S+` / a standalone 6-digit number) — reusable
  against any email body, real or fake.
- **2FA**: `TotpGenerator.generateSecret()` produces a fresh Base32 shared
  secret (what a real app would encode into an enrollment QR code);
  `TotpGenerator.currentCode(secret)` produces the current 6-digit code for
  it — the value a 2FA login step would type into the code field;
  `TotpGenerator.isValid(secret, code)` verifies one, with the small
  clock-drift tolerance `DefaultCodeVerifier` allows by default.

### Message queue testing (Kafka / RabbitMQ / MQ)

`mq.MessageQueueClient` is a real JMS producer/consumer (Jakarta Messaging +
[Apache ActiveMQ Artemis](https://activemq.apache.org/components/artemis/)'
own client — the actual protocol implementation, the same library a
production app would use), so a scenario can validate an **action → event
flow**: trigger an action, then assert a specific event (by type and field
value) actually got published.

```gherkin
@api @mq @smoke
Scenario: A user registration action publishes a RegistrationCompleted event
  Given the "user-events" queue is being observed
  When the user completes registration with email "new.user@example.test", publishing to "user-events"
  Then an event "RegistrationCompleted" should be published to "user-events" with field "email" equal to "new.user@example.test"
```

Tagging a scenario `@mq` activates `hooks.MessageQueueTestInfraHooks`, which
starts an in-process, pure-Java **embedded Artemis broker** once per run —
no native binary, no Docker, no Kafka/RabbitMQ cluster to stand up — and
points `mq.MessageQueueClient` at it via an `mqUrl` system property, the
same "zero setup on dev" idea as `hooks.EmailTestInfraHooks`'/
`hooks.NoSqlTestInfraHooks`'s embedded fakes. Point `mqUrl` at a real
broker's JMS endpoint via config (e.g. Artemis/ActiveMQ directly, or Kafka/
RabbitMQ through a JMS bridge) to run the exact same steps against it
instead.

- `steps.MessageQueueSteps`' `the user completes registration with email
  "<address>", publishing to "<queue>"` stands in for a real application
  publishing this event as a side effect of the action — this framework has
  no application of its own to drive, the same reasoning as
  `steps.NoSqlSteps`'/`steps.EmailSteps`' own simulated-action steps.
- `Given the "<queue>" queue is being observed` opens a
  `mq.MessageQueueClient.Listener` **before** the action runs — a JMS
  consumer with its own `MessageListener` collecting every message it sees
  from that point on, stashed in `ScenarioContext` (keyed by queue name) so
  the later `Then` step can search it. `hooks.Hooks#closeQueueListeners`
  (`@After("@mq")`) closes every listener a scenario opened.
- **Awaitility** (`Then an event "<type>" should be published to "<queue>"
  with field "<field>" equal to "<value>"`) polls that listener's collected
  messages for up to 10 seconds via `Awaitility.await().atMost(...)
  .untilAsserted(...)` — a published event is inherently asynchronous
  (there's no guarantee it's already arrived the instant the triggering
  action returns), so this is a real async assertion, not a blocking
  request/response check.

### Service virtualization (WireMock)

`hooks.WireMockTestInfraHooks` starts a [WireMock](https://wiremock.org/)
server so a scenario can stub an unstable or paid third-party API instead of
depending on its real availability — zero code changes to the real API
client (`api.clients.ObjectClient`), since it already re-reads
`restfulApiBaseUrl` from config on every call.

```gherkin
@api @wiremock @smoke
Scenario: A stub registered dynamically for this scenario is returned
  Given the third-party API stubs a GET to "/objects/wiremock-demo" returning status 200 and body:
    """
    {
      "id": "wiremock-demo",
      "name": "Stubbed Object",
      "data": { "source": "wiremock-stub" }
    }
    """
  When the object with id "wiremock-demo" is requested
  Then the stubbed object's "name" field should be "Stubbed Object"
```

- **Standalone in Docker**: `docker-compose-wiremock.yml` runs WireMock as a
  genuinely standalone container (`docker compose -f
  docker-compose-wiremock.yml up -d`), mounting this repo's own
  `src/test/resources/wiremock/` directory — so it serves the exact same
  stubs as the embedded server below, whichever one is actually running.
- **Default (local dev)**: tagging a scenario `@wiremock` activates
  `hooks.WireMockTestInfraHooks`, which starts an **embedded** WireMock
  server instead (no Docker needed) loaded from that same directory — zero
  external setup, the same idea as this project's other embedded fakes
  (Mongo/Redis/GreenMail/Artemis).
- **Stub mappings stored in the repo**:
  `src/test/resources/wiremock/mappings/*.json` (WireMock's own file-based
  mapping format) — loaded automatically on startup, either way. See
  `get-committed-demo-object.json` and this feature's second scenario,
  which relies purely on that committed mapping with no dynamic
  registration at all.
- **Dynamically registering a stub per scenario**:
  `steps.WireMockSteps`' `the third-party API stubs a GET to "<path>"
  returning status <n> and body:` calls `WireMockServer.stubFor(...)`
  (WireMock's own Java DSL) directly at runtime — for a response that's
  specific to one scenario rather than a reusable committed mapping.
  `hooks.WireMockTestInfraHooks#resetToCommittedMappings` (`@After
  ("@wiremock")`) clears any dynamically-registered stub afterward, so the
  next `@wiremock` scenario starts from the same committed baseline.
- **Environment toggle between real and mocked dependencies**:
  `thirdPartyApiMode` (`config/dev.properties`) — `mock` (the default for
  `@wiremock` scenarios) redirects `restfulApiBaseUrl` at the running
  WireMock server; `real` leaves it pointed at the live third-party API, so
  the *exact same* scenario can be run against either one by changing one
  config value, not the feature file or step definitions.

### Contract testing (Pact)

Consumer-driven contract testing (Pact JVM, framework-agnostic `au.com.dius.pact:consumer`
module — no JUnit5 needed, driven directly from a Cucumber step like everything else in this
project): `steps.PactConsumerSteps` defines the request/response shape
`api.clients.ObjectClient` expects from the Objects API, runs it against Pact's own mock
server, and asserts the real client call satisfies it.

```gherkin
@api @pact @smoke
Scenario: The object client's contract with the Objects API is honoured
  Given a consumer contract expects "AutomationFramework" calling "ObjectsApi" for a GET to "/objects/pact-demo" to return status 200 and body:
    """
    {"id": "pact-demo", "name": "Pact Demo Object", "data": {"source": "pact-contract"}}
    """
  Then the real object client call matches that contract
```

On success this writes a real contract file,
`target/pacts/AutomationFramework-ObjectsApi.json` — run it with `-Ppact` (`mvn test -Ppact`).

**Honesty about what "provider" means here**: this project is a *consumer* of third-party APIs
(`api.restful-api.dev`, etc.) that this team doesn't own — there's no real "ObjectsApi" service
of our own to run provider verification against. So "the provider" for this demo is
[WireMock](https://wiremock.org/) (see "Service virtualization (WireMock)" above), loaded with
a stub mapping (`get-pact-demo-object.json`) that matches this *exact* recorded interaction —
a legitimate, commonly-used Pact pattern for verifying a contract against an already-running
stand-in rather than the real provider's own source. In a real internal service's own repo,
"the provider" would be that team's actual running service, verified in *their* pipeline, not
a stub in this one.

- **Provider verification**: the `au.com.dius.pact.provider:maven` plugin, bound to the
  `pact-verify` profile (not the default build — it needs "ObjectsApi" already reachable):

  ```bash
  mvn test -Ppact                                  # generates target/pacts/*.json
  docker compose -f docker-compose-wiremock.yml up -d
  mvn verify -Ppact-verify                          # fails the build on a contract break
  ```

  (the pact source is declared as `pactUrl`, a `file:` URL — the plugin's `Consumer` config
  class has no `pactFile` field, despite that being a common guess/older-docs name.)

  `azure-pipelines.yml` wires this in as a required (non-`continueOnError`) stage after the
  main test run — see its "Contract testing (Pact)" steps — so a contract break fails the
  pipeline before any later integration/deploy stage would pick up the regression, per this
  layer's Definition of Done.
- **Pact Broker**: `docker-compose-pact-broker.yml` runs a self-hosted
  [Pact Broker](https://docs.pact.io/pact_broker) (+ Postgres) for storing/sharing contracts
  between consumer and provider teams — UI/API at `http://localhost:9292` once started. Publish
  this project's generated contracts to it with `mvn pact:publish -DpactBrokerUrl=... 
  -DprojectVersion=...` (see the plugin's `publish` goal). The pipeline's publish step only
  runs once a `PACT_BROKER_URL` pipeline variable is actually set up — it never breaks the
  build over a broker that isn't provisioned.

**Not verified end-to-end in this sandbox**: Docker wasn't available here to actually run
WireMock/the broker. `mvn test -Ppact` was run and confirmed to produce a real
`target/pacts/AutomationFramework-ObjectsApi.json`. `mvn verify -Ppact-verify` was also run
(without WireMock up) to confirm the plugin wiring itself: it correctly loaded that pact file,
identified the `a GET to /objects/pact-demo` interaction, and failed only with `Connection
refused: getsockopt` against `http://localhost:8089` — not a configuration error — proving the
mechanism is wired correctly and really would fail the build the moment a contract breaks.
Confirm the full pass (WireMock actually up and matching) once Docker is available.

### GraphQL and gRPC support

**GraphQL** is just HTTP, so `api.clients.GraphQlClient` is a thin REST Assured
wrapper: it POSTs `{"query": ..., "variables": ...}` to `graphqlApiBaseUrl`
and hands back the raw REST Assured `Response`, so a step extracts whichever
fields its own query asked for via `response.jsonPath()`.

```gherkin
@api @graphql @smoke
Scenario: Querying a country by code returns its name and capital
  When a GraphQL query for country "US" requesting "name" and "capital" is executed
  Then the GraphQL response's "name" field for the country should be "United States"
  And the GraphQL response's "capital" field for the country should be "Washington D.C."
```

`graphqlApiBaseUrl` defaults to the public
[Countries GraphQL API](https://countries.trevorblades.com/) — a real
public demo API, no mock needed, the same approach as `apiBaseUrl`/
`restfulApiBaseUrl` elsewhere in this project.

**gRPC** needs real generated stubs, not just an HTTP call. `src/main/proto/greeter.proto`
defines a sample `Greeter` service; the `protoc-jar-maven-plugin` build plugin (bound to every
build, no profile needed) generates `grpc.greeter.HelloRequest`/`HelloReply`/`GreeterGrpc`
(message classes + gRPC stub) into `target/generated-sources/protobuf/` via two output targets
— `java` (protobuf messages) and `grpc-java` (the gRPC stub itself). `grpc.GrpcClient` wraps a
`ManagedChannel` + `GreeterGrpc.GreeterBlockingStub` against whatever `grpcHost`/`grpcPort`
config points at.

(`org.xolstice:protobuf-maven-plugin` was tried first — its own temporary-proto-file-directory
cleanup repeatedly failed on this Windows dev machine with a different locked file each retry,
looking like antivirus-scan-during-delete rather than a one-off. `protoc-jar-maven-plugin` runs
protoc via an embedded jar rather than extracting/cleaning up a native executable's temp
working directory, so it doesn't hit that failure mode — confirmed by actually running it.)

```gherkin
@api @grpc @smoke
Scenario: Calling SayHello returns a greeting with the given name
  When a gRPC SayHello call is made with name "World"
  Then the gRPC greeting should be "Hello, World!"
```

Tagging a scenario `@grpc` activates `hooks.GrpcTestInfraHooks`, which starts
an in-process embedded gRPC server implementing `Greeter` (standing in for a
real application's gRPC server — this framework has no application of its
own to drive, same reasoning as `hooks.EmailTestInfraHooks`'/
`hooks.MessageQueueTestInfraHooks`'s embedded fakes) and points
`grpc.GrpcClient` at it via system properties — no external process, same
"zero setup on dev" idea as this layer's other embedded fakes. Point
`grpcHost`/`grpcPort` at a real gRPC server via config to run the exact same
steps against it instead.

Adding another `.proto` file: drop it under `src/main/proto/`, give it a
distinct `java_package` (so generated classes don't collide with
`grpc.greeter.*`), and the same two protoc goals generate its stubs on the
next build — no other pom.xml change needed.

### SSH and server utilities

`ssh.SshClient` is a real SSH/SCP client ([SSHJ](https://github.com/hierynomus/sshj) — the
actual protocol implementation, the same library a production deployment/ops tool would use), so
a scenario can verify server-side state directly: run a command, tail a log file, and download a
file over SCP.

```gherkin
@api @ssh @smoke
Scenario: Running a command and tailing a log over a real SSH session
  Given the server log "app.log" contains:
    """
    2026-01-01 10:00:00 INFO  Application started
    2026-01-01 10:00:01 INFO  Listening on port 8080
    2026-01-01 10:00:02 ERROR Failed to connect to payment-service
    """
  And I connect to the server over SSH
  When I run the command "cat app.log" on the server
  Then the command output should contain "Application started"
  When I tail the last 2 line(s) of log "app.log"
  Then the server log should contain "Failed to connect to payment-service"
```

Tagging a scenario `@ssh` activates `hooks.SshTestInfraHooks`, which starts an in-process,
pure-Java **embedded SSH server** ([Apache MINA SSHD](https://mina.apache.org/sshd-project/))
once per run — no native `sshd`, no Docker — and points `ssh.SshClient` at it via
`sshHost`/`sshPort`/`sshUsername`/`sshPassword` system properties, the same "zero setup on dev"
idea as this layer's other embedded fakes. Point `sshHost`/`sshPort`/`sshUsername` at a real
server via config to run the exact same steps against it instead, authenticating with either a
private key (`sshPrivateKeyPath`, a path to a key file that lives **outside this repo** — a key
is never committed) or the `SSH_PASSWORD` secret (see `SECRETS.md`) when no key path is set.

- **Running commands**: `ssh.SshClient#run` opens a fresh exec channel per call and returns a
  `CommandResult` (stdout/stderr/exit status). `#tailLog` is a small convenience over `run` that
  sends the exact `tail -n <N> <file>` a real Linux host would run.
- **Exec on the embedded server**: rather than shelling out to the host OS (which would make
  `@ssh` scenarios behave differently on Windows vs. Linux CI), the embedded server's exec
  channel is served by `hooks.ServerLogCommand` — a small in-JVM handler that understands exactly
  `cat <file>` and `tail -n <N> <file>` by reading from its own root directory in pure Java. A
  real server needs no such shim; `ssh.SshClient` sends the identical command either way.
- **Downloading files**: `ssh.SshClient#downloadFile` uses SSHJ's real SCP client
  (`newSCPFileTransfer().download(...)`) — genuine SCP protocol traffic against the embedded
  server's `sshd-scp` module (or a real server's `scp`/`sshd`).
- **Fixture setup**: `steps.SshSteps`' `the server log "<file>" contains:` stands in for a real
  application/deployment writing a log file on the server — this framework has no application of
  its own to drive, the same reasoning as `steps.NoSqlSteps`'/`steps.EmailSteps`' own
  simulated-action steps. It writes straight into `hooks.SshTestInfraHooks#serverRootDir`, the
  directory the embedded server's SFTP/SCP file system is rooted at
  (`VirtualFileSystemFactory`), so the file is immediately visible over SSH.
- **Credential storage**: `sshHost`/`sshPort`/`sshUsername`/`sshPrivateKeyPath` are non-secret
  config (`dev.properties`) — only a *path* to a key file, never key material or a password, is
  ever committed. The password (`SSH_PASSWORD`) and an encrypted key's passphrase
  (`SSH_PRIVATE_KEY_PASSPHRASE`) are secrets, resolved only via `ConfigReader`'s env var/`.env`
  chain — see `SECRETS.md`. The embedded test server's own fixed credential
  (`hooks.SshTestInfraHooks.TEST_USERNAME`/`TEST_PASSWORD`) is not a real secret — it only
  authenticates against this in-memory fake server for the lifetime of the test JVM, the same
  idea as `hooks.EmailTestInfraHooks.TEST_MAILBOX_PASSWORD`.

### Performance testing (Gatling)

`gatling.ObjectApiScenarios` defines a load-test scenario that reuses this framework's own
production code the same way a real load target would: the `/objects` endpoint shape
`api.clients.ObjectClient` wraps, the actual request POJO (`api.models.request.CreateObjectRequest`,
serialized via Jackson — not a hand-rolled JSON string), and the same unique-data generator
(`testdata.TestDataGenerator`) the functional API suite uses. Two `Simulation` subclasses run that
same scenario at different load profiles:

- **`gatling.ObjectApiSmokeLoadSimulation`** — a handful of users (`rampUsers(5).during(10s)`),
  strict thresholds (p95 response time < 500ms, 0% failed requests). Confirms the baseline is
  healthy before a heavier run.
- **`gatling.ObjectApiStressSimulation`** — ramps the arrival rate well past the smoke baseline
  (`rampUsersPerSec(1).to(50).during(30s)`), looser thresholds (p95 < 2000ms, ≤1% failed requests)
  — a stress test's point is to confirm the system degrades gracefully under load it isn't sized
  for, not to demand smoke-load latency at 10x the traffic.

```java
global().responseTime().percentile(95).lt(500),
global().failedRequests().percent().lte(0.0)
```

Run either one directly:

```
mvn gatling:test -Dgatling.simulationClass=gatling.ObjectApiSmokeLoadSimulation
mvn gatling:test -Dgatling.simulationClass=gatling.ObjectApiStressSimulation
```

The `gatling-maven-plugin` build plugin is deliberately bound to no phase/goal, so a plain
`mvn test` never runs these — they're invoked explicitly, the same way `mvn verify -Ppact-verify`
is a separate step from the main suite. `failOnError` defaults to `true` for this plugin, so a
breached threshold assertion fails that Maven invocation's exit code — see "In CI" below for how
the pipeline surfaces that as its own failing stage.

**Why an embedded WireMock stub, not the real public sandbox**: this project's functional API
tests point at the real public `api.restful-api.dev` sandbox (`ObjectClient`'s normal target),
which is fine for occasional functional assertions but not for load-test traffic — repeatedly
ramping tens of requests/second at a shared third-party free service would be irresponsible and
could get this project rate-limited or banned. Each simulation's `before()`/`after()` instead
starts/stops its own embedded WireMock server (`ObjectApiScenarios#startStubbedBackend`) stubbing
the same three `/objects` calls — Gatling forks a separate JVM per simulation run, so it can't
share `hooks.WireMockTestInfraHooks`' Cucumber-run instance, hence the independent copy here. This
still genuinely load-tests the real HTTP path (Gatling's actual async HTTP engine, real sockets,
real JSON (de)serialization) — only the backend responding is a local stub, not a correctness gap
in the load test itself, which asserts on timing/error-rate, not business logic.

**Adding another simulation**: write a new `*Simulation` class under `src/test/java/gatling/`,
reusing `ObjectApiScenarios`' scenario/protocol builders (or a new sibling scenario class, for a
different endpoint) and run it the same way via `-Dgatling.simulationClass=...`.

### Security scanning (OWASP ZAP)

`security.ZapClient` wraps OWASP ZAP's official Java API client (`org.zaproxy:zap-clientapi`) to
drive a real ZAP daemon running in Docker — unlike every other integration in this project, there
is no pure-Java embeddable fake for ZAP, so this card genuinely needs the container:

```
docker compose -f docker-compose-zap.yml up -d
```

With `zapEnabled=true` (`-DzapEnabled=true`, default `false` — see dev.properties),
`utils.DriverFactory` and `api.specs.RequestSpecFactory` both route their traffic (browser and
REST Assured respectively) through ZAP as an HTTP/HTTPS proxy. ZAP's **passive** scanner analyzes
that proxied traffic automatically as it flows through — nothing here triggers an active
scan/spider (that would be a deliberate attack against whatever's on the other end, not what this
card asks for: "run passive security scans while UI and API tests execute"). `hooks.ZapTestInfraHooks`
fails the suite fast with a clear message if the ZAP daemon isn't actually reachable, rather than
letting every scenario fail one-by-one with an opaque proxy-connection error.

**Generating the report and enforcing fail criteria** is a separate explicit step
(`security.ZapReportGenerator`), run the same way as `ai.LlmFailureSummarizer`:

```
mvn exec:java -Dexec.mainClass=security.ZapReportGenerator -DzapEnabled=true
```

Run this *after* the full regression suite, so every scenario's proxied traffic has already been
passively scanned. It waits for ZAP's passive-scan queue to drain, writes ZAP's own HTML report to
`target/zap-report.html`, and fails (non-zero exit) if more than `zapMaxAllowedHighRiskAlerts`
(default `0`) High-risk alerts were raised. This is deliberately NOT a Cucumber `@AfterAll` hook:
Surefire runs with `testFailureIgnore=true` here (see pom.xml), so a hook throwing wouldn't
reliably fail `mvn test`/the pipeline — a separate step with its own exit code is the same
"separate explicit step" pattern already used by `-Ppact-verify` and `gatling:test`.

**Credentials**: `docker-compose-zap.yml`'s `api.key` is a throwaway, short-lived local credential
for this ephemeral container, not a real secret (same idea as `hooks.SshTestInfraHooks`' embedded
test password) — it must match `zapApiKey` in dev.properties. Never reuse that value, or put a
real ZAP instance's API key, in a committed properties file; see SECRETS.md if this is ever
pointed at a shared/real ZAP instance instead of the local container.

### Web performance audits (Lighthouse)

Runs Google's Lighthouse CLI (via `@lhci/cli`, Lighthouse CI's own wrapper) against this suite's
key pages — `.lighthouserc.json`'s `ci.collect.url` list, currently the-internet.herokuapp.com's
home page, `/login` (this suite's `baseUrl`), and `/dynamic_content` (also used by
`visual_regression.feature`). This is Node tooling, not Maven/Java — `package.json` pins
`@lhci/cli` as the only dependency, nothing else in this repo depends on Node.

```
npm ci
npm run lighthouse     # == lhci autorun
```

`lhci autorun` runs Lighthouse 3 times per URL (`numberOfRuns: 3` — the median run is what gets
asserted, smoothing out normal run-to-run noise), checks each page's performance/accessibility/seo
category score against the thresholds below, and writes every run's HTML+JSON report to
`target/lighthouse/` (`ci.upload.target: filesystem` — no Lighthouse CI *server* is set up; that
would add real infrastructure this card's Definition of Done doesn't call for). It exits non-zero
on any breached threshold — there's no separate assert step, `lhci autorun` **is** the
enforcement:

```json
"categories:performance": ["error", { "minScore": 0.5 }],
"categories:accessibility": ["error", { "minScore": 0.85 }],
"categories:seo": ["error", { "minScore": 0.7 }]
```

These thresholds were set from this suite's own real measured baseline (performance ~0.58–0.60,
accessibility 0.93–1.0, seo 0.75–0.91 across the three pages — the-internet.herokuapp.com is an
old, deliberately unoptimized demo site, hence the modest performance floor), each with some
headroom below the lowest real score seen — tune them for your own target site's actual standards.

**"Lighthouse scores are tracked per build"**: every pipeline run's `target/lighthouse/` (every
HTML/JSON report plus `manifest.json`, which summarizes every run's category scores) is published
as the `lighthouse-reports` pipeline artifact — see "In CI" below. Azure Pipelines retains each
build's artifacts, so scores are inspectable per build without needing a Lighthouse CI *server*
backend (a heavier piece of infrastructure this card's checklist didn't ask for).

**Adding another key page**: add its URL to `.lighthouserc.json`'s `ci.collect.url` array — no
code change needed.

### Test results dashboard (InfluxDB + Grafana)

`reporting.TestIntelligencePublisher` reads this run's `target/allure-results/*-result.json`
files — the same source `reporting.FailureTriageReport` already reads — and pushes one data
point per run to InfluxDB, so Grafana can chart quality trends over time:

```
docker compose -f docker-compose-test-intelligence.yml up -d
mvn exec:java -Dexec.mainClass=reporting.TestIntelligencePublisher -DinfluxEnabled=true
```

- **Pass rate, duration, flakiness trend panels**: every push writes a `test_run` point with
  `total`/`passed`/`failed`/`pass_rate`/`duration_ms`/`flaky_count`/`flaky_rate` fields.
  **Flakiness** is detected by grouping this run's Allure results by `historyId` (the same
  scenario, identified independently of which `mvn test` invocation produced it) — if the same
  `historyId` shows up with more than one distinct status (e.g. `failed` then `passed`), it's
  flaky. This naturally picks up a `scripts/rerun-failed-tests.sh` rerun (both its `mvn test`
  invocations write into the same `target/allure-results` directory, since neither uses `clean`)
  without any special-case code — `TestIntelligencePublisher` deliberately runs *after* both, not
  from a Cucumber `@AfterAll` hook, so it always sees every result file from this invocation.
- **Per-platform and per-tag breakdowns**: every Cucumber scenario's Allure result carries a
  `tag` label per Gherkin tag (`@web`, `@smoke`, `@api`, ...). `test_platform` points break pass
  rate/duration down by the five platform tags (`web`/`android`/`ios`/`desktop`/`api`); `test_tag`
  points do the same for every tag seen this run (`smoke`, `regression`, `wip`, etc.) — one is a
  filtered view of the other, not a second code path.
- **Dashboard updates automatically after each run**: Grafana is pre-provisioned (see
  `grafana/provisioning/`) with an InfluxDB datasource and the `grafana/dashboards/
  test-intelligence.json` dashboard already imported — both containers coming up is the only
  setup needed. Since the dashboard's panels query InfluxDB directly (not a snapshot), the next
  push is simply the next data point on an already-live chart; there's no separate "rebuild the
  dashboard" step. `scripts/rerun-failed-tests.sh` calls the publisher automatically at the end
  of its own run (a no-op when `influxEnabled=false`, the default); the pipeline does the same —
  see "In CI" below.

**Sharing the dashboard with the team/stakeholders** is a deliberate, separate toggle —
`dashboardShareEnabled=false` by default, so nothing is sent anywhere until a team turns it on.
Flip it to `true` and set `DASHBOARD_SHARE_WEBHOOK_URL` (a Slack or Microsoft Teams
incoming-webhook URL — see SECRETS.md) and `reporting.DashboardSharer` posts a one-line message
linking to the dashboard after every metrics push:

```
📊 Test Intelligence dashboard updated — 78/91 passed (86%). http://localhost:3000/d/test-intelligence
```

Leaving `DASHBOARD_SHARE_WEBHOOK_URL` unset is itself a second safety net even if
`dashboardShareEnabled` is accidentally left on — `DashboardSharer` just logs and skips.

**Credentials**: `docker-compose-test-intelligence.yml`'s InfluxDB admin password/token and
`grafana/provisioning/datasources/influxdb.yml`'s token are throwaway local credentials for this
ephemeral container, not real secrets (same idea as `docker-compose-zap.yml`'s `api.key`) — they
must match `influxToken` (`INFLUX_TOKEN`, see SECRETS.md) and `influxOrg`/`influxBucket` in
dev.properties. Never reuse those values, or put a real InfluxDB/Grafana instance's credentials,
in a committed file.

### Test impact analysis

`impact.TestImpactAnalyzer` resolves a PR's actual changed files down to the narrowest Cucumber
tag filter that still covers every affected area, so a PR pipeline runs a targeted subset instead
of the full regression suite:

```
git diff --name-only origin/main...HEAD | mvn -q compile exec:java -Dexec.mainClass=impact.TestImpactAnalyzer
```

**Map features and tags to application modules** — `test-impact-map.json` (repo root). Each
module lists the source path patterns that belong to it and the Cucumber tag(s) that cover it
(e.g. `ssh` → `src/main/java/ssh/**`, `src/test/java/hooks/SshTestInfraHooks.java` → `@ssh`). A
changed `*.feature` file is handled differently — its own tags are read directly from the file
(no guessing needed, it already says what it is); the map is only consulted for everything else
(production code, step defs, hooks, config).

**Detect changed modules from git diff in the pipeline** — the pipeline's own "Determine test
scope" step runs `git diff --name-only` against the PR's target branch and pipes the result into
the analyzer over stdin; `TestImpactAnalyzer` itself never calls git, it only reads a path list
from stdin (easy to test/run by hand against any path list, pipeline-independent).

**Build tag filter dynamically from changes** — for every changed path, the analyzer unions in
whichever module tags/feature tags it maps to, then ANDs the whole thing with `not @wip`:

```
(@web or @mq) and not @wip
```

Falls back to the full regression filter (`not @wip` — the same expression the `regression`
Maven profile already uses) whenever narrowing wouldn't be safe: no changed files were given,
a change matches `corePathPatterns` (shared infrastructure — `base`, `config`, `context`,
`exceptions`, `hooks.Hooks`, `pom.xml`, `azure-pipelines.yml`, etc. — too broadly-reaching to
scope), or a changed file matches NOTHING in the map at all (an unrecognised path is exactly the
case this should never silently under-test for — update `test-impact-map.json` when adding a new
package). When every changed file is purely `ignorablePathPatterns` (docs, etc.), returns a
sentinel tag (`@tia-no-tests`) that matches no real scenario, so a docs-only PR genuinely runs
nothing rather than the full suite.

**Keep full regression for nightly runs** — `azure-pipelines.yml`'s "Determine test scope" step
only narrows anything when `Build.Reason == 'PullRequest'`; a scheduled nightly run
(`Build.Reason == 'Schedule'`, see the `schedules:` trigger at the top of the file), a manual run,
or a plain CI push all get the full `not @wip` filter unconditionally — test impact analysis is
strictly a PR-pipeline speedup, never a substitute for the nightly safety net.

**Verified live** (no real PR/CI diff available locally): ran the analyzer against representative
changed-file lists covering every branch — a single-module change, a feature-file-only change, a
core/shared change, a docs-only change, an unmapped path, and a multi-module change — and against
this repo's own real `git diff` across several of this session's commits, which correctly fell
back to full regression (it touched `pom.xml`/`azure-pipelines.yml`).

**Adding a new module**: add an entry to `test-impact-map.json`'s `modules` array (path patterns +
tags) — no code change needed. Adding a new *shared*/core package instead: add its path to
`corePathPatterns`, not to a module — a module's tags only narrow a run, so putting shared
infrastructure there would under-test every other module's changes.

### Step definitions

Add a `<Feature>Steps.java` class under `steps/` — it's auto-discovered
(the `glue` array in `CucumberTestRunner`/`RerunTestRunner` already covers
the whole `steps` package). Constructor-inject `context.ScenarioContext` to
share state with other step classes in the same scenario (PicoContainer
gives every class that asks for it the same instance, per scenario):

```java
public class WidgetSteps {
    private final ScenarioContext scenarioContext;

    public WidgetSteps(ScenarioContext scenarioContext) {
        this.scenarioContext = scenarioContext;
    }

    @When("the user fetches widget {string}")
    public void theUserFetchesWidget(String id) {
        scenarioContext.set("lastResponse", widgetClient.getWidgetRaw(id));
    }
}
```

Method names mirror the Gherkin step text 1:1, camelCased. There's no typed
shared-state class beyond `ScenarioContext`'s string-keyed map today — pick
a key name that doesn't collide with existing ones in other step classes.

### Test data

Add a file under `testdata/{env}/` (same filename across `dev`/`qa`/`staging`
— `TestDataReader` resolves the path from the active `env`). JSON keyed by
record name, CSV/Excel keyed by a `key` column — read it via
`TestDataReader.readJsonEntry`/`readCsvEntry`/`readExcelEntry`. Add a
matching POJO under `testdata.model`. For generated (not fixed) data, use
`TestDataGenerator` (wraps Datafaker) to avoid colliding with other runs
against a shared sandbox.

### Hooks / new platform tags

If you're introducing an entirely new platform (not just a new
page/screen/client under the existing `@web`/`@android`/`@ios`/`@desktop`/`@api`
tags), you'll need to add `@Before`/`@After` bindings in
`hooks/Hooks.java` for the new tag, following the existing
`setUpWeb`/`setUpMobile` pattern — and add the tag to
`GHERKIN_GUIDE.md`'s platform tags table.
