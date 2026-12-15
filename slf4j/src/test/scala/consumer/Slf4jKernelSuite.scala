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

import cats.effect.{IO, IOLocal, Ref, Resource, SyncIO}
import cats.syntax.all._
import ch.qos.logback.classic.{Level => NativeLevel, LoggerContext}
import ch.qos.logback.classic.spi.{ILoggingEvent, ThrowableProxy}
import ch.qos.logback.core.read.ListAppender
import munit.CatsEffectSuite
import org.slf4j.{ILoggerFactory, MDC, Marker}
import org.typelevel.log4cats.{Event, Field, Fields, Level, LogOptions, Mdc, RecordWriter}
import org.typelevel.log4cats.context.{ContextSource, LogContext}
import org.typelevel.log4cats.encoding.{Encoder, ValueEncoding}
import org.typelevel.log4cats.slf4j.Slf4j
import org.typelevel.log4cats.syntax.kernel._

final class Slf4jKernelSuite extends CatsEffectSuite {
  private def recording: Resource[IO, (LoggerContext, ListAppender[ILoggingEvent])] =
    Resource.make(IO {
      // Resolve at emission: another suite can be initializing the global provider while this
      // fixture is acquired, in which case SLF4J temporarily returns a substitute MDC adapter.
      val context = new LoggerContext() {
        override def getMDCAdapter: org.slf4j.spi.MDCAdapter = MDC.getMDCAdapter
      }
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

  private def events(appender: ListAppender[ILoggingEvent]): Vector[ILoggingEvent] =
    Vector.tabulate(appender.list.size())(appender.list.get)

  private def fields(event: ILoggingEvent): Map[String, AnyRef] = {
    val result = Map.newBuilder[String, AnyRef]
    Option(event.getKeyValuePairs).foreach { values =>
      val iterator = values.iterator()
      while (iterator.hasNext) {
        val pair = iterator.next()
        result += ((pair.key, pair.value))
      }
    }
    result.result()
  }

  private def nativeValues[A](values: java.util.List[A]): Vector[A] =
    Vector.tabulate(values.size())(values.get)

  private def mdcValues(values: java.util.Map[String, String]): Map[String, String] = {
    val result = Map.newBuilder[String, String]
    val iterator = values.entrySet().iterator()
    while (iterator.hasNext) {
      val entry = iterator.next()
      result += ((entry.getKey, entry.getValue))
    }
    result.result()
  }

  test("both factory views suspend effectful lookup and retain native handles") {
    recording.use { case (context, appender) =>
      var lookups = 0
      val native = new ILoggerFactory {
        def getLogger(name: String): org.slf4j.Logger = {
          lookups += 1
          context.getLogger(name)
        }
      }
      val factory = Slf4j.factory[IO](ContextSource.empty[IO], native)
      val fresh = factory.fromName("new")
      val old = factory.legacy.fromName("old")
      assertEquals(lookups, 0)
      for {
        logger <- fresh
        legacy <- old
        _ <- logger.info("first") *> logger.info("second")
        _ <- legacy.info("third")
        _ <- IO(assertEquals(lookups, 2))
        direct <- IO(factory.getLoggerFromClass(classOf[String]))
        _ <- direct.info("direct")
        invalid <- factory.fromName(null).attempt
      } yield {
        assert(invalid.isLeft)
        assertEquals(lookups, 4)
        assertEquals(
          events(appender).map(_.getMessage),
          Vector("first", "second", "third", "direct")
        )
        assertEquals(appender.list.get(3).getLoggerName, classOf[String].getName)
        assert(context.isStarted)
      }
    }
  }

  test("legacy factory retains SLF4J empty-name lookup") {
    recording.use { case (context, appender) =>
      val factory = Slf4j.factory[IO](ContextSource.empty[IO], context)
      factory.legacy.fromName("").flatMap(_.info("empty name")).map { _ =>
        assertEquals(appender.list.get(0).getLoggerName, "")
      }
    }
  }

  test("typed nested fields, event names, literal messages and original causes reach SLF4J") {
    recording.use { case (context, appender) =>
      val cause = new RuntimeException("original")
      val logger = Slf4j.factory[IO](ContextSource.empty[IO], context).getLoggerFromName("typed")
      for {
        _ <- logger.infoEvent("checkout.completed") {
          Event
            .message("literal {}")
            .withField("attempt", 2)
            .withField("nested", Map("items" -> List(1, 2)))
            .withField("event.name", "shadowed")
            .withCause(cause)
        }
        _ <- logger.error("error")
      } yield {
        val event = appender.list.get(0)
        assertEquals(event.getFormattedMessage, "literal {}")
        assertEquals(fields(event)("attempt"), java.lang.Long.valueOf(2))
        assertEquals(fields(event)("event.name"), "checkout.completed")
        val nested = fields(event)("nested").asInstanceOf[java.util.Map[String, AnyRef]]
        assertEquals(
          Vector.tabulate(2)(nested.get("items").asInstanceOf[java.util.List[java.lang.Long]].get),
          Vector(java.lang.Long.valueOf(1), java.lang.Long.valueOf(2))
        )
        assert(event.getThrowableProxy.asInstanceOf[ThrowableProxy].getThrowable eq cause)
        assertEquals(appender.list.get(1).getLevel, NativeLevel.ERROR)
      }
    }
  }

  test("disabled calls skip the writer and encoding; replay reads configuration again") {
    recording.use { case (context, appender) =>
      val native = context.getLogger("lazy")
      native.setLevel(NativeLevel.ERROR)
      var builds = 0
      var encodes = 0
      val encoder = new Encoder[Int] {
        def encode[V](value: Int)(out: ValueEncoding[V]): V = {
          encodes += 1
          out.int64(value.toLong)
        }
      }
      val logger = Slf4j.factory[IO](ContextSource.empty[IO], context).getLoggerFromName("lazy")
      val effect = logger.log(
        Level.Info,
        LogOptions(),
        writer => {
          builds += 1
          writer.body("message")
          writer.field("count", builds)(encoder)
        }
      )
      assertEquals(builds, 0)
      for {
        _ <- effect
        _ <- IO(assertEquals(builds, 0))
        _ <- IO(native.setLevel(NativeLevel.INFO))
        _ <- effect *> effect
      } yield {
        assertEquals(builds, 2)
        assertEquals(encodes, 2)
        assertEquals(appender.list.size(), 2)
        assertEquals(fields(appender.list.get(1))("count"), java.lang.Long.valueOf(2))
      }
    }
  }

  test("context is read per execution in the calling fiber and channels merge independently") {
    recording.use { case (context, appender) =>
      for {
        local <- IOLocal("parent")
        reads <- Ref.of[IO, Int](0)
        source = ContextSource(
          reads.update(_ + 1) *> local.get.map(id =>
            LogContext(
              Mdc("request.id" -> id),
              Fields(Field("request.id", 1), Field("service", "checkout"))
            )
          )
        )
        factory = Slf4j.factory[IO](source, context)
        logger <- factory.fromName("context")
        effect = logger.infoEvent(Event.message("complete").withField("request.id", 2))
        before <- reads.get
        _ <- (local.set("left") *> effect, local.set("right") *> effect).parTupled
        _ <- factory.legacy.getLoggerFromName("old").info(Map("request.id" -> "call"))("legacy")
        count <- reads.get
      } yield {
        assertEquals(before, 0)
        assertEquals(count, 3)
        val captured = events(appender)
        assertEquals(
          captured.take(2).map(_.getMDCPropertyMap.get("request.id")).toSet,
          Set("left", "right")
        )
        captured.take(2).foreach { event =>
          assertEquals(fields(event)("request.id"), java.lang.Long.valueOf(2))
          assertEquals(fields(event)("service"), "checkout")
          assertEquals(event.getMDCPropertyMap.get("service"), null)
        }
        assertEquals(captured.last.getMDCPropertyMap.get("request.id"), "call")
        assertEquals(fields(captured.last)("request.id"), java.lang.Long.valueOf(1))
      }
    }
  }

  test("legacy per-call and default MDC participate in enablement before message evaluation") {
    recording.use { case (context, appender) =>
      context.addTurboFilter(new ch.qos.logback.classic.turbo.TurboFilter {
        override def decide(
            marker: Marker,
            logger: ch.qos.logback.classic.Logger,
            level: NativeLevel,
            format: String,
            params: Array[AnyRef],
            error: Throwable
        ): ch.qos.logback.core.spi.FilterReply =
          if (MDC.get("force") == "true") ch.qos.logback.core.spi.FilterReply.ACCEPT
          else ch.qos.logback.core.spi.FilterReply.DENY
      })
      val logger =
        Slf4j.factory[IO](ContextSource.empty[IO], context).legacy.getLoggerFromName("filtered")
      val enriched = logger.addContext(Map("force" -> "true"))
      var builds = 0
      def message: String = { builds += 1; "accepted" }
      for {
        disabled <- logger.isTraceEnabled
        enabled <- enriched.isTraceEnabled
        _ <- logger.trace(message)
        _ <- logger.trace(Map("force" -> "true"))(message)
        _ <- enriched.trace(message)
        _ <- enriched.trace(Map("force" -> "false"))(message)
      } yield {
        assert(!disabled)
        assert(enabled)
        assertEquals(builds, 2)
        assertEquals(appender.list.size(), 2)
        assert(events(appender).forall(_.getMDCPropertyMap.get("force") == "true"))
      }
    }
  }

  test("all legacy levels and overloads retain message, cause and MDC") {
    recording.use { case (context, appender) =>
      val logger =
        Slf4j.factory[IO](ContextSource.empty[IO], context).legacy.getLoggerFromName("overloads")
      val cause = new RuntimeException("cause")
      val mdc = Map("id" -> "42")
      val calls = List(
        logger.trace("trace"),
        logger.trace(cause)("trace"),
        logger.trace(mdc)("trace"),
        logger.trace(mdc, cause)("trace"),
        logger.debug("debug"),
        logger.debug(cause)("debug"),
        logger.debug(mdc)("debug"),
        logger.debug(mdc, cause)("debug"),
        logger.info("info"),
        logger.info(cause)("info"),
        logger.info(mdc)("info"),
        logger.info(mdc, cause)("info"),
        logger.warn("warn"),
        logger.warn(cause)("warn"),
        logger.warn(mdc)("warn"),
        logger.warn(mdc, cause)("warn"),
        logger.error("error"),
        logger.error(cause)("error"),
        logger.error(mdc)("error"),
        logger.error(mdc, cause)("error")
      )
      calls.sequence_.map { _ =>
        val expected = Vector(
          NativeLevel.TRACE,
          NativeLevel.DEBUG,
          NativeLevel.INFO,
          NativeLevel.WARN,
          NativeLevel.ERROR
        )
        events(appender).zipWithIndex.foreach { case (event, i) =>
          assertEquals(event.getLevel, expected(i / 4))
          assertEquals(event.getMessage, expected(i / 4).toString.toLowerCase)
          if (i % 4 >= 2) assertEquals(event.getMDCPropertyMap.get("id"), "42")
          else assertEquals(event.getMDCPropertyMap.get("id"), null)
          if (i % 2 == 1)
            assert(event.getThrowableProxy.asInstanceOf[ThrowableProxy].getThrowable eq cause)
          else assertEquals(event.getThrowableProxy, null)
        }
        assertEquals(appender.list.size(), 20)
      }
    }
  }

  test("legacy factory transformations preserve ambient fields and context precedence") {
    recording.use { case (context, appender) =>
      val source = ContextSource.const[IO](
        LogContext(Mdc("id" -> "ambient"), Fields(Field("service", "checkout")))
      )
      val factory = Slf4j
        .factory[IO](source, context)
        .legacy
        .addContext(Map("id" -> "default", "default" -> "kept"))
        .withModifiedString("prefix: " + _)
        .mapK(new (cats.~>[IO, IO]) {
          def apply[A](fa: IO[A]): IO[A] = fa
        })
      for {
        logger <- factory.fromName("transformed")
        _ <- logger.info(Map("id" -> "call"))("message")
      } yield {
        val event = appender.list.get(0)
        assertEquals(event.getMessage, "prefix: message")
        assertEquals(event.getMDCPropertyMap.get("id"), "call")
        assertEquals(event.getMDCPropertyMap.get("default"), "kept")
        assertEquals(fields(event)("service"), "checkout")
      }
    }
  }

  test("native emission failures propagate and restore thread MDC") {
    IO {
      import org.typelevel.log4cats.slf4j.internal.JTestLogger
      val failure = new RuntimeException("native failure")
      val native = new JTestLogger(
        "broken",
        JTestLogger.Enabled,
        JTestLogger.Enabled,
        JTestLogger.Enabled,
        JTestLogger.Enabled,
        JTestLogger.Enabled
      ) {
        override def info(message: String): Unit = {
          assertEquals(MDC.get("logical"), "installed")
          assertEquals(MDC.get("outside"), null)
          throw failure
        }
      }
      val provider = new ILoggerFactory {
        def getLogger(name: String): org.slf4j.Logger = native
      }
      val source = ContextSource.const[SyncIO](LogContext(Mdc("logical" -> "installed")))
      val logger = Slf4j.factory[SyncIO](source, provider).getLoggerFromName("broken")
      val previous = MDC.getCopyOfContextMap
      try {
        MDC.clear()
        MDC.put("outside", "restored")
        val result = logger.info("failure").attempt.unsafeRunSync()
        assert(result.swap.exists(_ eq failure))
        assertEquals(MDC.get("outside"), "restored")
        assertEquals(MDC.get("logical"), null)
      } finally
        if (previous == null) MDC.clear() else MDC.setContextMap(previous)
    }
  }

  test("writers seal, failures emit nothing, and native MDC restores after success and failures") {
    recording.use { case (context, appender) =>
      val source = ContextSource.const[SyncIO](LogContext(Mdc("logical" -> "ambient")))
      val logger = Slf4j.factory[SyncIO](source, context).getLoggerFromName("failure")
      val failure = new RuntimeException("broken")
      val broken = new Encoder[Int] {
        def encode[V](value: Int)(out: ValueEncoding[V]): V = throw failure
      }
      IO {
        val previous = MDC.getCopyOfContextMap
        try {
          MDC.clear()
          MDC.put("outside", "restored")
          var escaped: RecordWriter = null
          logger
            .log(
              Level.Info,
              LogOptions(mdc = Mdc("call" -> "value")),
              writer => {
                escaped = writer
                writer.body("success")
              }
            )
            .unsafeRunSync()
          assertEquals(MDC.get("outside"), "restored")
          intercept[IllegalStateException](escaped.field("late", true))
          val callback = logger.infoEvent((throw failure): Event).attempt.unsafeRunSync()
          val encoded = logger.infoEvent(Event.body(1)(broken)).attempt.unsafeRunSync()
          assert(callback.swap.exists(_ eq failure))
          assert(encoded.swap.exists(_ eq failure))
          assertEquals(MDC.get("outside"), "restored")
          assertEquals(MDC.get("logical"), null)
          assertEquals(appender.list.size(), 1)
          assertEquals(appender.list.get(0).getMDCPropertyMap.get("outside"), null)
          assertEquals(appender.list.get(0).getMDCPropertyMap.get("logical"), "ambient")
          assertEquals(appender.list.get(0).getMDCPropertyMap.get("call"), "value")
        } finally
          if (previous == null) MDC.clear() else MDC.setContextMap(previous)
      }
    }
  }

  test(
    "markers drive early acceptance, preserve laziness, and survive emission and call overrides"
  ) {
    import org.typelevel.log4cats.slf4j.syntax._
    recording.use { case (native, appender) =>
      val accepted = org.slf4j.MarkerFactory.getDetachedMarker("accept")
      val rejected = org.slf4j.MarkerFactory.getDetachedMarker("reject")
      native.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME).setLevel(NativeLevel.ERROR)
      native.addTurboFilter(new ch.qos.logback.classic.turbo.TurboFilter {
        override def decide(
            marker: Marker,
            logger: ch.qos.logback.classic.Logger,
            level: NativeLevel,
            format: String,
            params: Array[AnyRef],
            error: Throwable
        ): ch.qos.logback.core.spi.FilterReply =
          if (marker eq accepted) ch.qos.logback.core.spi.FilterReply.ACCEPT
          else ch.qos.logback.core.spi.FilterReply.DENY
      })
      var builds = 0
      val factory = Slf4j.factory[IO](Slf4j.Config(native = native))
      val logger = factory.getLoggerFromName("markers")
      val cause = new RuntimeException("cause")
      val call = logger.withMarker(accepted).info({ builds += 1; "accepted" }, cause)
      val overrideCall = logger
        .withMarker(rejected)
        .log(
          Level.Info,
          LogOptions(Some("override"), Slf4j.marker(accepted)),
          writer => { builds += 1; writer.body("override") }
        )
      assertEquals(builds, 0)
      for {
        _ <- logger.withMarker(rejected).info { builds += 1; "rejected" }
        _ <- call *> call *> overrideCall
      } yield {
        assertEquals(builds, 3)
        val recorded = events(appender)
        assertEquals(recorded.map(_.getMessage), Vector("accepted", "accepted", "override"))
        assert(recorded.forall(_.getMarkerList.contains(accepted)))
        assert(recorded.head.getThrowableProxy.asInstanceOf[ThrowableProxy].getThrowable eq cause)
        assertEquals(fields(recorded.last)("event.name"), "override")
      }
    }
  }

  test("marker syntax forwards unrelated attachments and event metadata before the writer") {
    import org.typelevel.log4cats.slf4j.syntax._
    org.typelevel.vault.Key.newKey[IO, Object].map { key =>
      val attachment = new Object
      val marker = org.slf4j.MarkerFactory.getDetachedMarker("marker")
      val options =
        LogOptions(Some("event"), org.typelevel.vault.Vault.empty.insert(key, attachment))
      var seen = Option.empty[LogOptions]
      var builds = 0
      val kernel: org.typelevel.log4cats.LoggerKernel[IO] =
        (_: Level, metadata: LogOptions, _: RecordWriter => Unit) => {
          seen = Some(metadata)
          IO.unit
        }
      val _ = kernel.withMarker(marker).log(Level.Info, options, _ => builds += 1)
      assertEquals(seen.map(_.eventName), Some(Some("event")))
      assert(seen.flatMap(_.attachments.lookup(key)).exists(_ eq attachment))
      assertEquals(builds, 0)
    }
  }

  test("Native kernel policy leaves legacy ambient and per-call MDC checks intact") {
    recording.use { case (native, appender) =>
      native.addTurboFilter(new ch.qos.logback.classic.turbo.TurboFilter {
        override def decide(
            marker: Marker,
            logger: ch.qos.logback.classic.Logger,
            level: NativeLevel,
            format: String,
            params: Array[AnyRef],
            error: Throwable
        ): ch.qos.logback.core.spi.FilterReply =
          if (MDC.get("ambient") == "yes" || MDC.get("call") == "yes")
            ch.qos.logback.core.spi.FilterReply.ACCEPT
          else ch.qos.logback.core.spi.FilterReply.DENY
      })
      val config = Slf4j.Config(native = native, enablement = Slf4j.Enablement.Native)
      val factory = Slf4j.factory[IO](config)
      val ambient = Slf4j
        .factory[IO](ContextSource.const[IO](LogContext(mdc = Mdc("ambient" -> "yes"))), config)
      for {
        _ <- factory.getLoggerFromName("kernel").info("rejected")
        _ <- factory.legacy.getLoggerFromName("legacy").info(Map("call" -> "yes"))("per call")
        enabled <- ambient.legacy.getLoggerFromName("ambient").isInfoEnabled
        _ <- ambient.legacy.getLoggerFromName("ambient").info("ambient")
      } yield {
        assert(enabled)
        assertEquals(events(appender).map(_.getMessage), Vector("per call", "ambient"))
      }
    }
  }

  test("overlay exposes thread MDC to MDC-aware filters and restores it on rejection") {
    recording.use { case (native, appender) =>
      IO {
        val previous = org.slf4j.MDC.getCopyOfContextMap
        try {
          org.slf4j.MDC.clear()
          org.slf4j.MDC.put("legacy", "accepted")
          native.addTurboFilter(new ch.qos.logback.classic.turbo.TurboFilter {
            override def decide(
                marker: org.slf4j.Marker,
                logger: ch.qos.logback.classic.Logger,
                level: NativeLevel,
                format: String,
                params: Array[AnyRef],
                error: Throwable
            ): ch.qos.logback.core.spi.FilterReply =
              if (org.slf4j.MDC.get("legacy") == "accepted")
                ch.qos.logback.core.spi.FilterReply.ACCEPT
              else ch.qos.logback.core.spi.FilterReply.DENY
          })
          val source = ContextSource.const[SyncIO](LogContext(mdc = Mdc("request.id" -> "logical")))
          val config = Slf4j.Config(native = native, mdcPolicy = Slf4j.MdcPolicy.Overlay)
          val overlay = Slf4j.factory[SyncIO](source, config).getLoggerFromName("overlay")
          val isolated = Slf4j
            .factory[SyncIO](source, config.copy(mdcPolicy = Slf4j.MdcPolicy.Isolate))
            .getLoggerFromName("isolated")
          var builds = 0
          isolated.info { builds += 1; "rejected" }.unsafeRunSync()
          assertEquals(builds, 0)
          assertEquals(mdcValues(org.slf4j.MDC.getCopyOfContextMap), Map("legacy" -> "accepted"))
          val rejectedSource =
            ContextSource.const[SyncIO](LogContext(mdc = Mdc("legacy" -> "denied")))
          Slf4j
            .factory[SyncIO](rejectedSource, config)
            .getLoggerFromName("overlay-rejected")
            .info { builds += 1; "rejected" }
            .unsafeRunSync()
          assertEquals(builds, 0)
          assertEquals(mdcValues(org.slf4j.MDC.getCopyOfContextMap), Map("legacy" -> "accepted"))
          overlay.info("accepted").unsafeRunSync()
          assertEquals(appender.list.size(), 1)
          assertEquals(
            mdcValues(appender.list.get(0).getMDCPropertyMap),
            Map("legacy" -> "accepted", "request.id" -> "logical")
          )
          assertEquals(mdcValues(org.slf4j.MDC.getCopyOfContextMap), Map("legacy" -> "accepted"))
          overlay
            .withMdc(Mdc("request.id" -> "call"))
            .infoEvent(Event.message("call wins"))
            .unsafeRunSync()
          assertEquals(appender.list.get(1).getMDCPropertyMap.get("request.id"), "call")
          val failure = new RuntimeException("callback failed")
          val failed = overlay.infoEvent((throw failure): Event).attempt.unsafeRunSync()
          assert(failed.swap.exists(_ eq failure))
          assertEquals(appender.list.size(), 2)
          assertEquals(mdcValues(org.slf4j.MDC.getCopyOfContextMap), Map("legacy" -> "accepted"))
        } finally
          if (previous == null) org.slf4j.MDC.clear() else org.slf4j.MDC.setContextMap(previous)
      }
    }
  }

  test("Native checks skip context reads and encoding for disabled direct calls") {
    recording.use { case (native, appender) =>
      var encodes = 0
      var builds = 0
      val encoder = new Encoder[Int] {
        def encode[V](value: Int)(out: ValueEncoding[V]): V = {
          encodes += 1; out.int64(value.toLong)
        }
      }
      for {
        reads <- Ref.of[IO, Int](0)
        _ <- IO(native.getLogger("native-check").setLevel(NativeLevel.ERROR))
        source = ContextSource.fromFields(
          reads.update(_ + 1).as(Fields(Field("value", 42)(encoder)))
        )
        logger = Slf4j
          .factory[IO](source, Slf4j.Config(native = native, enablement = Slf4j.Enablement.Native))
          .getLoggerFromName("native-check")
          .withMdc(Mdc("request.id" -> "options"))
        before <- reads.get
        _ <- logger.debug { builds += 1; "disabled" }.replicateA_(1000)
        afterDisabled <- reads.get
        _ <- IO {
          assertEquals(encodes, 0)
          assertEquals(builds, 0)
          native.getLogger("native-check").setLevel(NativeLevel.INFO)
        }
        _ <- logger.info { builds += 1; "enabled" }
        total <- reads.get
      } yield {
        assertEquals(before, 0)
        assertEquals(afterDisabled, 0)
        assertEquals(total, 1)
        assertEquals(encodes, 1)
        assertEquals(builds, 1)
        assertEquals(appender.list.size(), 1)
      }
    }
  }

  test("MDC-aware logging uses logical MDC and differs explicitly from native-thread checks") {
    recording.use { case (native, appender) =>
      native.addTurboFilter(new ch.qos.logback.classic.turbo.TurboFilter {
        override def decide(
            marker: org.slf4j.Marker,
            logger: ch.qos.logback.classic.Logger,
            level: NativeLevel,
            format: String,
            params: Array[AnyRef],
            error: Throwable
        ): ch.qos.logback.core.spi.FilterReply =
          if (org.slf4j.MDC.get("logical.request") == "req-42")
            ch.qos.logback.core.spi.FilterReply.ACCEPT
          else ch.qos.logback.core.spi.FilterReply.DENY
      })
      var encodes = 0
      val encoder = new Encoder[Int] {
        def encode[V](value: Int)(out: ValueEncoding[V]): V = {
          encodes += 1; out.int64(value.toLong)
        }
      }
      for {
        reads <- Ref.of[IO, Int](0)
        source = ContextSource(
          reads
            .update(_ + 1)
            .as(LogContext(Mdc("logical.request" -> "req-42"), Fields(Field("value", 1)(encoder))))
        )
        aware = Slf4j.factory[IO](source, Slf4j.Config(native = native)).getLoggerFromName("aware")
        cheap = Slf4j
          .factory[IO](source, Slf4j.Config(native = native, enablement = Slf4j.Enablement.Native))
          .getLoggerFromName("native")
        _ <- aware.debug("accepted")
        _ <- cheap.debug("rejected")
        count <- reads.get
      } yield {
        assertEquals(count, 1)
        assertEquals(encodes, 1)
        assertEquals(appender.list.size(), 1)
      }
    }
  }

  test("Native disabled checks do not evaluate a failing context source") {
    val failure = new RuntimeException("context unavailable")
    recording.use { case (native, _) =>
      native.getLogger("disabled-source").setLevel(NativeLevel.ERROR)
      val source = ContextSource.fromFields(IO.raiseError[Fields](failure))
      val cheap = Slf4j
        .factory[IO](source, Slf4j.Config(native = native, enablement = Slf4j.Enablement.Native))
        .getLoggerFromName("disabled-source")
      val aware = Slf4j
        .factory[IO](source, Slf4j.Config(native = native))
        .getLoggerFromName("disabled-source")
      for {
        _ <- cheap.debug("disabled")
        failed <- aware.debug("disabled").attempt
      } yield assertEquals(failed, Left(failure): Either[Throwable, Unit])
    }
  }

  test("SLF4J preserves BigDecimal bodies and native nested field values") {
    recording.use { case (native, appender) =>
      val decimal =
        BigDecimal(new java.math.BigDecimal("12345678901234567890.123456789012345678901234567890"))
      Slf4j
        .factory[IO](Slf4j.Config(native = native))
        .getLoggerFromName("exact")
        .infoEvent(
          Event
            .body(decimal)
            .withField("decimal", decimal.bigDecimal)
            .withField("nested", List(-decimal, decimal))
        )
        .map { _ =>
          val event = appender.list.get(0)
          assertEquals(event.getFormattedMessage, decimal.bigDecimal.toString)
          val encoded = fields(event)
          assertEquals(encoded("decimal"), decimal.bigDecimal)
          assertEquals(
            nativeValues(encoded("nested").asInstanceOf[java.util.List[java.math.BigDecimal]]),
            Vector((-decimal).bigDecimal, decimal.bigDecimal)
          )
        }
    }
  }

  test("kernel factory delegates empty names to SLF4J") {
    recording.use { case (native, appender) =>
      val factory = Slf4j.factory[IO](ContextSource.empty[IO], native)
      for {
        _ <- factory.getLoggerFromName("").info("pure lookup")
        logger <- factory.fromName("")
        _ <- logger.info("effectful lookup")
      } yield {
        assertEquals(events(appender).map(_.getLoggerName), Vector("", ""))
        assertEquals(events(appender).map(_.getMessage), Vector("pure lookup", "effectful lookup"))
      }
    }
  }

  test("options and middleware MDC drive MDC-aware acceptance before the payload runs") {
    recording.use { case (native, appender) =>
      native.getLogger("options-mdc").setLevel(NativeLevel.INFO)
      native.addTurboFilter(new ch.qos.logback.classic.turbo.TurboFilter {
        override def decide(
            marker: Marker,
            logger: ch.qos.logback.classic.Logger,
            level: NativeLevel,
            format: String,
            params: Array[AnyRef],
            error: Throwable
        ): ch.qos.logback.core.spi.FilterReply =
          if (MDC.get("debug") == "true") ch.qos.logback.core.spi.FilterReply.ACCEPT
          else ch.qos.logback.core.spi.FilterReply.DENY
      })
      var builds = 0
      val source =
        ContextSource.const[IO](LogContext(mdc = Mdc("debug" -> "false", "ambient" -> "kept")))
      val logger = Slf4j
        .factory[IO](source, Slf4j.Config(native = native))
        .getLoggerFromName("options-mdc")
        .withMdc(Mdc("debug" -> "false"))
        .withMdc(Mdc("debug" -> "true"))
      val accepted = logger.log(
        Level.Debug,
        LogOptions(),
        w => {
          builds += 1
          w.body("accepted")
          w.field("debug", 42)
        }
      )
      val rejected = logger.log(
        Level.Debug,
        LogOptions(mdc = Mdc("debug" -> "false")),
        _ => {
          builds += 1
          throw new AssertionError("rejected payload ran")
        }
      )
      assertEquals(builds, 0)
      for {
        _ <- accepted *> rejected *> accepted
      } yield {
        assertEquals(builds, 2)
        assertEquals(appender.list.size(), 2)
        val event = appender.list.get(0)
        assertEquals(event.getMDCPropertyMap.get("debug"), "true")
        assertEquals(event.getMDCPropertyMap.get("ambient"), "kept")
        assertEquals(event.getKeyValuePairs.get(0).key, "debug")
        assertEquals(event.getKeyValuePairs.get(0).value, java.lang.Long.valueOf(42))
      }
    }
  }

  test("Native acceptance sees thread MDC rather than options MDC") {
    recording.use { case (native, appender) =>
      native.addTurboFilter(new ch.qos.logback.classic.turbo.TurboFilter {
        override def decide(
            marker: Marker,
            logger: ch.qos.logback.classic.Logger,
            level: NativeLevel,
            format: String,
            params: Array[AnyRef],
            error: Throwable
        ): ch.qos.logback.core.spi.FilterReply =
          if (MDC.get("debug") == "true") ch.qos.logback.core.spi.FilterReply.ACCEPT
          else ch.qos.logback.core.spi.FilterReply.DENY
      })
      IO {
        val previous = MDC.getCopyOfContextMap
        try {
          MDC.clear()
          MDC.put("debug", "false")
          var reads = 0
          var builds = 0
          val source = ContextSource[SyncIO](SyncIO {
            reads += 1
            LogContext(mdc = Mdc("debug" -> "false", "ambient" -> "kept"))
          })
          val logger = Slf4j
            .factory[SyncIO](
              source,
              Slf4j.Config(native = native, enablement = Slf4j.Enablement.Native)
            )
            .getLoggerFromName("native-options")
            .withMdc(Mdc("debug" -> "true"))
          val effect = logger.debug { builds += 1; "event" }
          effect.unsafeRunSync()
          assertEquals(reads, 0)
          assertEquals(builds, 0)
          assertEquals(appender.list.size(), 0)
          assertEquals(MDC.get("debug"), "false")
          MDC.put("debug", "true")
          effect.unsafeRunSync()
          assertEquals(reads, 1)
          assertEquals(builds, 1)
          assertEquals(appender.list.size(), 1)
          assertEquals(appender.list.get(0).getMDCPropertyMap.get("debug"), "true")
          assertEquals(appender.list.get(0).getMDCPropertyMap.get("ambient"), "kept")
          assertEquals(MDC.get("debug"), "true")
        } finally
          if (previous == null) MDC.clear() else MDC.setContextMap(previous)
      }
    }
  }

}
