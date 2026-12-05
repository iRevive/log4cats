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

import cats.effect.{IO, Resource}
import ch.qos.logback.classic.{Level => NativeLevel, LoggerContext}
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import munit.CatsEffectSuite
import org.slf4j.{MDC, MarkerFactory}
import org.typelevel.log4cats.{
  Level,
  LogOptions,
  Logger,
  LoggerFactoryGen,
  LoggerName,
  RecordLogger,
  RecordLoggerFactory,
  RecordWriter
}
import org.typelevel.log4cats.slf4j.Slf4j
import org.typelevel.log4cats.syntax.kernel._

final class Slf4jKernelSuite extends CatsEffectSuite {
  private def recording: Resource[IO, (LoggerContext, ListAppender[ILoggingEvent])] =
    Resource.make(IO {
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

  test("kernel and legacy factory views emit messages, causes and MDC") {
    recording.use { case (context, appender) =>
      val factory = Slf4j.factory[IO](context)
      val cause = new RuntimeException("cause")
      val marker = MarkerFactory.getDetachedMarker("checkout")
      val kernel = factory.getLoggerFromName("new")
      val old = factory.legacy.getLoggerFromName("old")
      for {
        _ <- kernel.log(
          Level.Info,
          LogOptions(eventName = Some("checkout.completed"), attachments = Slf4j.marker(marker)),
          (writer: RecordWriter) => {
            writer.body("new message")
            writer.cause(cause)
            writer.mdc("request", "new")
          }
        )
        _ <- old.info(Map("request" -> "old"))("old message")
      } yield {
        assertEquals(appender.list.size(), 2)
        assertEquals(appender.list.get(0).getMessage, "new message")
        assertEquals(appender.list.get(0).getMDCPropertyMap.get("request"), "new")
        assertEquals(appender.list.get(0).getKeyValuePairs.get(0).key, "event.name")
        assertEquals(appender.list.get(0).getKeyValuePairs.get(0).value, "checkout.completed")
        assertEquals(appender.list.get(0).getMarkerList.get(0), marker)
        assertEquals(appender.list.get(1).getMessage, "old message")
        assertEquals(appender.list.get(1).getMDCPropertyMap.get("request"), "old")
      }
    }
  }

  test("disabled kernel calls do not invoke the writer") {
    recording.use { case (context, appender) =>
      context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME).setLevel(NativeLevel.ERROR)
      val logger = Slf4j.factory[IO](context).getLoggerFromName("disabled")
      var writes = 0
      logger.log(Level.Debug, LogOptions(), (_: RecordWriter) => writes += 1).map { _ =>
        assertEquals(writes, 0)
        assertEquals(appender.list.size(), 0)
      }
    }
  }

  test("legacy factory syntax uses the explicit rendering policy") {
    recording.use { case (context, appender) =>
      val legacy = Slf4j.factory[IO](context).legacy
      val adapted = legacy.toKernelFactory((body, name) => name.fold(body)(n => s"$n: $body"))
      adapted
        .getLoggerFromName("adapted")
        .log(
          Level.Info,
          LogOptions(eventName = Some("checkout.completed")),
          _.body("complete")
        )
        .map { _ =>
          assertEquals(appender.list.size(), 1)
          assertEquals(appender.list.get(0).getMessage, "checkout.completed: complete")
        }
    }
  }

  test("record factory reuses LoggerFactoryGen and returns combined products") {
    recording.use { case (context, appender) =>
      implicit val factory: RecordLoggerFactory[IO] = Slf4j.factory[IO](context)
      implicit val name: LoggerName = LoggerName("implicit")
      val generic: LoggerFactoryGen[IO] = factory
      val pure: RecordLogger[IO] = factory.getLogger
      val byClass: RecordLogger[IO] = factory.getLoggerFromClass(classOf[Slf4jKernelSuite])
      val summoned: RecordLogger[IO] = RecordLoggerFactory.getLogger[IO]
      val legacy: Logger[IO] = pure
      for {
        created <- factory.create
        fromClass <- factory.fromClass(classOf[Slf4jKernelSuite])
        fromName <- factory.fromName("effectful")
        _ <- legacy.info("legacy")
        _ <- byClass.info("class")
        _ <- summoned.info("summoned")
        _ <- created.info("created")
        _ <- fromClass.info("fromClass")
        _ <- fromName.log(Level.Info, LogOptions(), _.body("record"))
        _ <- generic.getLoggerFromName("generic").info("generic")
      } yield {
        assertEquals(appender.list.size(), 7)
        assertEquals(appender.list.get(0).getMessage, "legacy")
        assertEquals(appender.list.get(5).getMessage, "record")
      }
    }
  }

  test("reverse record factory preserves rendering and direct Logger use") {
    recording.use { case (context, appender) =>
      val legacy = Slf4j.factory[IO](context).legacy
      val factory = RecordLoggerFactory.fromLoggerFactory(legacy) { (body, name) =>
        name.fold(body)(n => s"$n: $body")
      }
      for {
        logger <- factory.fromName("reverse")
        _ <- logger.log(Level.Info, LogOptions(eventName = Some("checkout")), _.body("record"))
        old: Logger[IO] = factory.getLoggerFromName("reverse")
        _ <- old.info("message")
      } yield {
        assertEquals(appender.list.size(), 2)
        assertEquals(appender.list.get(0).getMessage, "checkout: record")
        assertEquals(appender.list.get(1).getMessage, "message")
      }
    }
  }

}
