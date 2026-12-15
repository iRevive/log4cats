/*
 * Copyright 2018 Typelevel
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package consumer

import cats.effect.{IO, Resource, Sync, SyncIO}
import ch.qos.logback.classic.{Level => NativeLevel, LoggerContext}
import ch.qos.logback.classic.spi.{ILoggingEvent, ThrowableProxy}
import ch.qos.logback.classic.turbo.TurboFilter
import ch.qos.logback.core.read.ListAppender
import ch.qos.logback.core.spi.FilterReply
import munit.CatsEffectSuite
import org.slf4j.{ILoggerFactory, MDC, Marker, MarkerFactory}
import org.typelevel.log4cats.{Field, Fields, Level, LogOptions, Mdc}
import org.typelevel.log4cats.encoding.{Encoder, ValueEncoding}
import org.typelevel.log4cats.slf4j2.Slf4j

final class Slf4jSuite extends CatsEffectSuite {
  private def recording: Resource[IO, (LoggerContext, ListAppender[ILoggingEvent])] =
    Resource.make(IO {
      val context = new LoggerContext()
      context.setMDCAdapter(MDC.getMDCAdapter)
      val appender = new ListAppender[ILoggingEvent]() {
        override protected def append(event: ILoggingEvent): Unit = {
          event.prepareForDeferredProcessing()
          super.append(event)
        }
      }
      appender.setContext(context)
      appender.start()
      val root = context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)
      root.setLevel(NativeLevel.TRACE)
      root.addAppender(appender)
      context.start()
      (context, appender)
    }) { case (context, _) => IO(context.stop()) }

  private def config(native: ILoggerFactory): Slf4j.Config = Slf4j.Config.default.withNative(native)

  private def events(appender: ListAppender[ILoggingEvent]): Vector[ILoggingEvent] =
    Vector.tabulate(appender.list.size())(appender.list.get)

  private def fields(event: ILoggingEvent): Map[String, AnyRef] =
    Option(event.getKeyValuePairs).fold(Map.empty[String, AnyRef]) { values =>
      Vector.tabulate(values.size())(values.get).map(pair => pair.key -> pair.value).toMap
    }

  private def withThreadMdc[A](use: => A): A = {
    val previous = MDC.getCopyOfContextMap
    try {
      MDC.clear()
      MDC.put("thread", "kept")
      MDC.put("same", "thread")
      use
    } finally
      if (previous == null) MDC.clear() else MDC.setContextMap(previous)
  }

  private final class AcceptanceFilter(accept: Marker => Boolean) extends TurboFilter {
    override def decide(
        marker: Marker,
        logger: ch.qos.logback.classic.Logger,
        level: NativeLevel,
        format: String,
        params: Array[AnyRef],
        error: Throwable
    ): FilterReply = if (accept(marker)) FilterReply.ACCEPT else FilterReply.DENY
  }

  test("both factory views defer effectful lookup and retain native handles") {
    recording.use { case (context, appender) =>
      var lookups = 0
      val native = new ILoggerFactory {
        override def getLogger(name: String): org.slf4j.Logger = {
          lookups += 1
          context.getLogger(name)
        }
      }
      val factory = Slf4j.factory[IO](config(native))
      val lookup = factory.fromName("kernel")
      val legacyLookup = factory.legacy.fromName("legacy")
      assertEquals(lookups, 0)
      for {
        logger <- lookup
        legacy <- legacyLookup
        _ <- logger.info("first")
        _ <- logger.info("second")
        _ <- legacy.info("third")
      } yield {
        assertEquals(lookups, 2)
        assertEquals(events(appender).map(_.getLoggerName), Vector("kernel", "kernel", "legacy"))
        assertEquals(events(appender).map(_.getMessage), Vector("first", "second", "third"))
      }
    }
  }

  test("disabled calls skip construction and accepted executions rerun the callback") {
    recording.use { case (context, appender) =>
      context.getLogger("restricted").setLevel(NativeLevel.INFO)
      val logger = Slf4j.factory[IO](config(context)).getLoggerFromName("restricted")
      var calls = 0
      val rejected = logger.log(
        Level.Debug,
        LogOptions.empty,
        _ => throw new AssertionError("rejected callback ran")
      )
      val accepted = logger.log(
        Level.Info,
        LogOptions.empty,
        writer => {
          calls += 1
          writer.message(s"message $calls")
        }
      )
      assertEquals(calls, 0)
      for {
        _ <- rejected
        _ <- accepted
        _ <- accepted
      } yield {
        assertEquals(calls, 2)
        assertEquals(events(appender).map(_.getMessage), Vector("message 1", "message 2"))
      }
    }
  }

  test(
    "native output preserves nested types, decimal precision, binary data, and throwable identity"
  ) {
    recording.use { case (context, appender) =>
      case class Item(id: Long)
      implicit val encoder: Encoder[Item] = new Encoder[Item] {
        override def encode[V](value: Item)(target: ValueEncoding[V]): V = {
          val tags = target.array()
          tags.add(target.text("checkout"))
          tags.add(target.empty)
          val obj = target.obj()
          obj.put("id", target.int64(value.id))
          obj.put("tags", tags.result())
          obj.result()
        }
      }
      val amount = BigDecimal("12345678901234567890.123456789012345678900")
      val cause = new RuntimeException("failed")
      val logger = Slf4j.factory[IO](config(context)).getLoggerFromName("native")
      logger
        .log(
          Level.Warn,
          LogOptions.empty,
          writer => {
            writer.field("amount", amount)
            writer.field("success", false)
            writer.field("ratio", 0.5)
            writer.field("bytes", Array[Byte](0, -1))
            writer.field("item", Item(Long.MaxValue))
            writer.cause(cause)
          }
        )
        .map { _ =>
          val event = appender.list.get(0)
          val encoded = fields(event)
          assertEquals(event.getLevel, NativeLevel.WARN)
          assertEquals(event.getFormattedMessage, "")
          assertEquals(encoded("amount"), amount.bigDecimal)
          assertEquals(encoded("success"), java.lang.Boolean.FALSE)
          assertEquals(encoded("ratio"), java.lang.Double.valueOf(0.5))
          assertEquals(encoded("bytes"), java.util.Collections.singletonMap("$bytes", "AP8="))
          val item = encoded("item").asInstanceOf[java.util.Map[String, AnyRef]]
          assertEquals(item.get("id"), java.lang.Long.valueOf(Long.MaxValue))
          val tags = item.get("tags").asInstanceOf[java.util.List[AnyRef]]
          assertEquals(tags.size(), 2)
          assertEquals(tags.get(0), "checkout")
          assertEquals(tags.get(1), null)
          assert(event.getThrowableProxy.asInstanceOf[ThrowableProxy].getThrowable eq cause)
        }
    }
  }

  test("repeated writes keep the last values and encode fields after the callback") {
    recording.use { case (context, appender) =>
      val value = new StringBuilder("first")
      var encodings = 0
      implicit val encoder: Encoder[StringBuilder] = new Encoder[StringBuilder] {
        override def encode[V](value: StringBuilder)(target: ValueEncoding[V]): V = {
          encodings += 1
          target.text(value.toString)
        }
      }
      val firstCause = new RuntimeException("first")
      val lastCause = new RuntimeException("last")
      val logger = Slf4j.factory[IO](config(context)).getLoggerFromName("repeated")
      logger
        .log(
          Level.Info,
          LogOptions.empty,
          writer => {
            writer.message("first")
            writer.cause(firstCause)
            writer.field("same", value)
            writer.fields(
              Fields(
                Field("same", 2),
                Field("retained", value)
              )
            )
            writer.field("same", 3)
            writer.message("last")
            writer.cause(lastCause)
            value.append(" second")
          }
        )
        .map { _ =>
          val event = appender.list.get(0)
          assertEquals(event.getMessage, "last")
          assert(event.getThrowableProxy.asInstanceOf[ThrowableProxy].getThrowable eq lastCause)
          assertEquals(
            fields(event),
            Map("same" -> java.lang.Long.valueOf(3), "retained" -> "first second")
          )
          assertEquals(event.getKeyValuePairs.size(), 2)
          assertEquals(encodings, 1)
        }
    }
  }

  test("marker-aware acceptance retains calls rejected by marker-free checks") {
    recording.use { case (context, appender) =>
      val marker = MarkerFactory.getDetachedMarker("AUDIT")
      context.addTurboFilter(new AcceptanceFilter(_ eq marker))
      val logger = Slf4j.factory[IO](config(context)).getLoggerFromName("marked")
      val options = LogOptions.empty.withAttachment(Slf4j.MarkerKey, marker)
      for {
        _ <- logger.log(
          Level.Debug,
          LogOptions.empty,
          _ => throw new AssertionError("unmarked callback ran")
        )
        _ <- logger.log(Level.Debug, options, _.message("audit"))
      } yield {
        assertEquals(appender.list.size(), 1)
        val event = appender.list.get(0)
        assertEquals(event.getLevel, NativeLevel.DEBUG)
        assertEquals(event.getMessage, "audit")
        assert(event.getMarkerList.get(0) eq marker)
      }
    }
  }

  test("MDC-aware acceptance uses per-call MDC and isolation restores thread context") {
    recording.use { case (context, appender) =>
      IO {
        context.addTurboFilter(new AcceptanceFilter(_ => MDC.get("allow") == "true"))
        val logger = Slf4j.factory[SyncIO](config(context)).getLoggerFromName("mdc")
        withThreadMdc {
          val options = LogOptions.empty.withMdc(Mdc("allow" -> "true", "same" -> "call"))
          logger.log(Level.Debug, options, _.message("accepted")).unsafeRunSync()
          logger
            .log(
              Level.Debug,
              LogOptions.empty,
              _ => throw new AssertionError("rejected callback ran")
            )
            .unsafeRunSync()
          val mdc = appender.list.get(0).getMDCPropertyMap
          assertEquals(appender.list.size(), 1)
          assertEquals(mdc.get("allow"), "true")
          assertEquals(mdc.get("same"), "call")
          assert(!mdc.containsKey("thread"))
          assertEquals(MDC.get("thread"), "kept")
          assertEquals(MDC.get("same"), "thread")
          assertEquals(MDC.get("allow"), null)
        }
      }
    }
  }

  test("overlay retains thread entries and per-call values win") {
    recording.use { case (context, appender) =>
      IO {
        val logger = Slf4j
          .factory[SyncIO](config(context).withMdcPolicy(Slf4j.MdcPolicy.Overlay))
          .getLoggerFromName("overlay")
        withThreadMdc {
          logger
            .log(Level.Info, LogOptions.empty.withMdc(Mdc("same" -> "call")), _.message("overlay"))
            .unsafeRunSync()
          val mdc = appender.list.get(0).getMDCPropertyMap
          assertEquals(mdc.get("thread"), "kept")
          assertEquals(mdc.get("same"), "call")
          assertEquals(MDC.get("same"), "thread")
        }
      }
    }
  }

  test("native acceptance ignores per-call MDC while legacy acceptance retains it") {
    recording.use { case (context, appender) =>
      IO {
        context.addTurboFilter(new AcceptanceFilter(_ => MDC.get("allow") == "true"))
        val factory = Slf4j.factory[SyncIO](config(context).withEnablement(Slf4j.Enablement.Native))
        withThreadMdc {
          val logger = factory.getLoggerFromName("native-check")
          val options = LogOptions.empty.withMdc(Mdc("allow" -> "true"))
          logger
            .log(Level.Debug, options, _ => throw new AssertionError("native rejection ignored"))
            .unsafeRunSync()
          val legacy =
            factory.legacy.getLoggerFromName("legacy-check").addContext(Map("allow" -> "true"))
          assert(legacy.isDebugEnabled.unsafeRunSync())
          legacy.debug("legacy accepted").unsafeRunSync()
          MDC.put("allow", "true")
          logger.log(Level.Debug, options, _.message("native accepted")).unsafeRunSync()
          assertEquals(
            events(appender).map(_.getMessage),
            Vector("legacy accepted", "native accepted")
          )
          assertEquals(MDC.get("allow"), "true")
        }
      }
    }
  }

  test("callback and encoder failures do not emit partial events and restore MDC") {
    recording.use { case (context, appender) =>
      IO {
        val logger = Slf4j.factory[SyncIO](config(context)).getLoggerFromName("failures")
        val failure = new IllegalStateException("failed")
        val options = LogOptions.empty.withMdc(Mdc("same" -> "call"))
        var encodings = 0
        implicit val encoder: Encoder[Unit] = new Encoder[Unit] {
          override def encode[V](value: Unit)(target: ValueEncoding[V]): V = {
            encodings += 1
            throw failure
          }
        }
        withThreadMdc {
          val callback = logger
            .log(
              Level.Info,
              options,
              writer => {
                writer.message("partial")
                writer.field("failed", ())
                throw failure
              }
            )
            .attempt
            .unsafeRunSync()
          assert(callback.swap.toOption.exists(_ eq failure))
          assertEquals(encodings, 0)
          assertEquals(appender.list.size(), 0)
          assertEquals(MDC.get("same"), "thread")
          val encoding =
            logger.log(Level.Info, options, _.field("failed", ())).attempt.unsafeRunSync()
          assert(encoding.swap.toOption.exists(_ eq failure))
          assertEquals(encodings, 1)
          assertEquals(appender.list.size(), 0)
          assertEquals(MDC.get("same"), "thread")
        }
      }
    }
  }

  test("acceptance failures restore an initially empty MDC") {
    recording.use { case (context, _) =>
      IO {
        val failure = new IllegalStateException("filter failed")
        context.addTurboFilter(new AcceptanceFilter(_ => throw failure))
        val logger = Slf4j.factory[SyncIO](config(context)).getLoggerFromName("filter-failure")
        withThreadMdc {
          MDC.clear()
          val result = logger
            .log(Level.Info, LogOptions.empty.withMdc(Mdc("call" -> "value")), _.message("unused"))
            .attempt
            .unsafeRunSync()
          assert(result.swap.toOption.exists(_ eq failure))
          assertEquals(MDC.getCopyOfContextMap, null)
        }
      }
    }
  }

  test("legacy loggers forward severities, context precedence, causes, and lazy messages") {
    recording.use { case (context, appender) =>
      val logger = Slf4j
        .factory[IO](config(context))
        .legacy
        .getLoggerFromName("legacy")
        .addContext(Map("service" -> "checkout", "same" -> "default"))
      val cause = new RuntimeException("failed")
      var evaluations = 0
      val effect = logger.trace { evaluations += 1; "trace" }
      assertEquals(evaluations, 0)
      for {
        _ <- effect
        _ <- logger.debug(cause)("debug")
        _ <- logger.info(Map("same" -> "call"))("info")
        _ <- logger.warn(Map("same" -> "call"), cause)("warn")
        _ <- logger.error("error")
        _ <- logger.info(null: Throwable)("without cause")
      } yield {
        assertEquals(evaluations, 1)
        assertEquals(
          events(appender).map(_.getLevel),
          Vector(
            NativeLevel.TRACE,
            NativeLevel.DEBUG,
            NativeLevel.INFO,
            NativeLevel.WARN,
            NativeLevel.ERROR,
            NativeLevel.INFO
          )
        )
        assertEquals(appender.list.get(2).getMDCPropertyMap.get("same"), "call")
        assertEquals(appender.list.get(2).getMDCPropertyMap.get("service"), "checkout")
        assert(
          appender.list.get(3).getThrowableProxy.asInstanceOf[ThrowableProxy].getThrowable eq cause
        )
        assertEquals(appender.list.get(5).getThrowableProxy, null)
      }
    }
  }

  test("blocking config runs lookup, enablement, and emission as blocking work") {
    recording.use { case (context, appender) =>
      var lookupThread = ""
      var checkThread = ""
      var callbackThread = ""
      val native = new ILoggerFactory {
        override def getLogger(name: String): org.slf4j.Logger = {
          lookupThread = Thread.currentThread().getName
          context.getLogger(name)
        }
      }
      context.addTurboFilter(new AcceptanceFilter(_ => {
        checkThread = Thread.currentThread().getName
        true
      }))
      val factory = Slf4j.factory[IO](config(native).withSyncType(Sync.Type.Blocking))
      for {
        logger <- factory.fromName("blocking")
        _ <- logger.log(
          Level.Info,
          LogOptions.empty,
          writer => {
            callbackThread = Thread.currentThread().getName
            writer.message("blocking")
          }
        )
        legacy <- factory.legacy.fromName("legacy-blocking")
        enabled <- legacy.isInfoEnabled
      } yield {
        assert(enabled)
        assert(lookupThread.contains("blocker"), lookupThread)
        assert(checkThread.contains("blocker"), checkThread)
        assert(callbackThread.contains("blocker"), callbackThread)
        assertEquals(appender.list.get(0).getThreadName, callbackThread)
      }
    }
  }
}
