# **4D Kotlin — Developer Implementation Specification**

Proposed repository: `miyako/4d-kotlin`

**Project:** A reusable, production-grade 4D REST/ORDA client SDK for Kotlin Multiplatform, with first-class Compose Multiplatform integration.

**Primary objective:** Allow Kotlin developers to import a library, connect to an existing 4D Server, authenticate, discover its database structure, query and manipulate data, invoke server-side functions, manage sessions, work offline, and build complete native applications without having to implement the 4D REST protocol themselves.

The central architectural decision is:

> Build a complete Kotlin Multiplatform 4D SDK first. Make Compose Multiplatform a first-class consumer of that SDK, not a dependency of its core.

This specification consolidates the strongest architectural ideas from the four attached studies (`meta.md`, `gpt.md`, `gemini.md`, and `grok.md`), while resolving overlapping proposals into one implementation direction.

It deliberately distinguishes three things:

1. **4D REST compatibility:** Implement the actual server protocol, including its special conventions.
2. **4D Mobile capabilities:** Provide equivalent or extended application-level capabilities where they can be implemented using REST, local storage, and application-side services.
3. **Compose integration:** Make those capabilities straightforward to consume in Compose applications without imposing a particular UI architecture.

The project should be a sibling of `miyako/4d-flutter`, sharing protocol knowledge, test fixtures, compatibility records and reference-server infrastructure where possible.

# **1. Product definition**

## **1.1 What we are building**

A portable Kotlin component that provides the functionality developers would otherwise have to build themselves when connecting a native application to 4D.

It should be usable as:

- A Kotlin Multiplatform SDK.
- A native Android networking/data component.
- A native iOS shared Kotlin framework.
- A Compose Multiplatform application backend.
- A desktop application backend.
- A foundation for custom 4D mobile applications.
- A foundation for offline-capable applications.
- A foundation for application-specific repositories and domain models.

The SDK should not generate an entire application or impose a prescribed application architecture.

It should provide the building blocks.

## **1.2 Relationship to the official 4D Mobile App**

The official `4D/4D-Mobile-App` repository is an important reference, but its role should not be misunderstood.

The official solution is an application-generation system that integrates mobile SDKs into generated applications. It is not simply a reusable REST client library.

Our project should take a different approach.

| Capability                      | Official 4D Mobile App  | 4D Kotlin                         |
| ------------------------------- | ----------------------- | --------------------------------- |
| Application generation          | Yes                     | No                                |
| REST client                     | Integrated              | Independent                       |
| Database discovery              | Integrated              | Runtime catalog                   |
| Data access                     | Generated SDK           | Dynamic and typed APIs            |
| Authentication                  | Integrated              | Independent session manager       |
| Offline database                | Integrated              | Optional local database           |
| Synchronization                 | Integrated              | Extensible synchronization engine |
| UI                              | Generated native UI     | Compose or SwiftUI                |
| Custom application architecture | Generated-project based | Developer controlled              |
| Desktop applications            | Not primary target      | Yes                               |
| Reusable library                | Limited                 | Primary objective                 |

**Important:** The objective is to reproduce useful mobile capabilities, not reproduce the official application generator.

## **1.3 Product principles**

1. Kotlin-first and multiplatform from the beginning.
2. No mandatory Compose dependency in the core.
3. No mandatory code generation.
4. Dynamic ORDA access must work immediately.
5. Typed Kotlin APIs should be available as an optional convenience.
6. Authentication and session management must be first-class.
7. Offline functionality must be independently installable.
8. Every 4D-specific behavior must be tested against a real 4D Server.
9. Raw REST and JSON access must always remain available.
10. The SDK must never conceal important 4D semantics such as stamps, deferred relations, session expiration or server-side entity sets.

# **2. Architecture**

## **2.1 Recommended architecture**

Use a layered architecture with independently publishable Gradle modules.

**Application layer**

Compose Multiplatform · SwiftUI · Native Android · Desktop

`four-d-compose`

Compose state · Paging · Forms · Images · Session integration

`four-d-orda`

DataStore · DataClass · Entity · EntitySelection · Functions

`four-d-rest`

REST paths · Requests · Responses · JSON

`four-d-session`

Authentication · Cookies · Lifecycle

`four-d-offline`

Cache · Outbox · Conflict handling

`four-d-codegen`

Catalog · Models · Function wrappers

`four-d-core`**&#x20;+&#x20;**`four-d-transport`

Shared contracts · HTTP abstraction · Serialization · Errors

**Ktor transport**

Android · iOS · JVM desktop · Other supported targets

**4D Server**

REST API · ORDA · Database · Server-side business logic

The offline and code-generation modules are optional extensions. Compose is also optional.

## **2.2 Gradle modules**

Use the following repository structure:

```plaintext
4d-kotlin/
│
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/
│
├── core/
│   ├── four-d-core/
│   ├── four-d-transport/
│   ├── four-d-rest/
│   ├── four-d-session/
│   └── four-d-orda/
│
├── extensions/
│   ├── four-d-compose/
│   ├── four-d-offline/
│   └── four-d-codegen/
│
├── platform/
│   ├── four-d-secure-storage/
│   └── four-d-platform/
│
├── samples/
│   ├── compose-multiplatform/
│   ├── android/
│   ├── ios/
│   └── desktop/
│
├── reference-server/
│
├── test/
│   ├── fixtures/
│   ├── contract/
│   ├── integration/
│   └── compatibility/
│
└── docs/
    ├── architecture.md
    ├── protocol.md
    ├── authentication.md
    ├── orda.md
    ├── offline.md
    ├── compose.md
    ├── codegen.md
    └── compatibility.md
```

### **Module responsibilities**

| Module                  | Responsibility                               | Required |
| ----------------------- | -------------------------------------------- | -------- |
| `four-d-core`           | Common types, configuration, error contracts | Yes      |
| `four-d-transport`      | HTTP abstraction and transport contracts     | Yes      |
| `four-d-rest`           | REST protocol, URI construction, endpoints   | Yes      |
| `four-d-session`        | Authentication, cookies, sessions            | Yes      |
| `four-d-orda`           | DataStore, DataClass, Entity, selections     | Yes      |
| `four-d-compose`        | Compose integration                          | Optional |
| `four-d-offline`        | Local persistence and synchronization        | Optional |
| `four-d-codegen`        | Catalog-driven Kotlin generation             | Optional |
| `four-d-secure-storage` | Platform secure persistence                  | Optional |
| `four-d-platform`       | Platform-specific infrastructure             | Optional |

Core modules must not import Compose.

The code-generation tool should be executable independently of the runtime SDK where practical.

## **2.3 Technology stack**

Use a deliberately conservative stack with mature multiplatform support.

| Concern              | Technology                           |
| -------------------- | ------------------------------------ |
| Language             | Kotlin                               |
| Multiplatform        | Kotlin Multiplatform                 |
| UI integration       | Compose Multiplatform                |
| HTTP                 | Ktor Client                          |
| JSON                 | kotlinx.serialization                |
| Async                | Kotlin Coroutines                    |
| Observable state     | Flow / StateFlow                     |
| Date and time        | kotlinx-datetime                     |
| Database             | SQLDelight                           |
| Dependency injection | Constructor injection; optional Koin |
| Code generation      | KotlinPoet + Gradle plugin           |
| Tests                | kotlin.test, Ktor MockEngine         |
| Images               | Coil integration                     |
| Build                | Gradle Kotlin DSL                    |

Use dependency injection through constructors by default. Do not make Koin mandatory.

Use SQLDelight rather than introducing a different persistence abstraction for every platform. The catalog-driven nature of the database makes a shared SQLite implementation particularly appropriate.

## **2.4 Platform targets**

Initial targets:

| Target              | SDK   | Compose |
| ------------------- | ----- | ------- |
| Android             | Yes   | Yes     |
| iOS ARM64           | Yes   | Yes     |
| iOS Simulator ARM64 | Yes   | Yes     |
| macOS JVM           | Yes   | Yes     |
| Windows JVM         | Yes   | Yes     |
| Linux JVM           | Yes   | Yes     |
| Web/Wasm            | Later | Later   |

Recommended Ktor engines:

| Target      | Engine                         |
| ----------- | ------------------------------ |
| Android     | OkHttp                         |
| iOS         | Darwin                         |
| JVM desktop | CIO                            |
| JS browser  | JS                             |
| Wasm        | Compatible engine as supported |

The protocol implementation must reside in `commonMain` wherever possible.

Platform-specific code should be limited to:

- HTTP engines.
- Secure credential storage.
- File access.
- Binary handling.
- Platform networking configuration.
- Push notification registration.
- Native lifecycle integration.

Do not promise browser compatibility in M1. Browser cookie restrictions and authentication behavior deserve a separate compatibility effort.

# **3. REST protocol implementation**

This is the foundation of the entire project.

The SDK must implement 4D's REST conventions faithfully rather than treating 4D as an ordinary REST CRUD service.

