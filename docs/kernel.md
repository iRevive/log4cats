# Logger kernel

`LoggerKernel[F]` supports structured logging. A backend connects it to a logging
system such as SLF4J. The backend checks whether to accept a call, encodes the
payload, and sends it to that system.

## Logging

Put event data in typed fields and string context needed by MDC filters or
layouts in `LogOptions.mdc`.

```scala mdoc:silent
import org.typelevel.log4cats._

def checkoutCompleted[F[_]](
    logger: LoggerKernel[F],
    orderId: String,
    durationMs: Long
): F[Unit] =
  logger.log(
    Level.Info,
    LogOptions.empty.withMdc(Mdc("order.id" -> orderId)),
    writer => {
      writer.message("Checkout completed")
      writer.field("duration.ms", durationMs)
    }
  )
```

Messages are strings. Structured field values use an [`Encoder`](encoding.md)
and are retained by reference until encoded. Attach an exception with
`writer.cause(error)` to preserve the original throwable.

`withMdc` merges context. Supplied values win on duplicate keys. Attachments carry
backend-specific metadata and are not encoded as fields.

## Evaluation

For deferred effects such as `IO`, constructing the logging effect does not run
the callback. Early rejection skips it. Put expensive computations inside the
callback to avoid running them for rejected calls. `LogOptions` is evaluated
before the call. Compute effectful values in `F` before calling `log`.

Each accepted execution invokes the callback once per destination. Later
filtering or delivery failures may still prevent output. Encoders may run more
than once. Callback and encoding failures fail the logging effect.

Use the writer only during the callback. Do not retain it or use it concurrently.
The last message and cause win. Duplicate field names use the last value, including
bulk writes through `writer.fields`.

## Middleware

Wrap `log` to enrich calls. Add default fields before invoking the caller's
callback so individual calls can override them. Forward options unchanged to
preserve MDC and backend attachments.

```scala mdoc:silent
def withService[F[_]](
    underlying: LoggerKernel[F],
    service: String
): LoggerKernel[F] =
  (level: Level, options: LogOptions, write: RecordWriter => Unit) =>
    underlying.log(level, options, writer => {
      writer.field("service.name", service)
      write(writer)
    })
```

## Existing Logger consumers

Pass a kernel directly to code that accepts `Logger[F]`. `mapK` preserves the
kernel type when changing effects. `withModifiedString` returns a `Logger` view
that modifies string messages.

Consumers requiring `SelfAwareStructuredLogger` or `LoggerFactory` need backend
support for enablement queries and legacy structured calls. `LoggerKernelFactory`
provides kernel loggers and does not satisfy those requirements.
