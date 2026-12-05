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

import cats.effect.IO
import cats.syntax.all._
import cats.~>
import munit.CatsEffectSuite
import org.typelevel.log4cats._

final class RecordLoggerSuite extends CatsEffectSuite {
  private final class Writer extends RecordWriter {
    var bodies = Vector.empty[String]
    var causes = Vector.empty[Throwable]
    var context = Map.empty[String, String]
    def body(message: String): Unit = bodies :+= message
    def cause(error: Throwable): Unit = causes :+= error
    def mdc(name: String, value: String): Unit = context += (name -> value)
  }

  private def calls(logger: Logger[IO], cause: Throwable, message: => String): List[IO[Unit]] =
    List(
      logger.trace(message),
      logger.trace(cause)(message),
      logger.debug(message),
      logger.debug(cause)(message),
      logger.info(message),
      logger.info(cause)(message),
      logger.warn(message),
      logger.warn(cause)(message),
      logger.error(message),
      logger.error(cause)(message)
    )

  test("combined SAM implements every runtime method through Logger") {
    val writer = new Writer
    var levels = Vector.empty[Level]
    var messages = 0
    val logger: RecordLogger[IO] = (level: Level, _: LogOptions, write: RecordWriter => Unit) =>
      IO {
        levels :+= level
        write(writer)
      }
    val legacy: Logger[IO] = logger
    val cause = new RuntimeException("cause")
    val run = calls(legacy, cause, { messages += 1; "message" }).sequence_
    assertEquals(messages, 0)
    (run *> run).map { _ =>
      assertEquals(messages, 20)
      assertEquals(writer.bodies, Vector.fill(20)("message"))
      assertEquals(writer.causes, Vector.fill(10)(cause))
      assertEquals(
        levels,
        Vector
          .fill(2)(
            Vector(
              Level.Trace,
              Level.Debug,
              Level.Info,
              Level.Warn,
              Level.Error
            ).flatMap(level => Vector(level, level))
          )
          .flatten
      )
    }
  }

  test(
    "compatibility helpers capture receiver and cause once and defer messages on each execution"
  ) {
    val writer = new Writer
    var receivers = 0
    var causes = 0
    var messages = 0
    val failure = new RuntimeException("cause")
    def receiver: RecordLogger[IO] = {
      receivers += 1
      (_: Level, _: LogOptions, write: RecordWriter => Unit) => IO(write(writer))
    }
    def cause: Throwable = { causes += 1; failure }
    val run = receiver.info(cause) { messages += 1; "record" }
    assertEquals((receivers, causes, messages), (1, 1, 0))
    (run *> run).map { _ =>
      assertEquals((receivers, causes, messages), (1, 1, 2))
      assertEquals(writer.causes, Vector(failure, failure))
    }
  }

  test("disabled combined logger skips both frontends and modified messages") {
    var messages = 0
    var modifications = 0
    val logger: RecordLogger[IO] = (_: Level, _: LogOptions, _: RecordWriter => Unit) => IO.unit
    val legacy: Logger[IO] = logger
    val kernel: LoggerKernel[IO] = logger
    val modified: Logger[IO] = logger.withModifiedString { value =>
      modifications += 1
      value.toUpperCase
    }
    val run = kernel.info { messages += 1; "kernel" } *>
      logger.info { messages += 1; "record" } *>
      calls(legacy, new RuntimeException, { messages += 1; "legacy" }).sequence_ *>
      modified.info { messages += 1; "modified" }
    (run *> run).map { _ =>
      assertEquals(messages, 0)
      assertEquals(modifications, 0)
    }
  }

  test("mapK preserves the subtype, options and callback for both frontends") {
    val writer = new Writer
    val options = LogOptions(eventName = Some("checkout.completed"))
    val callback: RecordWriter => Unit = w => {
      w.body("record")
      w.mdc("request", "123")
    }
    var seenOptions: Option[LogOptions] = None
    var seenCallback: Option[RecordWriter => Unit] = None
    var mappings = 0
    val logger: RecordLogger[IO] =
      (_: Level, received: LogOptions, write: RecordWriter => Unit) => {
        seenOptions = Some(received)
        seenCallback = Some(write)
        IO(write(writer))
      }
    val mapped: RecordLogger[IO] = logger.mapK(new (IO ~> IO) {
      def apply[A](fa: IO[A]): IO[A] = { mappings += 1; fa }
    })
    val run = mapped.log(Level.Info, options, callback)
    assert(seenOptions.get eq options)
    assert(seenCallback.get eq callback)
    val legacy: Logger[IO] = mapped
    val cause = new RuntimeException("cause")
    val modified: Logger[IO] = mapped.withModifiedString(_.toUpperCase)
    (run *> legacy.error(cause)("legacy") *> modified.info("modified")).map { _ =>
      assertEquals(mappings, 3)
      assertEquals(writer.bodies, Vector("record", "legacy", "MODIFIED"))
      assertEquals(writer.causes, Vector(cause))
      assertEquals(writer.context, Map("request" -> "123"))
    }
  }

  test("fromKernel forwards records and supplies direct legacy subtyping") {
    val writer = new Writer
    val kernel: LoggerKernel[IO] =
      (_: Level, _: LogOptions, write: RecordWriter => Unit) => IO(write(writer))
    val combined = RecordLogger.fromKernel(kernel)
    val legacy: Logger[IO] = combined
    (combined.log(Level.Info, LogOptions(), _.body("record")) *> legacy.info("legacy")).map { _ =>
      assertEquals(writer.bodies, Vector("record", "legacy"))
    }
  }
}
