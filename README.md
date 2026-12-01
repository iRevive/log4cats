# log4cats [![Build Status](https://github.com/typelevel/log4cats/workflows/Continuous%20Integration/badge.svg?branch=main)](https://github.com/typelevel/log4cats/actions?query=branch%3Amain+workflow%3A%22Continuous+Integration%22) [![Maven Central](https://maven-badges.herokuapp.com/maven-central/org.typelevel/log4cats-core_2.12/badge.svg)](https://maven-badges.herokuapp.com/maven-central/org.typelevel/log4cats-core_2.12)

## Project Goals

log4cats attempts to make referentially transparent logging a reality. These F algebras allow you to write
code for logging knowing you won't be doing side-effects as it offers no way to do so. We provide our own slf4j layer,
or you can use any of the supported backends, or create your own.

## Quick Start

To use log4cats in an existing SBT project with Scala 2.12 or a later version, add the following dependency to your
`build.sbt`:

```scala
libraryDependencies ++= Seq(
  "org.typelevel" %% "log4cats-core"    % "<version>",  // Only if you want to Support Any Backend
  "org.typelevel" %% "log4cats-slf4j"   % "<version>",  // Direct Slf4j Support - Recommended
)
```

## Why log4cats?

Well, to answer that, let's take a look at how you might combine cats-effect with vanilla logging...

```scala
object MyVanillaLoggingThing {
  val logger: Logger = Logger(LoggerFactory.getLogger(getClass.getName))
  
  def doSomething(): IO[Unit] =
    IO(logger.info("Doing something!")) *> IO.println("Hello, World!")

}
```

But what if you don't want to wrap your logger in an `IO` like this?  
Good news, you don't have to!  Enter log4cats!  Read on!

## Examples

```scala
import org.typelevel.log4cats.Logger
import org.typelevel.log4cats.slf4j.Slf4jLogger
import cats.effect.Sync
import cats.syntax.all.*

object MyThing {
  // Impure But What 90% of Folks I know do with log4s
  implicit def unsafeLogger[F[_]: Sync] = Slf4jLogger.getLogger[F]

  // Arbitrary Local Function Declaration
  def doSomething[F[_]: Sync]: F[Unit] =
    Logger[F].info("Logging Start Something") *>
            Sync[F].delay(println("I could be doing anything"))
                    .attempt.flatMap {
                      case Left(e) => Logger[F].error(e)("Something Went Wrong")
                      case Right(_) => Sync[F].pure(())
                    }

  def safelyDoThings[F[_]: Sync]: F[Unit] = for {
    logger <- Slf4jLogger.create[F]
    _ <- logger.info("Logging at start of safelyDoThings")
    something <- Sync[F].delay(println("I could do anything"))
            .onError { case e => logger.error(e)("Something Went Wrong in safelyDoThings") }
    _ <- logger.info("Logging at end of safelyDoThings")
  } yield something

  def passForEasierUse[F[_]: Sync : Logger] = for {
    _ <- Logger[F].info("Logging at start of passForEasierUse")
    something <- Sync[F].delay(println("I could do anything"))
            .onError { case e => Logger[F].error(e)("Something Went Wrong in passForEasierUse") }
    _ <- Logger[F].info("Logging at end of passForEasierUse")
  } yield something
}
```

## Wait...why log4cats again?
If you compare the vanilla logger + cats-effect example with the log4cats examples above,
you might be asking yourself "why do I have to do any of this?" 
or "why can't I just add a log statement like normal?"  