The official [4D REST general API](https://developer.4d.com/docs/category/api-general?utm_source=chatgpt.com) and [DataClass API](https://developer.4d.com/docs/category/api-dataclass?utm_source=chatgpt.com) documentation should be treated as protocol authorities.

## **3.1 Endpoint coverage**

Implement the following endpoint families.

| Endpoint                              | Functionality                               | Priority |
| ------------------------------------- | ------------------------------------------- | -------- |
| `/rest/$catalog`                      | Discover exposed DataClasses and singletons | P0       |
| `/rest/$catalog/$all`                 | Full schema discovery                       | P0       |
| `/rest/$catalog/{DataClass}`          | Individual schema                           | P0       |
| `/rest/$catalog/authentify`           | Force-login authentication                  | P0       |
| `/rest/$info`                         | Session and entity-set information          | P1       |
| `/rest/{DataClass}`                   | Query entities                              | P0       |
| `/rest/{DataClass}({key})`            | Retrieve entity                             | P0       |
| `/rest/{DataClass}/$entityset/{id}`   | Retrieve server-side selection              | P1       |
| `/rest/$singleton/{Class}/{Function}` | Shared singleton functions                  | P1       |
| `/rest/{DataClass}/{Function}`        | DataClass functions                         | P1       |
| `/rest/{DataClass}({key})/{Function}` | Entity functions                            | P1       |
| `/rest/$upload`                       | Upload images and files                     | P1       |
| `/rest/{DataClass}/{attribute}`       | Attribute operations                        | P1       |

Every endpoint needs a protocol-level implementation and an integration test.

Do not hardcode the exact set of exposed endpoints as a fixed list. The SDK should be able to accommodate additional server functionality through raw REST access.

## **3.2 Central URI construction**

Create a single URI builder.

```kotlin
class FourDRestUri(
    private val baseUrl: String
) {
    fun catalog(): String
    fun catalogAll(): String
    fun catalogDataClass(name: String): String
    fun authenticate(): String

    fun dataClass(name: String): String
    fun entity(dataClass: String, key: String): String
    fun entityByAttribute(
        dataClass: String,
        attribute: String,
        value: String
    ): String

    fun entitySet(
        dataClass: String,
        entitySetId: String
    ): String

    fun dataClassFunction(
        dataClass: String,
        function: String
    ): String

    fun entityFunction(
        dataClass: String,
        key: String,
        function: String
    ): String

    fun singletonFunction(
        singleton: String,
        function: String
    ): String

    fun upload(): String
}
```

This is an API sketch, not a complete implementation.

**Mandatory rule:** No other module may independently concatenate 4D REST resource paths.

The builder must correctly handle:

- URL encoding.
- Reserved characters.
- `$` directives.
- Parentheses in entity identifiers.
- Function names.
- Nested attribute paths.
- Query parameters.
- Trailing slash conventions.
- Absolute and relative deferred URIs.

Do not encode the entire query string as one value. Encode individual path segments and query parameters according to their respective semantics.

## **3.3 Query parameter support**

Implement the following directives.

| Directive             | SDK feature                  |
| --------------------- | ---------------------------- |
| `$filter`             | Filtering                    |
| `$orderby`            | Sorting                      |
| `$attributes`         | Attribute selection          |
| `$skip`               | Offset                       |
| `$top` / `$limit`     | Page size                    |
| `$expand`             | Relation and image expansion |
| `$asArray`            | Array response mode          |
| `$compute`            | Aggregations                 |
| `$distinct`           | Distinct values              |
| `$method`             | Server-side operation        |
| `$atomic` / `$atOnce` | Transactional operations     |
| `$timeout`            | Entity-set timeout           |
| `$savedfilter`        | Persist entity-set filter    |
| `$savedorderby`       | Persist entity-set order     |
| `$querypath`          | Query execution diagnostics  |
| `$queryplan`          | Query plan diagnostics       |
| `$imageformat`        | Image representation         |
| `$version`            | Image version                |
| `$binary`             | Binary retrieval             |
| `$rawPict`            | Raw image upload             |
| `$clean`              | Clean entity sets            |
| `$lock`               | Entity locking               |

The current API documentation includes additional directives such as `$clean`, which should be included in the capability registry rather than overlooked. See [4D DataClass REST operations](https://developer.4d.com/docs/category/api-dataclass?utm_source=chatgpt.com) and [Entity-set operations](https://developer.4d.com/docs/REST/entityset?utm_source=chatgpt.com).

The implementation must maintain a versioned feature registry:

```kotlin
data class RestCapability(
    val name: String,
    val minimumServerVersion: String?,
    val supported: Boolean,
    val verified: Boolean,
    val notes: String?
)
```

A feature documented by 4D is not automatically considered verified on every supported server version.

## **3.4 Query DSL**

Provide both a raw query interface and a convenient Kotlin builder.

The raw interface is important because 4D's ORDA filter syntax is its own language. Do not attempt to implement a complete parser or silently reinterpret expressions.

Example:

```kotlin
val employees = client.dataStore.dataClass("Employees")

val result = employees.query {
    filterRaw("salary > 30000")
    orderBy("lastName", SortOrder.ASCENDING)
    attributes(
        "firstName",
        "lastName",
        "salary"
    )
    skip(0)
    top(50)
}
```

Suggested API:

```kotlin
class QueryOptions {
    var filter: String? = null
    var orderBy: List<OrderClause> = emptyList()
    var attributes: List<String> = emptyList()
    var skip: Int? = null
    var top: Int? = null
    var expand: List<String> = emptyList()
    var timeoutSeconds: Int? = null
    var compute: String? = null
    var distinct: Boolean = false
    var asArray: Boolean = false
    var additionalParameters: Map<String, String> = emptyMap()
}
```

Requirements:

- Preserve the original raw expression.
- Support nested relation paths.
- Allow multiple sort fields.
- Allow additional future directives.
- Validate only what the client can safely validate.
- Do not promise parameter binding without reference-server verification.
- Provide golden URI tests for every supported query combination.

## **3.5 Raw REST escape hatch**

This is a permanent public API, not a temporary debugging facility.

```kotlin
client.raw.get(path, parameters)

client.raw.post(
    path = path,
    body = jsonObject
)

client.raw.request(request)
```

Raw responses must retain:

- HTTP status.
- Headers.
- Response body.
- Parsed JSON, where applicable.
- Request URI.
- Timing information, where enabled.

Developers must be able to access 4D functionality that has not yet been wrapped by a high-level SDK abstraction.

# **4. Authentication and session management**

Authentication is a core product capability, not an optional extension.

The official documentation recommends force login for new projects. The legacy `On REST Authentication` approach is deprecated as of 4D 20 R6, although older deployments may still require it. [4D authentication and sessions](https://developer.4d.com/docs/REST/authUsers.html?utm_source=chatgpt.com).

## **4.1 Supported authentication modes**

Implement two independent authentication strategies.

**A. Force login**

Recommended default for modern 4D projects.

Typical sequence:

1. Establish a guest REST session.
2. Retrieve descriptive information if needed.
3. Call `/rest/$catalog/authentify`.
4. Pass credentials and any application-specific context.
5. The server's `authentify()` function validates credentials.
6. The server executes `Session.setPrivileges()`.
7. The server establishes the authenticated session.
8. The client retains and reuses the session cookie.

Example request:

```http
POST /rest/$catalog/authentify
Content-Type: application/json
```

```json
[
  {
    "name": "username",
    "password": "password"
  }
]
```

The body structure is an example; the actual parameters must match the server's exposed function signature.

**Important:** The client must not assume that receiving a successful HTTP response alone proves that the server assigned privileges. Interpret the returned result and verify subsequent session state according to the configured authentication contract.

**B. Legacy authentication**

Support older projects using the `/rest/$directory/login` mechanism and the `On REST Authentication` database method.

Implement it as a separate strategy rather than mixing its behavior with force login.

Its header contract must be configurable and verified against the target server version.

## **4.2 Public authentication API**

```kotlin
interface FourDAuthentication {
    val state: StateFlow<SessionState>

    suspend fun login(
        credentials: JsonObject
    ): AuthenticationResult

    suspend fun logout()

    suspend fun restoreSession(): SessionState

    suspend fun refreshSession(): SessionState

    suspend fun authenticateGuest(): AuthenticationResult
}
```

Provide a typed convenience overload:

```kotlin
suspend fun login(
    username: String,
    password: String
): AuthenticationResult
```

Do not force applications to use username/password authentication. Some projects will use SSO-like credentials, external identity tokens, device identities or application-specific authentication data.

## **4.3 Session state machine**

```kotlin
sealed interface SessionState {

    data object Disconnected : SessionState

    data object Guest : SessionState

    data object Authenticating : SessionState

    data class Authenticated(
        val userInfo: JsonElement?,
        val authenticatedAt: Instant
    ) : SessionState

    data class Expired(
        val reason: String?
    ) : SessionState

    data class Failed(
        val error: FourDError
    ) : SessionState
}
```

The implementation must use a deterministic state machine.

It must not create multiple simultaneous authentication operations when several requests encounter an expired session.

Use a coroutine `Mutex` for single-flight session transitions.

## **4.4 Cookie management**

This is a particularly important 4D-specific concern.

Requirements:

- Capture all relevant `Set-Cookie` headers.
- Reattach cookies to subsequent requests.
- Respect origin, path, domain, expiry and security attributes.
- Persist eligible cookies where configured.
- Do not assume that the cookie name is fixed.
- Do not confuse a cookie with a permanent authentication token.
- Handle server-side expiration.
- Clear session state on logout.
- Support multiple independent 4D server connections.

Suggested interface:

```kotlin
interface FourDCookieStore {
    suspend fun load(origin: String): List<StoredCookie>

    suspend fun save(
        origin: String,
        cookies: List<StoredCookie>
    )

    suspend fun clear(origin: String)
}
```

Cookie storage must be integrated with Ktor's cookie machinery without allowing a second, conflicting cookie lifecycle to develop.

## **4.5 Secure storage**

Provide platform implementations:

| Platform | Storage                                                        |
| -------- | -------------------------------------------------------------- |
| Android  | EncryptedSharedPreferences or platform Keystore-backed storage |
| iOS      | Keychain                                                       |
| macOS    | Keychain                                                       |
| Windows  | Credential Manager / protected storage                         |
| Linux    | Secret Service where available                                 |

Do not persist passwords by default.

Session persistence should be configurable because some applications require a fresh authentication on every launch.

## **4.6 Authentication and licensing safety**

The SDK must understand that 4D REST sessions can consume client licenses.

In force-login mode, a guest session does not consume a license merely by accessing descriptive endpoints. Assigning privileges through `Session.setPrivileges()` triggers license consumption.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.4d.com\&sz=32)

4D Docs+1



Therefore:

- Do not silently create additional sessions.
- Reuse existing session cookies.
- Do not automatically retry authentication indefinitely.
- Provide explicit session disposal.
- Allow applications to control authentication timing.
- Report session-limit errors distinctly.

## **4.7 Error model**

Do not reduce every failure to an exception containing an HTTP status.

```kotlin
sealed interface FourDError {

    data class Unauthorized(
        val message: String?
    ) : FourDError

    data class SessionLimitReached(
        val message: String?
    ) : FourDError

    data class PermissionDenied(
        val message: String?
    ) : FourDError

    data class NotFound(
        val message: String?
    ) : FourDError

    data class StampConflict(
        val serverEntity: JsonElement?,
        val details: List<FourDErrorDetail>
    ) : FourDError

    data class Validation(
        val details: List<FourDErrorDetail>
    ) : FourDError

    data class Server(
        val status: Int,
        val body: JsonElement?
    ) : FourDError

    data class Transport(
        val message: String,
        val cause: Throwable? = null
    ) : FourDError
}
```

The parser must recognize both HTTP-level errors and 4D's JSON error/status structures.

In particular, distinguish:

- HTTP 401 authentication/authorization failures.
- HTTP 402 session or license-limit conditions where applicable.
- Permission errors.
- Entity stamp conflicts.
- Application-level errors returned by exposed functions.
- Network failures.
- Serialization failures.

Do not infer the exact meaning of every error solely from the status code; retain the raw server response.

# **5. ORDA abstraction**

This is the main developer-facing API.

The goal is to provide an idiomatic Kotlin representation of the 4D ORDA object model.

## **5.1 DataStore**

The root of the 4D connection.

```kotlin
interface FourDDataStore {

    suspend fun catalog(
        refresh: Boolean = false
    ): FourDCatalog

    fun dataClass(name: String): FourDDataClass

    suspend fun callFunction(
        name: String,
        arguments: JsonArray = JsonArray(emptyList())
    ): JsonElement?

    suspend fun sharedSingletons(): List<SingletonDescriptor>
}
```

The catalog should be cacheable, with explicit refresh behavior.

## **5.2 Catalog**

Model the schema dynamically.

```kotlin
data class FourDCatalog(
    val dataClasses: List<DataClassDescriptor>,
    val singletons: List<SingletonDescriptor>,
    val raw: JsonObject
)

data class DataClassDescriptor(
    val name: String,
    val uri: String?,
    val dataUri: String?,
    val attributes: List<AttributeDescriptor>,
    val raw: JsonObject
)

data class AttributeDescriptor(
    val name: String,
    val kind: AttributeKind,
    val type: String?,
    val relatedDataClass: String?,
    val readOnly: Boolean,
    val raw: JsonObject
)
```

The implementation must preserve unknown catalog fields.

Recognize attribute kinds including:

- `storage`
- `relatedEntity`
- `relatedEntities`
- `calculated`
- `alias`

Do not discard attributes that the typed mapper does not yet understand.

## **5.3 Dynamic DataClass**

Developers should be able to work with a database without generating any Kotlin classes.

```kotlin
val employees =
    client.dataStore.dataClass("Employees")

val results = employees.query {
    filterRaw("salary > 30000")
    top(100)
}
```

The DataClass API should support:

```kotlin
interface FourDDataClass {

    val name: String
    val descriptor: DataClassDescriptor?

    suspend fun query(
        options: QueryOptions = QueryOptions()
    ): FourDEntitySelection

    suspend fun get(
        key: String
    ): FourDEntity

    suspend fun create(
        values: JsonObject
    ): FourDEntity

    suspend fun save(
        values: JsonObject
    ): SaveResult

    suspend fun delete(
        key: String,
        stamp: Long? = null
    ): DeleteResult

    suspend fun callFunction(
        name: String,
        arguments: JsonArray = JsonArray(emptyList())
    ): JsonElement?
}
```

## **5.4 Entity**

An entity must retain its 4D identity and metadata.

```kotlin
interface FourDEntity {

    val dataClassName: String

    val key: String?

    val stamp: Long?

    val timestamp: String?

    val values: JsonObject

    val deferred: Map<String, DeferredReference>

    val isNew: Boolean

    fun get(attribute: String): JsonElement?

    fun set(
        attribute: String,
        value: JsonElement?
    )

    suspend fun save(): SaveResult

    suspend fun delete(): DeleteResult

    suspend fun refresh(): FourDEntity

    suspend fun callFunction(
        name: String,
        arguments: JsonArray = JsonArray(emptyList())
    ): JsonElement?
}
```

Provide dirty-field tracking.

A form should be able to change three fields in an entity containing fifty attributes without having to construct a complete replacement payload.

The entity should retain its original server snapshot to support change tracking and conflict resolution.

## **5.5 Entity metadata**

The following properties must be explicitly represented:

| Field           | Purpose                           |
| --------------- | --------------------------------- |
| `__KEY`         | Entity identifier                 |
| `__STAMP`       | Optimistic concurrency            |
| `__TIMESTAMP`   | Timestamp metadata                |
| `__entityModel` | Entity model metadata             |
| `__COUNT`       | Selection count                   |
| `__FIRST`       | Selection starting position       |
| `__SENT`        | Number of returned entities       |
| `__ENTITIES`    | Selection contents                |
| `__deferred`    | Deferred relation/image reference |
| `__STATUS`      | Operation status                  |
| `__ERROR`       | Operation errors                  |

Use `Long` for stamps in the Kotlin model to avoid unnecessarily restricting their range. The actual wire representation must preserve the server's JSON value and be verified before serialization.

Do not assume that every response includes every field.

## **5.6 EntitySelection**

An EntitySelection represents a server query result, not merely a Kotlin list.

```kotlin
interface FourDEntitySelection {

    val count: Int
    val first: Int
    val sent: Int

    val entities: List<FourDEntity>

    val entitySet: EntitySetHandle?

    suspend fun nextPage(): FourDEntitySelection?

    suspend fun previousPage(): FourDEntitySelection?

    suspend fun refresh(): FourDEntitySelection

    suspend fun release()
}
```

Support two pagination modes:

1. `$skip` / `$top` pagination.
2. Server-side `$entityset` pagination.

Do not hide the distinction from the developer.

The entity-set mode should be preferred when a stable server-side selection is valuable.

## **5.7 Save and delete semantics**

Use `$method=update` for entity creation and modification.

The SDK must understand:

- Create: no existing `__KEY` / `__STAMP` combination.
- Update: existing identity and stamp.
- Partial update: send only intended changed fields where supported.
- Multiple entity updates.
- Atomic operations.
- Server-side validation.
- Stamp conflicts.
- Delete operations.

Example payload:

```json
{
  "__KEY": "42",
  "__STAMP": 7,
  "lastName": "Smith"
}
```

The exact wire format must be tested against the target server.

Define explicit result types:

```kotlin
sealed interface SaveResult {

    data class Saved(
        val entity: FourDEntity
    ) : SaveResult

    data class Conflict(
        val serverEntity: FourDEntity?,
        val details: List<FourDErrorDetail>
    ) : SaveResult

    data class Rejected(
        val errors: List<FourDErrorDetail>
    ) : SaveResult
}
```

A stamp conflict should not be treated as an unexpected generic exception.

4D can report a changed stamp through its operation status and error payload. Preserve that information for the application to resolve.

## **5.8 Transactions and atomic operations**

Support `$atomic` / `$atOnce` where documented.

Expose:

```kotlin
suspend fun saveAll(
    entities: List<FourDEntity>,
    atomic: Boolean = true
): BatchSaveResult
```

Do not describe arbitrary sequences of independent HTTP requests as transactions.

Only advertise atomicity when the corresponding server request actually provides it.

## **5.9 Locking**

Provide pessimistic locking as a separate API:

```kotlin
suspend fun FourDEntity.lock(): LockResult

suspend fun FourDEntity.unlock(): LockResult
```

Locking is session-scoped, and the client must retain the same session when unlocking. A session timeout can also release a lock. See [4D REST locking](https://developer.4d.com/docs/REST/lock?utm_source=chatgpt.com).

The API should warn developers about locks that may remain held if an application terminates unexpectedly.

## **5.10 Function invocation**

Support all relevant function categories:

| Function category | Example                               |
| ----------------- | ------------------------------------- |
| DataStore         | `/rest/$catalog/{function}`           |
| DataClass         | `/rest/{DataClass}/{function}`        |
| Entity            | `/rest/{DataClass}({key})/{function}` |
| Shared singleton  | `/rest/$singleton/{Class}/{function}` |

Support:

- JSON argument arrays.
- JSON object results.
- Scalar results.
- Entity results.
- EntitySelection results.
- Collections.
- Application errors.

The function result should remain dynamically accessible even when a typed wrapper exists.

The official [singleton REST API](https://developer.4d.com/docs/21-R4/REST/singleton?utm_source=chatgpt.com) confirms that exposed singleton functions can be invoked through REST.

## **5.11 Dates and serialization**

Centralize date conversion.

Do not let each repository or UI component independently format dates.

Implement tested serializers for:

- Date.
- Date/time.
- Duration.
- UUID.
- Numeric values.
- Boolean values.
- Null values.
- JSON objects.
- Arrays.
- Binary/image references.

Use `kotlinx-datetime` internally, but retain exact wire semantics.

The serialization layer must support permissive decoding of unknown fields without silently modifying their values.

# **6. Advanced 4D functionality**

The SDK should go beyond simple catalog/query/save/delete operations.

## **6.1 Entity sets**

An entity set is a server-side cached collection.

The SDK must support:

- Creating entity sets.
- Reading existing sets.
- Paging through sets.
- Refreshing saved selections.
- Saving filters and sort orders.
- Configurable timeouts.
- Recreating expired selections.
- Combining selections where supported.
- Releasing entity sets.

The 4D API documents `AND`, `OR`, `EXCEPT` and `INTERSECT` operations between compatible entity sets.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.4d.com\&sz=32)

4D Docs



Suggested API:

```kotlin
val selection = employees.query {
    filterRaw("salary > 30000")
    orderBy("lastName", SortOrder.ASCENDING)
    createEntitySet(timeoutSeconds = 3600)
}

selection.loadNextPage()

selection.release()
```

Entity sets must not be mistaken for offline storage.

If a set expires, the SDK should attempt to recreate it only when it has sufficient saved query information. It must report when the original selection cannot safely be reproduced.

## **6.2 Relations and deferred loading**

Support:

- Related entity attributes.
- Related entity collections.
- `$expand`.
- Nested relation attributes.
- Deferred relation loading.
- Deferred image loading.

Example:

```kotlin
val employees = ds.dataClass("Employees")

val result = employees.query {
    attributes(
        "firstName",
        "lastName",
        "employer.name"
    )

    expand("employer")
}
```

Define a reference type:

```kotlin
data class DeferredReference(
    val uri: String,
    val key: String? = null,
    val isImage: Boolean = false
)
```

Provide:

```kotlin
suspend fun FourDEntity.loadRelation(
    attribute: String
): JsonElement?
```

Do not automatically expand every relation. Applications must control payload size and network traffic.

## **6.3 Images and binary data**

Images and BLOBs require special treatment.

Support:

- Deferred image references.
- `$expand`.
- `$imageformat`.
- `$version`.
- Binary retrieval.
- Binary download to files.
- Image upload.
- Generic file upload.
- Authenticated image requests.

Use an abstraction such as:

```kotlin
sealed interface FourDBinary {

    data class Remote(
        val reference: DeferredReference
    ) : FourDBinary

    data class Local(
        val bytes: ByteArray,
        val mimeType: String?
    ) : FourDBinary

    data class Uploaded(
        val id: String
    ) : FourDBinary
}
```

Uploads must follow the documented two-step flow:

1. POST the content to `/rest/$upload`.
2. Receive the upload ID.
3. Assign that ID to the appropriate attribute in an entity update.

Images use `$rawPict=true`; other files use `$binary=true`.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.4d.com\&sz=32)

4D Docs+1



Suggested API:

```kotlin
suspend fun uploadImage(
    file: FourDFile
): UploadReference

suspend fun uploadBinary(
    file: FourDFile
): UploadReference
```

For Compose, provide an authenticated image-loading integration.

A Coil fetcher must use the SDK's authenticated transport. Direct image loading through a separate unauthenticated HTTP client is not acceptable.

## **6.4 Server information and diagnostics**

Provide access to `$info`.

Expose:

- Server information.
- Session information where returned.
- Entity-set information where returned.
- Request diagnostics.
- Query diagnostics.
- Query plans.
- Raw error responses.

Diagnostics must be opt-in when they could expose sensitive application data.

## **6.5 Additional API extensibility**

Implement a capability-based extension system.

For example:

```kotlin
interface FourDExtension {
    val id: String

    fun install(
        registry: FourDCapabilityRegistry
    )
}
```

This allows future modules to add:

- Additional 4D REST directives.
- Custom server functions.
- Application-specific authentication.
- Push notification registration.
- Specialized file handling.
- Custom synchronization contracts.

The core should not need a major release every time a 4D project exposes a new server function.

# **7. Compose Multiplatform integration**

The Compose module is what makes the SDK especially convenient for application developers.

However, it should remain lightweight.

It should not attempt to replace Compose's existing UI architecture.

## **7.1 Public module**

`four-d-compose`

Dependencies:

- `four-d-core`
- `four-d-orda`
- Compose Runtime
- Kotlin Coroutines

Do not make the core SDK depend on Compose.

## **7.2 Compose API**

Provide the following helpers:

| API                          | Purpose                                   |
| ---------------------------- | ----------------------------------------- |
| `FourDProvider`              | Provide a client to a UI subtree          |
| `LocalFourDClient`           | Retrieve the configured client            |
| `rememberFourDClient`        | Remember a configured client              |
| `collectFourDSessionAsState` | Observe authentication                    |
| `collectFourDQueryAsState`   | Observe a query                           |
| `FourDSelectionState`        | Selection and pagination state            |
| `FourDDraftState`            | Entity editing state                      |
| `FourDAsyncImage`            | Authenticated image display               |
| `FourDResource`              | General asynchronous resource abstraction |

Example:

```kotlin
@Composable
fun EmployeeScreen(
    client: FourDClient
) {
    val employees = remember(client) {
        client.dataStore.dataClass("Employees")
    }

    val state = rememberFourDQueryAsState(
        key = "employees",
        query = {
            employees.query {
                top(100)
            }
        }
    )

    when {
        state.isLoading -> {
            CircularProgressIndicator()
        }

        state.error != null -> {
            Text(state.error.toString())
        }

        else -> {
            LazyColumn {
                items(
                    state.data?.entities.orEmpty(),
                    key = { it.key.orEmpty() }
                ) { employee ->
                    Text(
                        employee.values["lastName"]
                            ?.jsonPrimitive
                            ?.content.orEmpty()
                    )
                }
            }
        }
    }
}
```

This is an illustrative consumer API. The implementation should use lifecycle-aware collection where available.

## **7.3 State integration**

Provide immutable UI-facing state.

```kotlin
data class FourDQueryState<T>(
    val data: T? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: FourDError? = null
)
```

All long-running work must be cancellable.

Handle:

- Initial loading.
- Refreshing.
- Pagination.
- Cancellation.
- Concurrent requests.
- Authentication expiration.
- Empty results.
- Partial results.
- Offline state.

## **7.4 Selection state**

Create a reusable paging abstraction.

```kotlin
class FourDSelectionState(
    private val dataClass: FourDDataClass,
    private val query: QueryOptions
) {
    val items: StateFlow<List<FourDEntity>>
    val isLoading: StateFlow<Boolean>
    val hasMore: StateFlow<Boolean>
    val error: StateFlow<FourDError?>

    suspend fun refresh()

    suspend fun loadNext()

    suspend fun retry()

    suspend fun release()
}
```

It should support both ordinary paging and entity-set paging.

## **7.5 Draft and form state**

A particularly useful feature is a form-state helper.

```kotlin
val draft = rememberFourDDraft(entity)

draft.set("firstName", "John")
draft.set("salary", 50000)

draft.isDirty

draft.save()
```

The draft should:

- Preserve the original entity.
- Track modified attributes.
- Support validation errors.
- Support server-side validation.
- Surface stamp conflicts.
- Allow discard and reset.
- Work with offline mutation queues when enabled.

Do not build a large proprietary form system. Supply state management primitives that developers can combine with ordinary Compose fields.

## **7.6 Authenticated images**

Provide:

```kotlin
FourDAsyncImage(
    entity = employee,
    attribute = "photo"
)
```

The implementation should:

- Resolve deferred image URIs.
- Use the correct session cookies.
- Support requested image formats.
- Respect image version information.
- Cache according to configurable policies.
- Handle expired sessions.
- Support placeholders and errors.

## **7.7 Dependency injection and lifecycle**

The SDK must work with:

- Manual dependency injection.
- Koin.
- Other application DI systems.

Do not require a global singleton.

A `FourDClient` should have an explicit lifecycle:

```kotlin
val client = FourDClient.create(config)

client.close()
```

Closing the client should release:

- HTTP resources.
- Coroutine scopes owned by the SDK.
- Cookie storage resources where applicable.
- Entity-set handles where appropriate.
- Local synchronization workers.

## **7.8 SwiftUI interoperability**

The core SDK must remain usable from SwiftUI.

Provide a small Swift-friendly facade for:

- Authentication.
- Catalog access.
- Query operations.
- Save/delete.
- Session state.
- Offline status.

Avoid exposing complicated generic Kotlin interfaces as the only iOS API.

The Compose module is not required by native SwiftUI consumers.

# **8. Offline support**

This should be an independently installable module.

The distinction between offline caching, offline mutation queues and full offline-first synchronization must be explicit.

The official Go Mobile product embeds local data in generated applications and supports offline use. [Go Mobile capabilities](https://developer.4d.com/go-mobile/?utm_source=chatgpt.com).

A REST client cannot automatically reproduce all of that behavior simply by storing JSON responses.

## **8.1 Module**

`four-d-offline`

Recommended implementation:

- SQLDelight.
- SQLite.
- kotlinx.serialization.
- Kotlin Coroutines.
- StateFlow.
- Platform-specific file storage.

## **8.2 Architecture**

**Application repositories**

**Offline repository**

**Local cache**

Entities, metadata, schemas

**Mutation outbox**

Create, update, delete

**Synchronization coordinator**

Conflict detection · Retry · Ordering · Recovery

**4D REST client**

## **8.3 Offline capabilities**

| Operation   | Online    | Offline                          |
| ----------- | --------- | -------------------------------- |
| Catalog     | Server    | Cached catalog                   |
| Query       | Server    | Cached query results             |
| Read entity | Server    | Cached entity                    |
| Create      | Server    | Queue                            |
| Update      | Server    | Queue                            |
| Delete      | Server    | Queue                            |
| Upload      | Server    | Queue file locally, upload later |
| Synchronize | Immediate | When connectivity returns        |

The application must be able to choose its consistency strategy.

Suggested modes:

```kotlin
enum class DataAccessMode {
    REMOTE_ONLY,
    CACHE_FIRST,
    NETWORK_FIRST,
    OFFLINE_FIRST
}
```

## **8.4 Local database design**

Suggested tables:

```plaintext
catalog
-------
server_id
schema_json
schema_version
updated_at

cached_entities
---------------
server_id
data_class
entity_key
stamp
timestamp
entity_json
cached_at

cached_queries
--------------
query_id
data_class
query_json
result_keys
cached_at

outbox
------
operation_id
server_id
data_class
entity_key
operation_type
base_stamp
payload_json
sequence
created_at
status
retry_count

sync_metadata
-------------
server_id
last_sync_at
sync_cursor
sync_status
```

The schema should be extensible.

Do not create one rigid SQL table per 4D DataClass in the initial implementation.

Store entity attributes as JSON initially, with indexes on identifiers and selected metadata.

An optional generated schema/indexing layer can be introduced later for applications that need high-performance local filtering.

## **8.5 Outbox behavior**

Every queued mutation must contain:

- Unique operation identifier.
- Server identity.
- DataClass.
- Entity key, if available.
- Operation type.
- Original stamp.
- Modified attributes.
- Sequence number.
- Creation timestamp.
- Retry count.
- Current state.

Suggested states:

```kotlin
enum class MutationStatus {
    PENDING,
    UPLOADING,
    SUBMITTED,
    CONFIRMED,
    CONFLICT,
    REJECTED,
    RETRYABLE_FAILURE,
    PERMANENT_FAILURE
}
```

Preserve operation ordering for each entity.

Do not assume every operation is safe to replay.

A network timeout after a successful server mutation can leave the client uncertain whether the operation was committed. The SDK must not blindly retry non-idempotent operations.

Where supported, use server-recognized idempotency mechanisms. Otherwise provide reconciliation strategies and clearly report uncertain outcomes.

## **8.6 Conflict resolution**

Use `__STAMP` as the primary optimistic concurrency signal.

Conflict policies:

```kotlin
enum class ConflictPolicy {
    MANUAL,
    SERVER_WINS,
    CLIENT_WINS,
    FIELD_MERGE
}
```

Default: `MANUAL`.

A conflict should retain:

- Original local state.
- Proposed local state.
- Current server state.
- Original stamp.
- Current server stamp.
- Error details.

Do not overwrite data automatically without an application-selected policy.

## **8.7 Synchronization engine**

Provide:

```kotlin
interface FourDSynchronizer {

    val state: StateFlow<SyncState>

    suspend fun synchronize()

    suspend fun pull()

    suspend fun push()

    suspend fun retryFailed()

    suspend fun resolveConflict(
        operationId: String,
        resolution: ConflictResolution
    )
}
```

Synchronization must support:

- Network reconnection.
- Manual triggering.
- Background scheduling through platform adapters.
- Cancellation.
- Progress reporting.
- Per-entity failure reporting.
- Retry with bounded exponential backoff.
- Authentication restoration.
- Conflict reporting.

## **8.8 The critical limitation: change detection**

The REST API does not, by itself, establish a complete generic offline synchronization protocol with change feeds, tombstones and synchronization cursors.

Therefore, a complete Go Mobile-style synchronization engine requires an explicit server-side contract.

Provide three synchronization strategies:

**Strategy A — Full refresh**

Re-query the configured data sets and reconcile them locally.

Suitable for small datasets.

**Strategy B — Modified-at synchronization**

Use a server-maintained modification timestamp and a query contract.

Suitable for applications where changes can be reliably tracked through a field.

**Strategy C — Server-defined synchronization**

Expose application-specific functions in 4D that return:

- Changed records.
- Deleted record identifiers.
- Synchronization cursor.
- Server version.
- Required relationships.
- Conflict information.

This should be the preferred production architecture for substantial offline applications.

The SDK must not claim generic incremental synchronization unless the 4D project implements the necessary server contract.

## **8.9 Initial data download**

Provide an optional initial synchronization process.

```kotlin
suspend fun bootstrap(
    configuration: OfflineConfiguration
): BootstrapResult
```

Allow applications to specify:

- Which DataClasses to cache.
- Which attributes to include.
- Which filters to apply.
- Which relations to expand.
- Whether to include images.
- Maximum download sizes.
- Pagination behavior.

This is the closest reusable equivalent to the official Go Mobile data-embedding workflow.

# **9. Go Mobile feature coverage and extensions**

A central objective is to provide more than the ordinary REST client.

However, Go Mobile features do not all originate in the REST API. Some depend on generated application code, 4D database methods, device SDKs or server-side components.

The SDK must represent these distinctions honestly.

| Go Mobile capability          | 4D Kotlin implementation       | Classification         |
| ----------------------------- | ------------------------------ | ---------------------- |
| DataClass discovery           | Catalog                        | REST                   |
| Data retrieval                | ORDA queries                   | REST                   |
| Relations                     | Expansion and deferred loading | REST                   |
| Create/update/delete          | ORDA mutations                 | REST                   |
| Authentication                | Force login and legacy mode    | REST                   |
| Session management            | Cookie/session manager         | REST                   |
| Local data                    | SQLDelight                     | Client extension       |
| Offline CRUD                  | Outbox and local entities      | Client extension       |
| Synchronization               | Configurable sync engine       | REST + server contract |
| Search/filter                 | Query DSL                      | REST                   |
| Images                        | Authenticated image handling   | REST                   |
| Files                         | Upload/download                | REST                   |
| Business logic                | Exposed functions              | REST                   |
| Shared singletons             | Singleton API                  | REST                   |
| Deep linking                  | Platform integration           | Platform extension     |
| Push notifications            | APNs/FCM integration           | Platform + server      |
| Notification-triggered sync   | Push payload + synchronizer    | Platform + server      |
| Device identity               | Platform identity abstraction  | Platform               |
| Background sync               | Platform scheduler             | Platform extension     |
| Local notifications           | Native notification APIs       | Platform extension     |
| Custom login UI               | Compose primitives             | UI extension           |
| Native application generation | Not provided                   | Out of scope           |

The official Go Mobile documentation describes authentication, local embedded data and push notification synchronization as distinct capabilities. See [Go Mobile introduction](https://developer.4d.com/go-mobile/docs/20/getting-started/introduction/?utm_source=chatgpt.com), [Publishing and authentication](https://developer.4d.com/go-mobile/docs/project-definition/publishing/?utm_source=chatgpt.com) and [Push notification integration](https://developer.4d.com/go-mobile/docs/special-features/push-notification/?utm_source=chatgpt.com).

## **9.1 Push notifications**

Create an optional module:

`four-d-push`

It should provide abstractions for:

- APNs registration.
- Firebase Cloud Messaging registration.
- Device token management.
- Registration with the 4D backend.
- Notification payload decoding.
- Notification routing.
- Notification-driven synchronization.
- Opening a specific entity from a notification.

The SDK must not assume that 4D REST itself sends push notifications.

The application needs the appropriate server-side push implementation and credentials.

## **9.2 Deep linking**

Provide an application-level route abstraction.

```kotlin
data class FourDDeepLink(
    val dataClass: String?,
    val entityKey: String?,
    val action: String?,
    val parameters: Map<String, String>
)
```

Allow notification payloads and application URLs to resolve to entities or application-specific routes.

Compose should not be required by the deep-link parser.

## **9.3 Device registration**

Provide an optional device registration contract:

```kotlin
interface FourDDeviceRegistration {
    suspend fun register(
        device: FourDDevice
    )

    suspend fun unregister()

    suspend fun updatePushToken(
        token: String
    )
}
```

The exact server endpoint is application-defined unless a documented standard contract is verified.

## **9.4 Application context**

One valuable extension beyond basic Go Mobile functionality is a first-class application context.

Allow developers to maintain contextual values across requests and application workflows.

For example:

```kotlin
client.context.set("tenantId", "TENANT-01")
client.context.set("locale", "en")
client.context.set("deviceId", deviceId)
client.context.set("appVersion", version)
```

Support:

- Per-client context.
- Per-session context.
- Request-specific context.
- Persistent non-secret application preferences.
- Context restoration.
- Context reset on logout.

Important distinction: arbitrary client context is not automatically 4D server session context.

Where server-side context is required, expose it through documented 4D session behavior or explicit application-defined functions. Do not inject arbitrary headers and claim that 4D will interpret them.

# **10. Catalog-driven code generation**

Code generation should be an optional but important feature.

The SDK must work without generated classes, but production developers should be able to obtain strongly typed Kotlin APIs from their 4D database structure.

## **10.1 Module**

`four-d-codegen`

I recommend a Gradle plugin and generation task, using KotlinPoet.

Do not make KSP the primary mechanism. The 4D catalog is the source of truth, not Kotlin source annotations.

## **10.2 Input**

Support two input modes:

1. Retrieve the catalog directly from a configured 4D Server.
2. Read a previously exported `catalog.json` snapshot.

The second mode is important for reproducible builds and CI environments.

Example:

```kotlin
fourDCodegen {
    catalog {
        source.set(
            file("4d/catalog.json")
        )
    }

    output {
        packageName.set("com.example.fourd.generated")
        directory.set(
            layout.buildDirectory.dir("generated/fourd")
        )
    }

    options {
        generateDataClasses.set(true)
        generateRepositories.set(true)
        generateFunctions.set(true)
        generateRelations.set(true)
        generateDocumentation.set(true)
    }
}
```

## **10.3 Generated models**

Example:

```kotlin
@Serializable
@FourDDataClass("Employees")
data class Employee(
    @FourDKey
    val key: String? = null,

    @FourDStamp
    val stamp: Long? = null,

    val firstName: String? = null,

    val lastName: String? = null,

    val salary: Double? = null
)
```

These annotations are proposed SDK annotations.

Generated models should preserve:

- DataClass names.
- Attribute names.
- Attribute types.
- Relation metadata.
- Read-only properties.
- Primary key metadata.
- Stamp metadata.
- Original catalog information.

## **10.4 Type mapping**

Suggested mappings:

| 4D catalog type | Kotlin representation             |
| --------------- | --------------------------------- |
| bool            | Boolean                           |
| byte            | Int                               |
| word            | Int                               |
| long            | Long                              |
| long64          | Long                              |
| number          | Double                            |
| string          | String                            |
| uuid            | Uuid                              |
| date            | LocalDate / verified wire mapping |
| duration        | Duration                          |
| object          | JsonObject                        |
| collection      | JsonArray                         |
| image           | FourDBinary                       |
| blob            | FourDBinary                       |
| relatedEntity   | FourDRelation                     |
| relatedEntities | FourDRelationSelection            |

The generator must inspect actual catalog metadata before choosing the mapping.

It must not assume that every relation is non-null or that every attribute can be represented by a simple Kotlin primitive.

Unknown types should generate a safe dynamic representation rather than cause the entire generation process to fail.

## **10.5 Generated repositories**

Optionally generate:

```kotlin
class EmployeesDataClass(
    private val client: FourDClient
) {
    suspend fun query(
        options: QueryOptions = QueryOptions()
    ): TypedSelection<Employee>

    suspend fun get(
        key: String
    ): Employee

    suspend fun save(
        employee: Employee
    ): SaveResult<Employee>
}
```

Generate typed wrappers for exposed functions when their signatures are available in the catalog or another verified metadata source.

Do not invent function signatures from names alone.

## **10.6 Read-only attributes**

Calculated and alias attributes should generate read-only properties.

They must not appear in generated mutation drafts unless the 4D server metadata explicitly permits modification.

## **10.7 Generation reproducibility**

The generator must:

- Produce deterministic output.
- Preserve catalog provenance.
- Include a source schema hash.
- Avoid timestamps in generated code unless explicitly requested.
- Support incremental generation.
- Report breaking schema changes.
- Never overwrite unrelated application source files.
- Support checked-in generated code.

## **10.8 Catalog compatibility checks**

Include a task:

```bash
./gradlew fourDCheckCatalog
```

It should compare the current catalog with the committed snapshot and report:

- Removed DataClasses.
- Added DataClasses.
- Removed attributes.
- Added attributes.
- Changed attribute types.
- Changed relation targets.
- Changed read-only properties.
- Changed function signatures where available.

This should become a major productivity advantage for Kotlin developers working with 4D.

# **11. Developer experience and public API**

The SDK should be exceptionally easy to install and use.

The public API must be consistent across dynamic, typed, Compose and offline usage.

## **11.1 Package naming**

Use:

```plaintext
io.github.miyako.fourd
```

Suggested Kotlin packages:

```plaintext
fourd.core
fourd.transport
fourd.rest
fourd.session
fourd.orda
fourd.catalog
fourd.offline
fourd.compose
fourd.codegen
fourd.platform
fourd.push
```

The Gradle artifact names should be:

```plaintext
four-d-core
four-d-transport
four-d-rest
four-d-session
four-d-orda
four-d-compose
four-d-offline
four-d-codegen
four-d-secure-storage
four-d-push
```

## **11.2 Dependency declarations**

Illustrative usage:

```kotlin
commonMain.dependencies {
    implementation(
        "io.github.miyako.fourd:four-d-core:<version>"
    )

    implementation(
        "io.github.miyako.fourd:four-d-orda:<version>"
    )

    implementation(
        "io.github.miyako.fourd:four-d-ktor:<version>"
    )
}
```

Compose application:

```kotlin
commonMain.dependencies {
    implementation(
        "io.github.miyako.fourd:four-d-compose:<version>"
    )
}
```

Offline application:

```kotlin
commonMain.dependencies {
    implementation(
        "io.github.miyako.fourd:four-d-offline:<version>"
    )
}
```

Publish through Maven Central when release requirements are met.

Avoid making developers import every module individually when a convenient aggregate artifact can provide the standard configuration.

## **11.3 Minimal quick start**

The following should be achievable with a small amount of application code:

```kotlin
val client = FourDClient.create {
    baseUrl = "https://my-server.example.com"

    authentication {
        forceLogin()
    }
}

client.auth.login(
    username = "john",
    password = "secret"
)

val catalog = client.dataStore.catalog()

val employees = client.dataStore
    .dataClass("Employees")

val results = employees.query {
    filterRaw("salary > 30000")
    top(50)
}
```

The real implementation must ensure that platform storage and Ktor engine dependencies are supplied through a clear platform configuration mechanism.

## **11.4 Complete example application**

The repository must contain a fully working sample application.

Suggested example: Employee Directory.

Features:

- Login screen.
- Authentication persistence.
- Catalog inspection.
- Employee list.
- Search.
- Filtering.
- Sorting.
- Employee details.
- Relation expansion.
- Create employee.
- Edit employee.
- Delete employee.
- Image display.
- Image upload.
- Offline cache.
- Pending mutation display.
- Synchronization status.
- Conflict resolution.
- Logout.

The same sample should run on Android, iOS and desktop.

# **12. Security requirements**

Security is a mandatory part of the implementation, particularly because the component will be used in enterprise applications.

## **12.1 Credential protection**

- Never log passwords.
- Never include credentials in URLs.
- Do not persist passwords by default.
- Use platform secure storage for sensitive tokens and session material.
- Do not expose credentials through debugging output.
- Clear sensitive state on logout.

## **12.2 Transport security**

- HTTPS by default.
- Certificate validation enabled.
- No permissive trust-all defaults.
- Optional certificate pinning through platform configuration.
- Configurable connection and request timeouts.
- No silent downgrade to HTTP.

## **12.3 Cookie isolation**

Cookie storage must be isolated by:

- Server origin.
- Application identity where appropriate.
- Session identity.

Two connections to different 4D servers must never share cookies accidentally.

## **12.4 Logging**

Provide configurable logging:

```kotlin
enum class FourDLogLevel {
    NONE,
    ERROR,
    WARNING,
    INFO,
    DEBUG,
    TRACE
}
```

Redact:

- Passwords.
- Authentication payloads.
- Cookies.
- Authorization headers.
- Sensitive entity attributes.
- Binary content.

Logging should be injectable so applications can integrate their existing monitoring infrastructure.

## **12.5 Multi-server support**

A single application may connect to several 4D databases.

Support:

```kotlin
val production = FourDClient.create {
    baseUrl = productionUrl
}

val development = FourDClient.create {
    baseUrl = developmentUrl
}
```

Each client must own its own:

- Session.
- Cookie jar.
- Authentication state.
- Catalog cache.
- Request configuration.
- Offline database namespace.
- Synchronization state.

## **12.6 Multi-tenant applications**

Provide a configurable tenant context, but do not presume a particular 4D tenancy implementation.

The SDK must support application-specific server functions or session context contracts for tenant selection and switching.

Changing tenants must invalidate or segregate the appropriate cached data and synchronization state.

# **13. Testing and compatibility**

The most important principle from the Flutter project should be carried over:

**Do not treat inferred 4D behavior as verified protocol behavior.**

Every important operation must be tested against an actual 4D Server.

## **13.1 Reference server**

Create a reproducible 4D reference project.

Suggested structure:

```plaintext
reference-server/
├── Project/
├── Data/
├── Web/
├── Methods/
├── Classes/
├── Settings/
├── Fixtures/
└── README.md
```

It should contain:

| Test area      | Fixture                                   |
| -------------- | ----------------------------------------- |
| Catalog        | Multiple exposed DataClasses              |
| Relations      | One-to-one and one-to-many                |
| Objects        | Object attributes and nested properties   |
| Calculations   | Calculated attributes                     |
| Aliases        | Alias attributes                          |
| Media          | Images and BLOBs                          |
| Functions      | DataStore, DataClass and entity functions |
| Singletons     | Shared singleton                          |
| Authentication | Multiple privilege levels                 |
| CRUD           | Create, update and delete                 |
| Concurrency    | Conflicting stamps                        |
| Transactions   | Atomic updates                            |
| Entity sets    | Creation, expiration and release          |
| Locking        | Lock and unlock                           |
| Errors         | Invalid requests and rejected operations  |

The fixture must be disposable and reproducible.

## **13.2 Test layers**

**Unit tests**

- URI builder.
- JSON serialization.
- Date conversion.
- Query construction.
- Cookie matching.
- Session state transitions.
- Error parsing.
- Entity dirty-field tracking.

**Transport tests**

Use Ktor MockEngine to test:

- HTTP methods.
- Headers.
- Cookies.
- Request bodies.
- Timeouts.
- Cancellation.
- Response parsing.

**Contract tests**

Test actual request/response shapes against recorded fixtures.

**Integration tests**

Execute requests against a real 4D Server.

**Cross-platform tests**

Run the same contract tests on:

- Android.
- iOS simulator.
- macOS.
- Windows.
- Linux.

**Compose tests**

Test:

- Session state observation.
- Loading state.
- Selection paging.
- Form editing.
- Error presentation.
- Image loading.

**Offline tests**

Test:

- Cache persistence.
- App restart.
- Outbox ordering.
- Network recovery.
- Failed uploads.
- Duplicate operation prevention.
- Stamp conflicts.
- Partial synchronization failure.

## **13.3 Compatibility ledger**

Create:

`compatibility/4d-rest.yaml`

Example:

```yaml
protocol:
  name: "4D REST / ORDA"

servers:
  - version: "20"
    status: partial

  - version: "20 R6"
    status: partial

  - version: "21"
    status: partial

  - version: "21 R4"
    status: unverified

features:
  catalog:
    status: verified
    versions: []

  force_login:
    status: verified
    versions: []

  legacy_login:
    status: unverified
    versions: []

  session_cookies:
    status: unverified
    versions: []

  entity_query:
    status: unverified
    versions: []

  entity_update:
    status: unverified
    versions: []

  entity_set:
    status: unverified
    versions: []

  file_upload:
    status: unverified
    versions: []
```

These initial statuses are placeholders, not claims of completed verification.

Each feature should support:

```yaml
status: verified
verified_against:
  - server: "21 R4"
    date: "YYYY-MM-DD"
    test_suite: "rest-contract"
```

Use these statuses consistently:

- `planned`
- `implemented`
- `unverified`
- `verified`
- `unsupported`
- `deprecated`

## **13.4 Shared Flutter/Kotlin fixtures**

This is an opportunity to avoid duplicated protocol research.

The Flutter and Kotlin repositories should eventually share:

```plaintext
4d-rest-spec/
├── protocol/
├── compatibility/
├── fixtures/
│   ├── catalog/
│   ├── authentication/
│   ├── query/
│   ├── entity/
│   ├── entityset/
│   ├── functions/
│   ├── upload/
│   └── errors/
└── reference-server/
```

Use the same JSON request/response fixtures for Dart and Kotlin.

The repositories should retain independent implementations, but share verified protocol contracts.

# **14. Repository documentation**

The repository must be suitable for external developers and coding agents.

Required documents:

| File                     | Purpose                                       |
| ------------------------ | --------------------------------------------- |
| `README.md`              | Product overview and quick start              |
| `AGENTS.md`              | Development rules and implementation guidance |
| `CONTRIBUTING.md`        | Contribution process                          |
| `LICENSE`                | Project license                               |
| `CHANGELOG.md`           | Release history                               |
| `docs/architecture.md`   | Architecture                                  |
| `docs/protocol.md`       | REST mapping                                  |
| `docs/authentication.md` | Authentication and sessions                   |
| `docs/orda.md`           | ORDA abstractions                             |
| `docs/catalog.md`        | Catalog discovery                             |
| `docs/offline.md`        | Offline and synchronization                   |
| `docs/compose.md`        | Compose integration                           |
| `docs/swift.md`          | Swift interoperability                        |
| `docs/codegen.md`        | Code generation                               |
| `docs/platforms.md`      | Platform-specific configuration               |
| `docs/security.md`       | Security policy                               |
| `docs/compatibility.md`  | Server compatibility                          |
| `docs/testing.md`        | Testing methodology                           |
| `docs/migration.md`      | Upgrade guidance                              |

The documentation should distinguish:

- Verified behavior.
- Documented but unverified behavior.
- SDK convenience abstractions.
- Application-defined server contracts.
- Unsupported features.

# **15. Development roadmap**

I recommend seven milestones.

The first release should prioritize the complete REST/ORDA foundation rather than trying to implement every mobile feature simultaneously.

## **Implementation milestones**

1. **M1 — Core and transport**

   Foundation
   - Gradle multiplatform workspace.
   - Shared type system.
   - Ktor transport.
   - Central URI builder.
   - JSON serialization.
   - Error handling.
   - Raw REST access.
   - Contract test infrastructure.
2. **M2 — Authentication and catalog**
   - Force login.
   - Legacy login.
   - Cookie lifecycle.
   - Session restoration.
   - Logout.
   - Catalog discovery.
   - Schema caching.
   - Server information.
3. **M3 — ORDA fundamentals**
   - DataStore.
   - DataClass.
   - Entity.
   - EntitySelection.
   - Query DSL.
   - Create/update/delete.
   - Stamp conflicts.
   - Pagination.
   - Entity sets.
4. **M4 — Advanced REST**
   - Exposed functions.
   - Shared singletons.
   - Atomic operations.
   - Locking.
   - Relations.
   - Deferred loading.
   - Images and BLOBs.
   - Upload/download.
   - Compute and distinct.
   - Diagnostics.
5. **M5 — Compose integration**
   - StateFlow helpers.
   - Selection state.
   - Paging.
   - Draft forms.
   - Session integration.
   - Authenticated images.
   - Multiplatform example application.
   - SwiftUI-facing facade.
6. **M6 — Code generation**
   - Catalog snapshots.
   - Gradle plugin.
   - Kotlin model generation.
   - Typed DataClass access.
   - Relation generation.
   - Function wrappers.
   - Catalog compatibility checks.
7. **M7 — Offline and mobile extensions**
   - SQLDelight cache.
   - Outbox.
   - Synchronization engine.
   - Conflict resolution.
   - Initial data bootstrap.
   - Push integration.
   - Deep links.
   - Background synchronization.

## **15.1 Release strategy**

| Release | Expected deliverable                 |
| ------- | ------------------------------------ |
| 0.1.0   | Transport, URI builder, raw REST     |
| 0.2.0   | Authentication, catalog and sessions |
| 0.3.0   | Dynamic ORDA and CRUD                |
| 0.4.0   | Advanced REST functionality          |
| 0.5.0   | Compose integration                  |
| 0.6.0   | Typed models and codegen             |
| 0.7.0   | Offline cache and outbox             |
| 0.8.0   | Synchronization and push extensions  |
| 1.0.0   | Stable, documented multiplatform SDK |

These are suggested release gates, not calendar commitments.

# **16. Definition of done**

The project should not be considered production-ready merely because it can successfully execute a GET request.

The following acceptance criteria define what constitutes a successful implementation.

## **16.1 Core SDK**

- Works from `commonMain`.
- No Compose dependency.
- No Android-specific dependencies in common code.
- Supports multiple 4D server connections.
- Centralized URI construction.
- Raw REST access.
- Correct JSON serialization.
- Cancellation and timeouts.
- Structured error handling.
- Configurable HTTP transport.

## **16.2 Authentication**

- Force login.
- Legacy authentication compatibility.
- Cookie persistence.
- Session restoration.
- Session expiration detection.
- Logout.
- Secure storage.
- Single-flight authentication.
- No uncontrolled session creation.

## **16.3 ORDA**

- Runtime catalog discovery.
- DataStore.
- DataClass.
- Entity.
- EntitySelection.
- Dynamic JSON entities.
- Typed entities.
- Query DSL.
- Create/update/delete.
- Optimistic concurrency.
- Atomic operations.
- Entity sets.
- Relations.
- Deferred references.
- Exposed functions.
- Shared singletons.
- Images and BLOBs.
- File uploads.

## **16.4 Compose**

- Authentication state.
- Query state.
- Pagination.
- Draft state.
- Authenticated image loading.
- Error handling.
- Lifecycle-aware operations.
- Working Android/iOS/desktop sample.

## **16.5 Offline**

- Persistent cache.
- Initial data bootstrap.
- Offline reads.
- Offline creates.
- Offline updates.
- Offline deletes.
- Ordered outbox.
- Reconnection.
- Conflict detection.
- Conflict resolution.
- Recovery after application termination.
- Explicit server synchronization contract.

## **16.6 Quality**

- Reference-server integration tests.
- Shared protocol fixtures.
- Compatibility ledger.
- Cross-platform CI.
- Security review.
- Documentation.
- Reproducible releases.
- Public API stability policy.

# **17. Final architectural decisions**

I would make the following decisions binding for the implementation.

| Decision             | Selected approach                       |
| -------------------- | --------------------------------------- |
| Repository           | `miyako/4d-kotlin`                      |
| Architecture         | Layered, modular KMP SDK                |
| UI                   | Optional Compose Multiplatform          |
| HTTP                 | Ktor                                    |
| Serialization        | kotlinx.serialization                   |
| Async                | Coroutines and Flow                     |
| Database             | SQLDelight                              |
| Authentication       | Force login first, legacy compatibility |
| Session storage      | Persistent, platform-aware cookie store |
| Data model           | Dynamic ORDA first                      |
| Typed model          | Optional catalog-driven codegen         |
| Code generation      | Gradle plugin + KotlinPoet              |
| Offline              | Independent module                      |
| Synchronization      | Pluggable, server-contract driven       |
| Testing              | Real 4D reference server                |
| Flutter relationship | Sibling implementation                  |
| Shared protocol      | Future `4d-rest-spec`                   |

There are five particularly important architectural rules:

**1. Never make Compose mandatory.**

The same implementation should be usable from Android, iOS, SwiftUI, desktop and potentially server-side Kotlin.

**2. Never make generated models mandatory.**

Developers should be able to connect to an unknown 4D database and start exploring its catalog immediately.

**3. Never conceal 4D protocol semantics.**

Entity stamps, deferred relations, entity sets, cookies, licensing and server-side transactions must remain visible to developers.

**4. Never claim complete offline synchronization without a server contract.**

Provide the cache, outbox and synchronization infrastructure, but make incremental synchronization correctness explicit.

**5. Never let the SDK become a closed abstraction.**

Raw REST, raw JSON and extensibility must remain available.

# **18. Additional strategic recommendation: a shared 4D SDK ecosystem**

I would not treat `4d-kotlin` as an isolated project.

The existing Flutter work provides an opportunity to develop a family of compatible 4D client libraries.

# **4D SDK ecosystem**

Shared protocol knowledge, independent native implementations

`4d-rest-spec`

Protocol definitions · Compatibility ledger · JSON fixtures · Reference server

## **4D Flutter**

Existing project

**Dart**

- `four_d`
- `four_d_flutter`
- `four_d_offline`
- `four_d_codegen`

## **4D Kotlin**

New project

**Kotlin**

- `four-d-orda`
- `four-d-compose`
- `four-d-offline`
- `four-d-codegen`

**4D Server**

Shared REST / ORDA backend

The shared specification repository could eventually contain:

- REST endpoint definitions.
- Request and response schemas.
- Authentication scenarios.
- Cookie/session fixtures.
- Error fixtures.
- Query examples.
- Server compatibility records.
- Catalog examples.
- Entity-set examples.
- Binary upload examples.
- A reproducible reference database.

This would prevent the Flutter and Kotlin implementations from gradually developing incompatible interpretations of the same 4D REST protocol.

# **19. Reference material**

These are the primary resources the implementation team should use.

| Resource                                                                                                                 | Purpose                            |
| ------------------------------------------------------------------------------------------------------------------------ | ---------------------------------- |
| [Official 4D-Mobile-App repository](https://github.com/4d/4D-Mobile-App?utm_source=chatgpt.com)                          | Native mobile generation reference |
| [4D Mobile App Server](https://github.com/4d/4D-Mobile-App-Server?utm_source=chatgpt.com)                                | Server-side mobile functionality   |
| [4D REST general API](https://developer.4d.com/docs/category/api-general?utm_source=chatgpt.com)                         | Global REST operations             |
| [4D DataClass API](https://developer.4d.com/docs/category/api-dataclass?utm_source=chatgpt.com)                          | Query and manipulation directives  |
| [$catalog documentation](https://developer.4d.com/docs/REST/catalog?utm_source=chatgpt.com)                              | Schema discovery                   |
| [Authentication and sessions](https://developer.4d.com/docs/REST/authUsers.html?utm_source=chatgpt.com)                  | Authentication and cookies         |
| [Entity sets](https://developer.4d.com/docs/REST/entityset?utm_source=chatgpt.com)                                       | Server-side selections             |
| [File uploads](https://developer.4d.com/docs/REST/upload?utm_source=chatgpt.com)                                         | Images and binary transfers        |
| [Singleton functions](https://developer.4d.com/docs/21-R4/REST/singleton?utm_source=chatgpt.com)                         | Shared singleton operations        |
| [Push notifications](https://developer.4d.com/go-mobile/docs/special-features/push-notification/?utm_source=chatgpt.com) | Mobile notification integration    |
| [Go Mobile](https://developer.4d.com/go-mobile/?utm_source=chatgpt.com)                                                  | Official mobile capabilities       |
| [miyako/4d-flutter](https://github.com/miyako/4d-flutter?utm_source=chatgpt.com)                                         | Architectural precedent            |
| [Ktor Multiplatform](https://ktor.io/docs/client-create-multiplatform-application.html?utm_source=chatgpt.com)           | HTTP implementation                |
| [Kotlin Multiplatform](https://kotlinlang.org/docs/multiplatform.html?utm_source=chatgpt.com)                            | Platform architecture              |
| [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/?utm_source=chatgpt.com)                         | UI integration                     |
| [SQLDelight](https://github.com/cashapp/sqldelight?utm_source=chatgpt.com)                                               | Local persistence                  |
| [KotlinPoet](https://github.com/square/kotlinpoet?utm_source=chatgpt.com)                                                | Code generation                    |

# **20. Recommended first implementation**

I would give the development agent a clear initial objective:

# **M1–M3: First working SDK**

Recommended first delivery

Deliver a usable Kotlin Multiplatform 4D REST/ORDA client before implementing the advanced extensions.

**It must demonstrate:**

1. Importing the SDK into a fresh Compose Multiplatform project.
2. Connecting to a real 4D Server.
3. Authenticating using force login.
4. Preserving and restoring the session.
5. Discovering the database catalog.
6. Querying a DataClass dynamically.
7. Retrieving an individual entity.
8. Creating, modifying and deleting entities.
9. Handling `__STAMP` conflicts.
10. Displaying the resulting data in a Compose screen.

**Deliverables:**

- Working Gradle modules.
- Public Kotlin API.
- Reference-server project.
- Automated tests.
- Android and iOS sample.
- Desktop sample.
- Developer documentation.
- Compatibility ledger.

My recommendation is to make `miyako/4d-kotlin` a serious, independently usable SDK rather than a thin adapter.

The differentiator should be that developers can import it and get an entire 4D application infrastructure: authentication, sessions, ORDA, files, application context, offline persistence, synchronization, and Compose integration, while retaining complete control over their application architecture.

**One final distinction matters:** the SDK should aim to exceed Go Mobile in flexibility and extensibility, not claim automatic parity with every capability of its generated applications. Where Go Mobile relies on specialized server-side or native functionality, 4D Kotlin should supply a reusable implementation or a documented extension contract.

That gives the project a credible path to becoming the Kotlin counterpart to `4d-flutter`, with a shared protocol foundation and a much broader application-development audience.