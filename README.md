# Sports betting settlement

The REST API publishes a final event outcome to Kafka. The event consumer finds pending bets for that event, compares each prediction with the winner and sends one settlement instruction per bet to RocketMQ. The settlement consumer applies each result in a transaction and stores it in H2.

[Quick start](#quick-start) · [Prerequisites](#prerequisites) · [API](#rest-api) · [Architecture](#architecture) · [Tests](#automated-tests) · [Troubleshooting](#troubleshooting)

## Quick start

> **Use Windows PowerShell, not Windows Command Prompt (CMD).** After cloning or extracting the project, run commands from the project root containing `pom.xml` and `start.ps1`. Only the alternatives labeled **CMD** are for Command Prompt.

Use JDK 21, Maven and Docker Desktop running Linux containers. See [prerequisites](#prerequisites) for installation and configuration. No IDE, local broker installation or separate database server is required.

### 1. Get the project

Clone with Git or download and extract the repository ZIP.

```powershell
git clone https://github.com/rahulsingh336/sports-betting-settlement.git
Set-Location sports-betting-settlement
Get-Location
Get-ChildItem
```

### 2. Check the environment

```powershell
java -version
javac -version
mvn -version
docker --version
docker compose version
docker info
```

Both Java commands and Maven should report Java 21. Check that `docker info` returns server information. If a check fails, follow [setup instructions](#prerequisites) before continuing.

### 3. Build and test

```powershell
mvn clean install
```

Expect `BUILD SUCCESS` and [86 passing tests](#automated-tests) across five modules. Maven downloads dependencies, installs the modules locally and packages three executable JARs. The first build may take longer.

```text
betting-api/target/betting-api-1.0.0-SNAPSHOT.jar
betting-event-consumer/target/betting-event-consumer-1.0.0-SNAPSHOT.jar
betting-settlement-consumer/target/betting-settlement-consumer-1.0.0-SNAPSHOT.jar
```

### 4. Start the stack in Windows PowerShell

If you have run this demo before, check [how to use a fresh database](#fresh-demonstration) first. A normal restart preserves results.

```powershell
.\start.ps1
```

**CMD alternative**

```cmd
powershell.exe -File .\start.ps1
```

The script checks for Java, Docker, the JARs and active PIDs. It starts or reuses the Compose containers, waits for Kafka administration and RocketMQ broker registration, and provisions `event-outcomes`, `event-outcomes.DLT` and `bet-settlements`. No manual topic setup is needed. Docker may need to download images on the first run.

The event consumer initializes the H2 schema and inserts sample bets if the table is empty. Once that transaction commits, it starts Kafka consumption. The script then starts the settlement consumer and finally the API.

### 5. Check infrastructure and API availability

```powershell
docker compose ps
docker compose logs --tail 100
Invoke-WebRequest -Uri 'http://localhost:8080/api/events/outcomes' -Method Options -UseBasicParsing
```

Look for `betting-kafka`, `betting-rocketmq-nameserver` and `betting-rocketmq-broker`. The logs command is optional. OPTIONS should return HTTP 200 without publishing an event.

### 6. Inspect the sample bets

Open the [H2 Console](http://localhost:8082/h2-console), enter these settings and select **Connect**.

| Setting | Value |
|---|---|
| Driver Class | `org.h2.Driver` |
| JDBC URL | `jdbc:h2:file:~/sports-betting-data/betting;AUTO_SERVER=TRUE` |
| User Name | `sa` |
| Password | Leave empty |

If you set `BETTING_DB_PATH`, use the [corresponding JDBC URL](#fresh-demonstration). Run this query now and again after submitting the outcome.

```sql
SELECT BET_ID, USER_ID, EVENT_ID, EVENT_MARKET_ID, EVENT_WINNER_ID,
       BET_AMOUNT, STATUS, VERSION
FROM BETS
ORDER BY BET_ID;
```

On a fresh database, all four bets start at version 0. H2 generates the bet IDs, which can differ in an existing database. In `BETS`, `EVENT_WINNER_ID` holds the user's **prediction**.

| User ID | Event ID | Market ID | Predicted winner | Amount | Status |
|---:|---:|---:|---:|---:|---|
| 101 | 1001 | 1 | 10 | 500.00 | PENDING |
| 102 | 1001 | 1 | 20 | 1000.00 | PENDING |
| 103 | 1001 | 1 | 10 | 750.00 | PENDING |
| 104 | 1002 | 1 | 30 | 250.00 | PENDING |

### 7. Submit an outcome and verify settlement

```powershell
Invoke-RestMethod `
    -Uri 'http://localhost:8080/api/events/outcomes' `
    -Method Post `
    -ContentType 'application/json' `
    -Body '{"eventId":1001,"eventName":"India vs Australia","eventWinnerId":10}'
```

The [REST API](#rest-api) returns **202 Accepted** when Kafka acknowledges publication.

```json
{"message":"Event outcome published successfully","eventId":1001}
```

Settlement is asynchronous. After a few seconds, rerun the [H2 query](#6-inspect-the-sample-bets). Expect **WON** for users 101 and 103, **LOST** for 102 and **PENDING** for 104, whose bet belongs to event 1002. Compare the [recorded versions](#live-verification).

Repeat the POST after settlement. No pending bets remain for 1001, so statuses and versions stay unchanged. A [duplicate settlement instruction](#domain-model) is handled separately.

### 8. Inspect application logs

```powershell
Get-Content .\logs\betting-api.log -Tail 50
Get-Content .\logs\betting-event-consumer.log -Tail 50
Get-Content .\logs\betting-settlement-consumer.log -Tail 50
# Follow one log until Ctrl+C. The applications keep running.
Get-Content .\logs\betting-event-consumer.log -Tail 50 -Wait
```

The corresponding stderr files are `betting-api-error.log`, `betting-event-consumer-error.log` and `betting-settlement-consumer-error.log` in `logs\`.

### 9. Stop and restart in Windows PowerShell

```powershell
.\stop.ps1
```

**CMD alternative**

```cmd
powershell.exe -File .\stop.ps1
```

The script checks each recorded PID against the Java JAR command line, then stops the API, event consumer and settlement consumer in that order. Windows `Stop-Process` can interrupt work and does not guarantee graceful shutdown. `docker compose stop` retains containers. Database files and logs remain available. The next launch replaces application logs.

Run `.\start.ps1` to restart with the same database path. Settlements survive restart. Broker data may be lost if containers are explicitly deleted or recreated.

## Fresh demonstration

With the stack stopped, choose a new file in this PowerShell session. Keep the session for restarts and use the printed JDBC URL in the console. The previous database stays intact.

```powershell
$env:BETTING_DB_PATH = (
    Join-Path $env:TEMP ("settlement-" + [guid]::NewGuid())
).Replace('\','/')
.\start.ps1
"jdbc:h2:file:$($env:BETTING_DB_PATH);AUTO_SERVER=TRUE"
```

Check for four pending bets before submitting. A new file does not isolate Kafka records, offsets or RocketMQ messages. For an independent demo, use a clean local Docker engine with free ports. Check existing containers with `docker ps -a`.

## Prerequisites

### Java 21 and Maven

Install a [Java 21 JDK](https://adoptium.net/temurin/releases/?version=21) and [Apache Maven](https://maven.apache.org/install.html). Add the Maven `bin` directory to PATH. Run the [environment checks](#2-check-the-environment). Expect `openjdk version "21.x.x"`, `javac 21.x.x` and Maven reporting `Java version: 21.x.x`. Patch versions may differ.

Maven normally uses `JAVA_HOME` and may use Java 17 when PATH selects Java 21. Inspect both settings. If needed, substitute your JDK directory below to select it for this session.

```powershell
$env:JAVA_HOME
where.exe java
$env:JAVA_HOME = "C:\path\to\jdk-21"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
javac -version
mvn -version
```

### Docker and Compose

Install [Docker Desktop for Windows](https://docs.docker.com/desktop/setup/install/windows-install/) with Compose v2. Use Linux containers for the Kafka and RocketMQ images.

`docker --version` and `docker compose version` check the clients. If `docker info` cannot reach the server, open Docker Desktop, wait for the engine and retry. Java applications run on the host.

### PowerShell and Git

```powershell
$PSVersionTable.PSVersion
Get-ExecutionPolicy -List
```

The scripts were verified in Windows PowerShell 5.1. Other shells and operating systems are unverified. If scripts are blocked, review them first. Where permitted by your organization, the following command sets a [session-only execution policy](https://learn.microsoft.com/en-us/powershell/module/microsoft.powershell.security/set-executionpolicy?view=powershell-5.1).

```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy RemoteSigned
```

Organizational policies can take precedence. Follow your organization's requirements. [Git for Windows](https://git-scm.com/install/windows) is optional if you use a ZIP. Check a Git installation with `git --version`.

### Required host ports

| Port | Purpose |
|---:|---|
| 8080 | REST API |
| 8082 | Event consumer web server and H2 console |
| 9092 | Kafka |
| 9876 | RocketMQ NameServer |
| 10909 | RocketMQ broker VIP communication |
| 10911 | RocketMQ broker |
| 10912 | RocketMQ broker HA port |

Check before a fresh start. Inspect the owning process with `Get-Process -Id <process-id>`, substituting the numeric ID from the output. Leave unrelated applications alone.

```powershell
Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue |
    Where-Object { $_.LocalPort -in @(8080, 8082, 9092, 9876, 10909, 10911, 10912) } |
    Select-Object LocalPort, OwningProcess
```

[Return to the quick start](#quick-start).

## Architecture

```mermaid
flowchart TD
    Client[REST client] -->|POST outcome| API[Betting API]
    API --> Kafka["Kafka · event-outcomes"]
    Kafka --> Match[Betting Event Consumer]
    Match -->|Read pending bets| DB[("Shared H2 database")]
    Match -->|One instruction per bet| MQ["RocketMQ · bet-settlements"]
    MQ --> Settle[Betting Settlement Consumer]
    Settle -->|Commit settlement| DB
    Match -.->|Failed outcome| DLT["Kafka · event-outcomes.DLT"]
```

Kafka carries one outcome per submission. RocketMQ carries the individual settlement instructions produced from that outcome. The three executable applications separate HTTP publication, matching and transactional settlement. Each has its own lifecycle and can be tested independently. Only the two consumers access H2.

### Technology stack

These are the versions used for verification, not a list of minimum supported versions.

| Area | Verified versions |
|---|---|
| Build and runtime | JDK 21.0.2, Maven 3.8.2, Spring Boot 3.5.7 |
| Messaging | Apache Kafka 3.9.1, Spring Kafka 3.3.10, Apache RocketMQ broker and client 5.3.2 |
| Persistence | Spring Data JPA 3.5.5, Hibernate ORM 6.6.33.Final, H2 2.3.232 |
| JSON and validation | Jackson Databind 2.19.2, Jakarta Bean Validation API 3.0.2 |
| Test | JUnit Jupiter 5.12.2, Mockito 5.17.0, Maven Surefire 3.5.4 |
| Local tooling | Windows PowerShell 5.1, Docker Engine 20.10.11, Docker Compose 2.2.1 |

### Maven modules

| Module | Role |
|---|---|
| `betting-common` | Library: message records and shared validation exception |
| `betting-persistence` | Library: Bet, domain exception, repository and JPA configuration |
| `betting-api` | App: REST validation and Kafka publication |
| `betting-event-consumer` | App: Kafka consumption, matching and RocketMQ publication |
| `betting-settlement-consumer` | App: RocketMQ consumption and transactional updates |

### Database choice

The consumers run in separate JVMs, so each would see its own database with an embedded `jdbc:h2:mem:` URL. H2 automatic mixed mode (`AUTO_SERVER=TRUE`) lets both share one local file and preserves settlements across restarts. Hosting in-memory H2 over TCP would require managing another server.

**The file-based runtime deviates from the literal in-memory database requirement.** It is intended for one host.

## REST API

`POST /api/events/outcomes` accepts `Content-Type: application/json`.

| Field | Meaning | Validation |
|---|---|---|
| `eventId` | Event identifier | Required positive 64-bit integer |
| `eventName` | Event name | Required nonblank string |
| `eventWinnerId` | Actual winning participant | Required positive 64-bit integer |

Use the [PowerShell request](#7-submit-an-outcome-and-verify-settlement) or run the equivalent command below to see the HTTP status and headers.

```powershell
'{"eventId":1001,"eventName":"India vs Australia","eventWinnerId":10}' |
    curl.exe -i -X POST `
    'http://localhost:8080/api/events/outcomes' `
    -H 'Content-Type: application/json' `
    --data-binary '@-'
```

### Validation and errors

The API checks JSON types and validates fields before publishing. Send integer IDs as JSON numbers. Quoted IDs, fractional IDs, missing bodies and malformed JSON return 400. Field errors are grouped by name in an RFC 9457 ProblemDetail response.

For `{"eventName":"India vs Australia"}`, the API returns HTTP 400 with `application/problem+json`.

```json
{
  "type": "about:blank",
  "title": "Validation failed",
  "status": 400,
  "detail": "One or more request fields are invalid",
  "instance": "/api/events/outcomes",
  "errors": {
    "eventId": ["Event ID is required"],
    "eventWinnerId": ["Event winner ID is required"]
  }
}
```

| HTTP status | Meaning |
|---|---|
| 202 | Kafka acknowledged the outcome. Settlement continues asynchronously. |
| 400 | Missing or invalid fields, invalid types or unreadable JSON |
| 405 | Unsupported HTTP method |
| 415 | Unsupported media type |
| 503 | Publication could not be confirmed. Kafka may have received the event before a timeout. |
| 500 | Unexpected internal error |

## Domain model

[Bet](betting-persistence/src/main/java/com/sportygroup/betting/persistence/entity/Bet.java) accepts positive user, event, market and predicted winner IDs and a positive `BigDecimal` stake. The application cannot reassign these attributes or the generated identity through public setters. `determineResult(actualWinnerId)` compares the prediction with the actual winner without changing state. Only `settle(result)` applies a transition.

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> WON
    PENDING --> LOST
    WON --> WON: Duplicate settlement
    LOST --> LOST: Duplicate settlement
```

A duplicate is a no-op. A change from `WON` to `LOST` or vice versa raises a conflict. A null result or `PENDING` is invalid. Keeping these decisions in the entity gives every caller the same rules.

## Messaging

**Kafka.** The API sends the request fields as JSON to `event-outcomes` with the event ID as a string key. With a stable partition count, outcomes for a given event use the same partition. Kafka ordering is per partition. The producer uses `acks=all`, idempotence and three configured retries. Group `betting-event-consumer-group` uses record acknowledgement with automatic commits disabled.

**RocketMQ.** `BetSettlementProducer` sends JSON to `bet-settlements`, keyed by bet ID, and waits for `SEND_OK`. That confirms publication. `BetSettlementConsumer` performs the database work through the service. The example below shows an instruction for user 102 when the actual winner was 10.

```json
{
  "betId": 2, "userId": 102, "eventId": 1001, "eventMarketId": 1,
  "eventWinnerId": 20, "betAmount": 1000.00, "status": "LOST"
}
```

Here `eventWinnerId` means the **predicted** winner. The settlement consumer checks the bet ID, user, event, market, prediction and numeric amount against the stored bet. The instruction contains no actual winner for an independent recalculation.

## Transactions and recovery

The settlement service updates the bet transactionally. JPA detects stale writes with `@Version`. The listener reports success after commit. Kafka, RocketMQ and H2 commit separately, so partial publication may require replay. There is no end-to-end exactly-once guarantee.

See [RELIABILITY.md](RELIABILITY.md) for concurrent updates, rollback, retry counts, dead-letter routing and recovery limits.

## Automated tests

### Build and test

Run the recommended build from the project root to compile all modules, execute the tests and package the three executable Spring Boot JARs.

```powershell
mvn clean install
```

Surefire reported 86 passes with zero failures, errors or skips. Reports are under each tested module's `target/surefire-reports/`.

| Module | Tests |
|---|---:|
| betting-common | 0 |
| betting-persistence | 19 |
| betting-api | 24 |
| betting-event-consumer | 15 |
| betting-settlement-consumer | 28 |
| **Total** | **86** |

The suite includes 66 unit tests for domain rules, matching, publication and settlement services, plus 20 Spring MVC tests for validation and HTTP responses. It requires no running brokers or database.

### Run tests separately

To run the tests without packaging, use `mvn test`.

### Build without executing tests

If an environment issue prevents test execution, this fallback still compiles test sources.

```powershell
mvn clean install -DskipTests
```

If test compilation itself is blocked, skip both compilation of test sources and test execution. Quote the dotted property in PowerShell.

```powershell
mvn clean install "-Dmaven.test.skip=true"
```

Neither fallback establishes that the tests pass.

## Live verification

**21 passed, zero failed, two unexecuted.** A separate Windows run covered startup, topic provisioning, REST validation, settlement, malformed Kafka recovery, replay, shutdown and restart. The table shows status/version from SQL reads. Replay used the same POST. The automated suite checks duplicate settlements at the domain and service levels.

| User | Seed | After settlement | After replay | After restart |
|---:|---|---|---|---|
| 101 | PENDING/0 | WON/1 | WON/1 | WON/1 |
| 102 | PENDING/0 | LOST/1 | LOST/1 | LOST/1 |
| 103 | PENDING/0 | WON/1 | WON/1 | WON/1 |
| 104 | PENDING/0 | PENDING/0 | PENDING/0 | PENDING/0 |

RocketMQ retry exhaustion and DLQ routing, and extended broker outages, were not exercised live. [Verification evidence and limits](RELIABILITY.md#live-verification) include Kafka offsets and recovery details.

## Troubleshooting

```powershell
docker info
docker compose ps -a
docker compose logs --tail 100
docker logs --tail 100 betting-kafka
docker logs --tail 100 betting-rocketmq-nameserver
docker logs --tail 100 betting-rocketmq-broker
Get-ChildItem .\logs
Get-Content .\logs\*-error.log -Tail 50
```

| Symptom | Action |
|---|---|
| Java missing or wrong version | Install JDK 21 and check `JAVA_HOME`, `where.exe java` and PATH under [Java and Maven](#java-21-and-maven). |
| Maven missing or using Java 17 | Install Maven, add its `bin` to PATH, correct `JAVA_HOME` and rerun `mvn -version`. |
| Docker or Compose missing | Install Docker Desktop and verify `docker compose version`. |
| Daemon unavailable or image pull fails | Start Docker Desktop, check `docker info`, Linux container mode, internet and registry access. |
| Port occupied | [Identify its owner](#required-host-ports) before taking action. |
| Missing JAR | Run `mvn clean install`. |
| Execution policy blocks a script | In Windows PowerShell, check `Get-ExecutionPolicy -List`. If permitted, use the [session-only setting](#powershell-and-git) and run the script in that same window. |
| Kafka or RocketMQ timeout | Check Compose status and the corresponding container logs above. For RocketMQ inspect both NameServer and broker. |
| Topic creation fails | Check broker readiness, [Compose](docker-compose.yml), [broker settings](rocketmq/broker.conf) and [topic counts](RELIABILITY.md#inspection-commands). |
| Startup fails or duplicate start rejected | Inspect [application logs](#8-inspect-application-logs) and stderr. For a partial or existing project stack run `.\stop.ps1`, resolve the cause, then run `.\start.ps1`. If a PID mismatches, inspect it manually. |
| H2 cannot connect or reports a lock | Confirm the event consumer is running, both JVMs use the same path and the exact JDBC URL includes `AUTO_SERVER=TRUE`. Check other JVMs using the file. |
| Bets already settled | State survives restart. Use a [fresh demonstration](#fresh-demonstration). |
| Status still pending | Wait briefly, refresh the query and follow both consumer logs. Check the event ID and broker status. |

## Assumptions and limitations

Only event-winner bets are supported. The market ID is part of bet identity. Odds, payouts, event corrections and resettlement are outside scope. Each event must have one authoritative final outcome. Conflicting outcomes can settle different pending bets inconsistently.

Run this demonstration on a trusted local machine. The API has no authentication or authorization, H2 uses demo credentials and Compose publishes broker ports. Keep these ports inaccessible to untrusted networks. The scripts and shared H2 file are designed for local execution.

## Development approach

I used AI assistance for implementation, tests and documentation.