Well there are several reasons.  Logging is often times an overlooked side-effect, 
which under the hood can range from writing to a mutable queue, writing to disk, 
outputting to the console, or sometimes even doing network I/O! 
To correctly deal with these kinds of side-effects we have to ensure they are properly wrapped in `IO`,
see the [cats-effect docs](https://typelevel.org/cats-effect/docs/concepts#side-effects) for more details.

Basically, we are using cats-effect.  We like things like "referential transparency" 
and "programs-as-values".  Wrapping our log statement in an `IO` helps with that.

### Laconic syntax

It's possible to use interpolated syntax for logging.
Currently, supported ops are: `trace`, `debug`, `info`, `warn`, `error`.
You can use it for your custom `Logger` as well as for Slf4j `Logger`.

```scala
import cats.Applicative
import cats.effect.Sync
import org.typelevel.log4cats.Logger
import org.typelevel.log4cats.syntax.*

def successComputation[F[_]: Applicative]: F[Int] = Applicative[F].pure(1)
def errorComputation[F[_]: Sync]: F[Unit] = Sync[F].raiseError[Unit](new Throwable("Sorry!"))

def log[F[_]: Sync : Logger] =
  for {
    result1 <- successComputation[F]
    _ <- info"First result is $result1"
    _ <- errorComputation[F].onError(_ => error"We got an error!")
  } yield ()
```

## Logging using capabilities

You can work with logging using capabilities. It's implemented via the `LoggerFactory` trait.
You instantiate it once (dependent on the specific logging backend you use)
and pass this around in your application.

This brings several advantages:

* it's no more needed to pass the very powerful `F[_]: Sync` constraint everywhere 
  that can do almost anything when you only need logging.
* you have control of loggers creation, and you can even add in whatever custom
  functionality you need for your applications here. E.g. create loggers that also push logs
  to some external providers by giving a custom implementation of this trait.

If you are unsure how to create a new `LoggerFactory[F]` instance, then you can look at the `log4cats-slf4j`,
or `log4cats-noop` modules for concrete implementations.

The quickest fix might be to import needed implicits:

```scala
// assumes dependency on log4cats-slf4j module

import org.typelevel.log4cats.*
import org.typelevel.log4cats.slf4j.*

val logger: SelfAwareStructuredLogger[IO] = LoggerFactory[IO].getLogger

// or
def anyFSyncLogger[F[_]: Sync]: SelfAwareStructuredLogger[F] = Slf4jFactory[F].getLogger
```

Alternatively, a mutually exclusive solution is to explicitly create your
`LoggerFactory[F]` instance and pass them around implicitly:

```scala
import cats.effect.IO
import cats.Monad
import cats.syntax.all.*
import org.typelevel.log4cats.*
import org.typelevel.log4cats.slf4j.Slf4jFactory

// create our LoggerFactory
implicit val logging: LoggerFactory[IO] = Slf4jFactory[IO]

// we summon LoggerFactory instance, and create logger
val logger: SelfAwareStructuredLogger[IO] = LoggerFactory[IO].getLogger
logger.info("logging in IO!"): IO[Unit]

// basic example of a service using LoggerFactory
class LoggerUsingService[F[_]: LoggerFactory : Monad] {
  val logger = LoggerFactory[F].getLogger

  def use(args: String): F[Unit] =
    for {
      _ <- logger.info("yay! effect polymorphic code")
      _ <- logger.debug(s"and $args")
    } yield ()
}

new LoggerUsingService[IO].use("foo")
```

## Structured logging with LoggerKernel

The `LoggerKernel` API adds a logger with one abstract operation:

```scala
def log(level: Level, options: LogOptions, write: RecordWriter => Unit): F[Unit]
```

Severity helpers delegate to this operation. Messages and event expressions run inside the writer
callback, during execution of the logging effect, and are skipped when the level is disabled.
Executing the effect again constructs a fresh record and reads ambient context again. Event names
and throwable arguments are evaluated when the effect is constructed. Writers cannot escape their
callback. This API does not promise zero allocations for disabled calls.

`LogOptions(eventName = None, attachments = Vault.empty)` carries metadata available before the
writer executes. Attachments use typed Vault keys and are retained by reference, independently of
encoded fields and MDC. `mapK` and marker syntax preserve unrelated attachments.

Domain values use `Encoder[A]`, whose `encode[V](value)(target: ValueEncoding[V]): V` operation lets
each backend choose its own representation. A logger has no backend-specific context type parameter.
SLF4J receives boxed numbers, booleans, Java maps/lists, and explicit null values; bytes are represented
as a Base64 string under a `$bytes` object key. A structured body is rendered with `toString` as the
SLF4J message. The `Value` representation in core is optional, not an intermediate encoding step.
Scala and Java BigDecimal values preserve their exact decimal representation; UUID values encode
as their standard string. Nested containers use the same encoders.

The direct SLF4J integration requires no pipeline or background runtime:

```scala
import cats.effect.IO
import org.typelevel.log4cats.{Event, Field, Fields, Mdc}
import org.typelevel.log4cats.context.{ContextSource, LogContext}
import org.typelevel.log4cats.slf4j.Slf4j

val source = ContextSource.const[IO](LogContext(
  mdc = Mdc("request.id" -> "req-42"),
  fields = Fields(Field("service", "checkout"))
))
val factory = Slf4j.factory[IO](source)

val logged: IO[Unit] = factory.fromName("checkout").flatMap { logger =>
  logger.infoEvent("checkout.completed")(
    Event.message("complete").withField("attempt", 2)
  )
}

// Pass this view to existing libraries without changing their logging requirements.
val legacy: org.typelevel.log4cats.LoggerFactory[IO] = factory.legacy
```

For request-local context, construct a `ContextSource` from the effect that reads it, for example
`ContextSource(local.get)` for an `IOLocal[LogContext]`. By default, context is read in the calling
fiber on every execution, including disabled calls. Later sources and then call-specific values win
collisions.
MDC and structured fields are independent channels, so the same name can appear in both. Named events
reserve the structured `event.name` field. `Fatal` maps to SLF4J `ERROR`.

Native enablement checks see ambient MDC; MDC written by a new event's callback is available at
emission, after the early check. In the legacy view, per-call MDC also participates in the early
check, preserving existing structured logging behavior. Native MDC is isolated and restored after
checks and emission. Callback and encoding failures fail the logging effect without emitting a
partial record. Backend errors propagate through the effect.

Configure the direct backend with `Slf4j.Config`:

```scala
val config = Slf4j.Config(
  enablement = Slf4j.Enablement.Native,
  mdcPolicy = Slf4j.MdcPolicy.Overlay
)
val configured = Slf4j.factory[IO](source, config)
```

`MdcAware` is the default acceptance policy: logical context is read and its MDC installed before
the native check. `Native` checks existing native thread state first, skipping context reads for
disabled kernel calls. It can therefore produce a different acceptance decision when provider
filters depend on MDC. The `.legacy` view always keeps MDC-aware enablement queries and per-call
checks, including when kernel calls use `Native`.

`Isolate` is the default MDC policy. `Overlay` retains existing native thread entries while logical
MDC wins collisions; call-specific MDC wins over ambient MDC at emission. Both policies restore the
previous thread map on success or failure. Overlay uses the current execution thread's MDC; carry
request context explicitly with `ContextSource` rather than relying on thread-local inheritance.

For native markers, import the SLF4J syntax:

```scala
import org.typelevel.log4cats.slf4j.syntax.*

val alert = org.slf4j.MarkerFactory.getDetachedMarker("alert")
val marked = configured.getLoggerFromName("checkout").withMarker(alert)
val alertLog: IO[Unit] = marked.error("payment failed")
```

Markers participate in early native acceptance and are attached at emission. A direct
`LogOptions(attachments = Slf4j.marker(marker))` overrides a wrapper's marker. Marker construction
is strict; messages remain deferred. Unknown attachment keys are ignored by this backend.

Existing logger and factory signatures remain unchanged. `LoggerKernel` and `LoggerKernelFactory`
are separate types in `org.typelevel.log4cats`, with explicit bridges:

* Import `org.typelevel.log4cats.syntax.kernel.*` to use `kernel.toLogger`, which supplies an existing
  `Logger[F]` API and preserves deferred messages and causes. The adapter is opt-in syntax, not a
  member of the kernel.
* `Slf4j.factory(...).legacy` supplies the full existing `LoggerFactory[F]`, including structured
  context and real enablement queries. It preserves ambient structured fields as native SLF4J fields.
* `LoggerKernel.fromLogger(existingLogger)(render)` and
  `LoggerKernelFactory.fromLoggerFactory(existingFactory)(render)` reuse an existing
  `SelfAwareStructuredLogger` or factory. `render: (Body, Fields, Option[String]) => String` explicitly
  chooses how a structured body, typed fields and event name become a legacy message. Causes and
  MDC remain separate. These adapters require `Sync[F]`, defer record construction, and skip the
  writer if the old logger reports the level disabled. Their early check cannot see writer-supplied
  MDC; use the direct SLF4J legacy view for existing calls whose MDC controls enablement. These
  generic legacy-destination adapters ignore attachments, including SLF4J markers, because the
  existing contract has no way to carry them. Use the direct backend for marker-aware logging.

There are no implicit conversions between logger APIs, invented enablement answers, or implicit
conversions of typed fields into MDC strings. Encoding lives in `org.typelevel.log4cats.encoding`, ambient context
in `org.typelevel.log4cats.context`, and direct logging in `org.typelevel.log4cats.slf4j`.

`log4cats-slf4j` now depends on SLF4J 2. Applications must use a compatible 2.x provider (for example,
modern Logback or `log4j-slf4j2-impl`); SLF4J 1.7 bindings will not be loaded. The published logging
APIs remain binary compatible, but running with a forced SLF4J 1.7 API is no longer supported.

## Using log4cats in tests

See [here](testing/README.md) for details

## CVE-2021-44228 ("log4shell")

log4cats is not directly susceptible to CVS-2021-44228.  The
log4cats-slf4j implementation delegates all logging operations to
[slf4j][slf4j].  if you use log4cats-slf4j, your configured slf4j
provider may put you at risk.  See [slf4j's comments on
CVE-2021-44228][slf4j-log4shell] for more.

[slf4j]: https://www.slf4j.org/
[slf4j-log4shell]: https://www.slf4j.org/log4shell.html
