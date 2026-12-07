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
import munit.CatsEffectSuite
import org.typelevel.log4cats._

final class InlineCompatibilitySuite extends CatsEffectSuite {
  test(
    "kernel calls and aliases inline the message while Logger uses runtime methods"
  ) {
    type AppLogger[F[_]] = LoggerKernel[F]
    var bodies = Vector.empty[String]
    val writer = new RecordWriter {
      def body(message: String): Unit = bodies :+= message
      def cause(error: Throwable): Unit = ()
      def mdc(name: String, value: String): Unit = ()
    }
    val direct: LoggerKernel[IO] = new LoggerKernel[IO] {
      def log(level: Level, options: LogOptions, write: RecordWriter => Unit): IO[Unit] =
        IO(write(writer))
      override def info(message: => String): IO[Unit] =
        IO(writer.body("compat: " + message))
    }
    val kernel: AppLogger[IO] = direct
    val legacy: Logger[IO] = direct
    (direct.info("direct") *> kernel.info("kernel") *> legacy.info("legacy")).map { _ =>
      assertEquals(bodies, Vector("direct", "kernel", "compat: legacy"))
    }
  }
}
