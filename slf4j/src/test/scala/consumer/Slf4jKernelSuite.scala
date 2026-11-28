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
import org.typelevel.log4cats.{Event, Field, Fields, Level, Mdc, RecordWriter}
import org.typelevel.log4cats.context.{ContextSource, LogContext}
import org.typelevel.log4cats.encoding.{Encoder, ValueEncoding}
import org.typelevel.log4cats.slf4j.Slf4j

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
        invalid <- factory.fromName("").attempt
      } yield {
        assert(invalid.isLeft)
        assertEquals(lookups, 3)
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
        _ <- logger.fatal("fatal")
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
        None,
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

  test("existing factories adapt to kernels with explicit rendering, causes, MDC and replay") {
    recording.use { case (context, appender) =>
      var lookups = 0
      var renders = 0
      var builds = 0
      val cause = new RuntimeException("legacy cause")
      val oldFactory = new org.typelevel.log4cats.LoggerFactory[IO] {
        def getLoggerFromName(name: String): LoggerType = {
          lookups += 1
          org.typelevel.log4cats.slf4j.Slf4jLogger.getLoggerFromSlf4j[IO](context.getLogger(name))
        }
        def fromName(name: String): IO[LoggerType] = IO.delay(getLoggerFromName(name))
      }
      val factory = org.typelevel.log4cats.LoggerKernelFactory.fromLoggerFactory(oldFactory) {
        (body, fields, name) =>
          renders += 1
          val out = org.typelevel.log4cats.encoding.ValueEncoding.value
          name.getOrElse("unnamed") + ": " + body.encode(out).toString + " " + fields
            .encode(out)
            .toString
      }
      val acquired = factory.fromName("existing")
      assertEquals(lookups, 0)
      for {
        logger <- acquired
        effect = logger.infoEvent("event") {
          builds += 1
          Event.message("legacy").withField("n", builds).withMdc("id", "42").withCause(cause)
        }
        _ <- IO(assertEquals(builds, 0))
        _ <- effect *> effect
      } yield {
        assertEquals(lookups, 1)
        assertEquals(builds, 2)
        assertEquals(renders, 2)
        assertEquals(appender.list.size(), 2)
        val event = appender.list.get(1)
        assert(event.getMessage.startsWith("event: Text(legacy)"))
        assert(event.getMessage.contains("n -> Int64(2)"))
        assertEquals(event.getMDCPropertyMap.get("id"), "42")
        assert(event.getThrowableProxy.asInstanceOf[ThrowableProxy].getThrowable eq cause)
      }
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
              None,
              writer => {
                escaped = writer
                writer.body("success")
                writer.mdc("call", "value")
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
}
