# Settlement reliability

See the [quick start](README.md#quick-start) for setup and a complete demonstration. This document explains where a failure leaves the data and what the tests establish.

## Processing boundaries

| Stage | Completion signal | If processing fails |
|---|---|---|
| REST → Kafka | The API receives the Kafka acknowledgement and returns 202. | A timeout can leave publication uncertain. Repeating a POST can create another Kafka record. |
| Kafka → RocketMQ | All synchronous sends for the current pending bets return `SEND_OK`, or no bets match. | A later send can fail after earlier instructions have reached RocketMQ. Kafka can redeliver the outcome. |
| RocketMQ → H2 | The transactional service returns after commit or an accepted duplicate. The listener returns `CONSUME_SUCCESS`. | An exception rolls back the transaction. The listener requests redelivery with `RECONSUME_LATER`. |

The event consumer commits the sample-data check before starting its Kafka listener. This prevents a retained outcome from matching against an uninitialized table. The local startup checks do not establish partition assignment. The settlement service assumes that bets already exist.

### Concurrent settlement and replay

The settlement service verifies the stored bet's identifiers, prediction and amount before invoking `Bet.settle`. Amount comparison is numeric, so 500 and 500.00 agree. The message carries the prediction and the calculated result. It lacks the actual winner needed to recompute the result independently.

If two transactions load version N, the first can commit version N+1. A stale write using version N fails optimistic locking. On redelivery, the service reloads the current row. An identical result performs no update and leaves the version unchanged. A different result raises `SettlementConflictException`.

Consider three pending bets. Publication for bet 1 succeeds, publication for bet 2 fails and bet 3 has not yet been sent. A replay queries pending bets again. If bet 1 has committed, matching skips it. Otherwise bet 1 can receive another instruction. Failure after a database commit but before broker acknowledgement can also cause duplicate delivery.

No distributed transaction spans the two brokers and H2. After exhaustion some bets may still be pending. Before replay, confirm the authoritative outcome, inspect existing settlements, fix the original fault and resubmit only the verified event. A new POST does not remove DLT history. Two contradictory outcomes can settle different bets against different winners. Per-bet locking cannot resolve that conflict.

## Kafka recovery

The API uses a string event ID key and JSON value. Producer idempotence reduces duplicates during producer retries. It does not deduplicate separate HTTP submissions. The service waits up to five seconds on the send future. A 503 can occur even if publication eventually succeeds.

Group `betting-event-consumer-group` uses `RECORD` acknowledgement, automatic commits disabled and `earliest` for partitions without a committed offset. The listener reads raw bytes and parses JSON locally. That lets the dead-letter producer preserve the original bytes even for malformed JSON.

- `InvalidMessageException` covers malformed outcomes and rejected fields. These skip retries. Spring Kafka's standard fatal classifications also apply.
- Other processing failures, including temporary RocketMQ publication failures, receive **one initial delivery plus three retries** with a fixed 1,000 ms interval. The local overrides are `OUTCOMES_RETRY_MAX_RETRIES` and `OUTCOMES_RETRY_INTERVAL_MS`. Processing and native client retries add to elapsed time.
- `DeadLetterPublishingRecoverer` publishes the original key and value to the same partition of `event-outcomes.DLT` with source and exception headers. The DLT must have at least as many partitions as the source. Treat diagnostic headers as potentially sensitive.
- Normal completion or confirmed recovery permits the next offset to be committed. Failed DLT publication propagates the error and rewinds the record. Recovery may repeat and delay later records on that partition. A crash between publication and offset commit can produce duplicates.

## RocketMQ recovery

The native producer has a 5,000 ms send timeout and two configured send retries. The concurrent consumer uses one message per callback. Invalid payloads, unknown bets, mismatches and conflicts are logged as permanent failures. They still request broker recovery to avoid discarding messages. Database outages, stale writes and unexpected errors also request redelivery.

The broker uses group-specific recovery topics for `betting-settlement-consumer-group`.

| Purpose | Topic |
|---|---|
| Retry | `%RETRY%betting-settlement-consumer-group` |
| Dead letter | `%DLQ%betting-settlement-consumer-group` |

With `maxReconsumeTimes=3` the normal clustered path allows the first delivery and three reconsumes. A failure at reconsume count 3 is eligible for DLQ routing. Broker settings and send-back failures can affect observed counts. This is based on the [5.3.2 client](https://github.com/apache/rocketmq/blob/rocketmq-all-5.3.2/client/src/main/java/org/apache/rocketmq/client/impl/consumer/DefaultMQPushConsumerImpl.java) and [broker routing code](https://github.com/apache/rocketmq/blob/rocketmq-all-5.3.2/broker/src/main/java/org/apache/rocketmq/broker/processor/AbstractSendMessageProcessor.java). Retry exhaustion and DLQ routing were **not verified live**.

## Automated verification

The [86 automated tests](README.md#automated-tests) cover request validation and HTTP responses, winner determination, settlement transitions, identity checks, duplicate and conflicting results, and publication failures. Service tests use mocked repositories and messaging clients. Matching tests simulate partial publication and replay.

The suite does not exercise startup ordering, Kafka listener recovery, DLT send failures or offset handling, RocketMQ acknowledgements, database rollback or concurrent optimistic locking. The sections above describe production behavior. The separate live run below records which paths were observed.

## Live verification

The Windows run used fresh Compose containers and an isolated file-based H2 database. **21 checks passed, zero failed.** The [database snapshots](README.md#live-verification) come from direct SQL reads.

| Check group | Observed evidence |
|---|---|
| Startup | Kafka and RocketMQ started. Both Kafka topics had three partitions with leaders and in-sync replicas. The registered broker reported four read and four write queues. |
| Initialization | The event consumer confirmed initialization at 13:07:29 local time. All three partitions were assigned at 13:08:10. The API responded and the H2 console returned 200. |
| Settlement | Event 1001 with winner 10 returned 202. Three RocketMQ publication IDs matched three accepted settlements with zero reconsumes. Replay found no pending bets for that event. |
| Validation | Missing IDs, negative IDs, blank name and malformed JSON returned 400 with `application/problem+json`. |
| Lifecycle | Duplicate startup returned exit code 1 and retained the original PIDs. Stop, repeated stop and restart succeeded. The same containers, rows and versions survived. The original demo database and unrelated JVMs were preserved. |
| Termination | Both RocketMQ containers reported exit 137 on the first stop with `OOMKilled=false`. The observed restart does not establish graceful shutdown or guaranteed message draining. |

### Recovery on Kafka partition 0

| Source offset | Record | Observation |
|---:|---|---|
| 0 | Event 1001 | Three pending bets matched |
| 1 | Duplicate event | Zero pending bets matched |
| 2 | Key `1001`, malformed payload `{` | First attempt went to DLT partition 0, offset 0. A DLT read confirmed the key and payload. |
| 3 | Valid replay | HTTP 202 and zero pending bets. The group offset and log end reached 4 with zero lag. |

Two additional recovery scenarios were not run live. These were RocketMQ retry exhaustion with DLQ routing, and extended broker outages including Kafka transient retry exhaustion. Malformed-record recovery exercises a different path.

## Inspection commands

With the local stack running, use these read-only checks from the project root. Empty partitions may have no committed offset.

```powershell
docker exec betting-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --describe --topic 'event-outcomes(\.DLT)?'
docker exec betting-kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --describe --group betting-event-consumer-group
docker exec betting-rocketmq-broker sh mqadmin clusterList -n rocketmq-nameserver:9876
docker exec betting-rocketmq-broker sh mqadmin topicRoute -n rocketmq-nameserver:9876 -t bet-settlements -l
```
