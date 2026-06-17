# jFIX

A small, runnable **FIX 4.2** acceptor + initiator built by reusing the OpenRealm
game-server network SDK patterns. It demonstrates how far the game server's TCP
plumbing carries over to a financial protocol — and where FIX needs things a
best-effort game protocol deliberately omits.

## What it does

A server (acceptor) accepts TCP (and WebSocket) connections, runs a FIX session
(Logon → Heartbeat keepalive → Logout) with per-direction sequence numbers, and
processes the full order-management lifecycle — NewOrderSingle, OrderStatusRequest,
OrderCancelReplaceRequest, OrderCancelRequest — routing each through a pluggable
`BrokerageGateway` and translating the broker's responses back into
ExecutionReport / OrderCancelReject. The demo initiator places a resting limit
order, queries it, amends it, cancels it, then tries an invalid cancel (which
comes back as an OrderCancelReject).

## Messages implemented

**Session layer:** Logon (A), Logout (5), Heartbeat (0), TestRequest (1),
ResendRequest (2), Reject (3), SequenceReset (4).

**Application (order management):** NewOrderSingle (D), ExecutionReport (8),
OrderCancelRequest (F), OrderCancelReplaceRequest (G), OrderCancelReject (9),
OrderStatusRequest (H), BusinessMessageReject (j).

Not implemented: market data, quotes, allocations, lists, security/trading-session
definition — these need repeating-group support in the codec (see below). Ask and
they can be added.

## Brokerage dispatch

The point of the order layer is the seam in `com.jfix.brokerage`. A handler
decodes a FIX message into a broker-neutral `BrokerOrder`, calls the
`BrokerageGateway`, and turns the returned `BrokerEvent`s back into FIX:

```
FIX NewOrderSingle ─▶ OrderLogic ─▶ BrokerageGateway.placeOrder() ─▶ broker
                          ◀── BrokerEvent(ACK/FILL/…) ── translated to ── ExecutionReport ─▶ client
```

- `SimulatedBrokerageGateway` (default) — in-memory order book; limit orders rest,
  market orders fill immediately.
- `RestBrokerageGateway` — maps order intents onto a REST broker API
  (Alpaca/IBKR/Tradier-style) with `java.net.http.HttpClient`. Runs in `dryRun`
  mode by default (builds + logs the request without sending). To route real
  orders: `engine.setBrokerage(new RestBrokerageGateway(baseUrl, apiKey, false))`
  and fill in `toBrokerEvents(...)` for your broker's JSON.

Real venues ack over HTTP but report fills asynchronously (webhook/stream), so a
production gateway returns the ack here and feeds later fills back through the
engine as unsolicited ExecutionReports — the translation in `OrderLogic` is the
same either way.

## How it maps to the OpenRealm SDK

| OpenRealm (game server) | jFIX | What changed |
|---|---|---|
| `NioServer` | `FixNioServer` | Ported almost verbatim — transport is protocol-agnostic |
| `ClientSession` | `FixSession` | Same I/O shape; adds CompIDs + sequence numbers + heartbeat clocks |
| `Packet` | `FixMessage` | Adds the standard FIX session header on the base class |
| `@PacketId(byte)` | `@FixMessageType(String)` | MsgType string ("A","D","8") instead of a packet-id byte |
| `@SerializableField(order)` | `@FixField(tag)` | Wire key is the FIX tag number, so fields are self-describing |
| `@PacketHandlerServer` | `@FixHandler` | Same static `(engine, message)` reflection-bound dispatch |
| `PacketType` registry | `FixMessageRegistry` | MsgType ↔ class map, built by classpath scan |
| `IOService` (binary codec) | `FixCodec` | tag=value + `BodyLength`(9) + `CheckSum`(10) instead of a 5-byte length header |
| `parsePackets()` length framing | `FixFrameBuffer` | Frame size derived from BodyLength, not a fixed-offset prefix |
| `RealmManagerServer` dispatch/loop | `FixEngine` | Reflection handler registry + process loop, plus FIX sequencing/heartbeats |
| `WorkerThread` | `WorkerThread` | Daemon pool + `submitAndForkRun`; trimmed to a single pool |
| `TimedWorkerThread` | `TimedWorkerThread` | Fixed-rate loop; drives the engine's process/heartbeat/stats ticks |
| `WebSocketGameServer` / `WebSocketClientSession` | `FixWebSocketServer` / `FixWebSocketSession` | FIX-over-WebSocket bridge into the same codec pipeline (browser front-ends) |
| NioServer timeout thread | reaper in `FixNioServer` | Drops connections that never send a Logon |
| `ClientSession` `sharedBytes*` counters | `FixSession` byte/message counters | Per-session bandwidth, logged periodically by the engine |

## What's intentionally NOT production FIX

These are the "hard 20%" — the session-layer guarantees a game protocol never
needs, called out where they're stubbed:

- **No persistent message store / replay.** Sequence numbers live in memory and
  reset on restart. A `ResendRequest` is acknowledged but not replayed
  (`SessionLogic.onResendRequest`). A real engine persists the outbound stream
  and replays or gap-fills.
- **Gap handling is minimal.** A detected gap sends a `ResendRequest` and waits;
  out-of-order messages aren't queued/reconciled.
- **No repeating groups, no full validation/conformance** (required-tag checks,
  ordering rules, encryption, FIXT, etc.).

For real venue connectivity you'd use **QuickFIX/J**, which implements this
session layer; you'd plug business logic into its `Application` callbacks much
like the `@FixHandler` methods here.

## Build & run

```sh
mvn -DskipTests package

# terminal 1 — start the acceptor (TCP 9999, WebSocket 10000)
java -jar target/jfix.jar

# terminal 2 — run the demo initiator (TCP); walks the full order lifecycle
java -cp target/jfix.jar com.jfix.client.ClientLauncher

# or the WebSocket initiator
java -cp target/jfix.jar com.jfix.client.WebSocketClientLauncher
```

You'll see the Logon handshake, the order lifecycle (New → Status → Replaced →
Canceled → Cancel-Reject), heartbeats both directions, periodic `STATS` lines,
then Logout. Raw frames are logged with the SOH delimiter shown as `|`, e.g.
`8=FIX.4.2|9=...|35=D|...|10=NNN|`.

The acceptor also opens a WebSocket port (TCP port + 1) that registers each
browser connection as a `FixWebSocketSession` and feeds its frames through the
exact same `FixCodec` + `FixEngine` path as TCP.

> Port note: the default TCP port is set in `ServerLauncher.DEFAULT_PORT`. Pass a
> different one as the first arg (`java -jar target/jfix.jar 9900`) if it's taken;
> the WebSocket port is always TCP + 1.

## IDE import

It's a standard Maven project — `File ▸ Open` the `pom.xml` in IntelliJ (or
import as Maven in Eclipse). Lombok is configured via `annotationProcessorPaths`,
so install the **Lombok plugin** and enable annotation processing for the IDE to
resolve the generated getters/setters.

## Layout

- `com.jfix.protocol` — wire constants, tags, MsgTypes
- `com.jfix.core` — annotations, codec, registry, framing, message base
- `com.jfix.message` — the FIX message types (session + order management)
- `com.jfix.server` — NIO + WebSocket acceptors, session, engine, handlers
- `com.jfix.brokerage` — gateway seam + simulated and REST implementations
- `com.jfix.client` — demo TCP + WebSocket initiators
- `com.jfix.util` — worker-thread utilities
