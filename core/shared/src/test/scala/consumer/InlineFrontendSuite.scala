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
import org.typelevel.log4cats.{Level, LogOptions, LoggerKernel, RecordWriter}

final class InlineFrontendSuite extends CatsEffectSuite {
  // Applications can use their own Logger name for the kernel API.
  private type Logger[F[_]] = LoggerKernel[F]
  private final class Writer extends RecordWriter {
    var bodies = Vector.empty[String]
    var causes = Vector.empty[Throwable]
    var context = Map.empty[String, String]
    def body(message: String): Unit = bodies :+= message
    def cause(error: Throwable): Unit = causes :+= error
    def mdc(name: String, value: String): Unit = context += (name -> value)
  }

  test("severity helpers work externally and preserve lazy messages and strict causes") {
    type String = Int
    type Throwable = Int
    val shadowed: (String, Throwable) = (1, 2)
    assertEquals(shadowed, (1, 2))
    val writer = new Writer
    val cause = new RuntimeException("cause")
    var messages = 0
    var levels = Vector.empty[Level]
    val logger: Logger[IO] = (level: Level, _: LogOptions, write: RecordWriter => Unit) =>
      IO {
        levels :+= level
        write(writer)
      }
    val calls = List(
      logger.trace { messages += 1; "trace" },
      logger.debug("debug"),
      logger.info(cause)("info"),
      logger.warn("warn"),
      logger.error("error")
    )
    assertEquals(messages, 0)
    calls.sequence_ *> calls.sequence_ map { _ =>
      assertEquals(messages, 2)
      assertEquals(
        levels,
        Vector
          .fill(2)(
            Vector(Level.Trace, Level.Debug, Level.Info, Level.Warn, Level.Error)
          )
          .flatten
      )
      assertEquals(writer.bodies.size, 10)
      assertEquals(writer.causes, Vector(cause, cause))
    }
  }

  test("disabled calls skip the message and accepted calls rerun it") {
    var evaluated = 0
    val disabled: Logger[IO] = (_: Level, _: LogOptions, _: RecordWriter => Unit) => IO.unit
    val writer = new Writer
    val enabled: Logger[IO] =
      (_: Level, _: LogOptions, write: RecordWriter => Unit) => IO(write(writer))
    val skip = disabled.info { evaluated += 1; "skip" }
    val run = enabled.info { evaluated += 1; "run" }
    skip *> run *> run map { _ =>
      assertEquals(evaluated, 2)
      assertEquals(writer.bodies, Vector("run", "run"))
    }
  }

  test("mapK forwards LogOptions and the original writer callback") {
    val options = LogOptions(eventName = Some("checkout.completed"))
    var seen: Option[LogOptions] = None
    val writer = new Writer
    val logger: Logger[IO] = (_: Level, received: LogOptions, write: RecordWriter => Unit) =>
      IO {
        seen = Some(received)
        write(writer)
      }
    val mapped = logger.mapK(new (IO ~> IO) {
      def apply[A](fa: IO[A]): IO[A] = fa
    })
    mapped.log(Level.Info, options, _.body("message")).map { _ =>
      assertEquals(seen, Some(options))
      assertEquals(writer.bodies, Vector("message"))
    }
  }
}
