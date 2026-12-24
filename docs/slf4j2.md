# SLF4J 2 backend

`log4cats-slf4j2` requires an SLF4J 2 provider, such as Logback.

```scala
libraryDependencies += "org.typelevel" %% "log4cats-slf4j2" % "@VERSION@"
```

The existing `log4cats-slf4j` module keeps its SLF4J 1 dependency and API.

## Logging

```scala mdoc:silent
import cats.effect.IO
import org.typelevel.log4cats._
import org.typelevel.log4cats.slf4j2.Slf4j

val factory = Slf4j.factory[IO]

val checkout = factory.fromName("checkout").flatMap { logger =>
  logger.log(
    Level.Info,
    LogOptions.empty.withMdc(Mdc("request.id" -> "r1")),
    writer => {
      writer.message("Checkout completed")
      writer.field("order.id", "o1")
      writer.field("duration.ms", 12L)
    }
  )
}
```

Disabled calls skip the callback. Fields are encoded after it returns, and
overwritten values are not encoded. See the [kernel guide](kernel.md) for callback
and writer usage.

Messages go to SLF4J as strings and fields become key-value pairs. Field values use
boxed scalars, `java.math.BigDecimal`, Java maps, and Java lists. Bytes use a map
with a `$bytes` key containing Base64 text. The provider's layout controls rendering.
Callback, encoding, and provider failures fail the logging effect.

## Configuration

```scala mdoc:silent
import cats.effect.Sync

val config = Slf4j.Config.default.withSyncType(Sync.Type.Blocking)
val blockingFactory = Slf4j.factory[IO](config)
```

| Setting | Default | Alternative |
| --- | --- | --- |
| `withEnablement` | `Slf4j.Enablement.MdcAware` checks with per-call MDC installed | `Slf4j.Enablement.Native` checks with existing thread MDC |
| `withMdcPolicy` | `Slf4j.MdcPolicy.Isolate` uses only per-call MDC | `Slf4j.MdcPolicy.Overlay` keeps thread entries, with per-call values winning |
| `withSyncType` | `Sync.Type.Delay` | `Sync.Type.Blocking` for blocking providers or appenders |

With `Native`, per-call MDC is installed only after acceptance. Thread MDC is
restored after each call, including failures. Blocking execution does not carry
the caller's thread MDC to its worker. Supply per-call context in `LogOptions.mdc`.

Use `withNative` to supply an `org.slf4j.ILoggerFactory`. The application manages
its lifecycle.

## Markers

```scala mdoc:silent
import org.slf4j.MarkerFactory

val auditOptions = LogOptions.empty.withAttachment(
  Slf4j.MarkerKey,
  MarkerFactory.getDetachedMarker("AUDIT")
)
```

The marker participates in acceptance and is attached to the emitted event.

## Existing LoggerFactory code

```scala mdoc:silent
val legacyFactory: LoggerFactory[IO] = factory.legacy

val legacyCall = legacyFactory.fromName("checkout").flatMap { logger =>
  logger.addContext(Map("service.name" -> "checkout"))
    .info(Map("request.id" -> "r1"))("Checkout completed")
}
```

The legacy view returns `SelfAwareStructuredLogger`. Context maps use MDC, with
per-call entries overriding `addContext`. Its acceptance checks always use this
MDC, including when the kernel is configured with `Native`.
