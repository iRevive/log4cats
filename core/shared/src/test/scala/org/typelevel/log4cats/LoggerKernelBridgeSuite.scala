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

package org.typelevel.log4cats

import cats.effect.IO
import cats.syntax.all._
import munit.CatsEffectSuite
import org.typelevel.log4cats.internal.AccumulatingRecordWriter
import org.typelevel.log4cats.noop.NoOpLogger
import org.typelevel.log4cats.syntax.kernel._

final class LoggerKernelBridgeSuite extends CatsEffectSuite {
  test("a kernel supplies the old Logger API with lazy messages and causes") {
    var seen = Vector.empty[(Level, String, Option[Throwable], Map[String, String])]
    var messages = 0
    val failure = new RuntimeException("cause")
    val kernel: LoggerKernel[IO] = (level: Level, _: LogOptions, write: RecordWriter => Unit) =>
      IO {
        val record = AccumulatingRecordWriter.capture { writer =>
          writer.mdc("middleware", "present")
          write(writer)
        }
        seen :+= ((level, record.body, record.cause, record.mdc))
      }
    val old: Logger[IO] = kernel
    def message: String = { messages += 1; "message" }
    val calls = List(
      old.trace(message),
      old.debug(failure)(message),
      old.info(message),
      old.warn(failure)(message),
      old.error(message)
    )
    assertEquals(messages, 0)
    calls.sequence_.map { _ =>
      assertEquals(messages, 5)
      assertEquals(
        seen.map(_._1),
        Vector(Level.Trace, Level.Debug, Level.Info, Level.Warn, Level.Error)
      )
      assert(seen.forall(_._2 == "message"))
      assertEquals(seen.map(_._3), Vector(None, Some(failure), None, Some(failure), None))
      assert(seen.forall(_._4 == Map("middleware" -> "present")))
    }
  }

  test("a disabled kernel and a disabled legacy logger skip bridged messages") {
    var messages = 0
    val kernel: LoggerKernel[IO] = (_: Level, _: LogOptions, _: RecordWriter => Unit) => IO.unit
    val fromOld = NoOpLogger[IO].toKernel((body, name) => name.fold(body)(n => s"$n: $body"))
    val old: Logger[IO] = kernel
    val oldCall = old.info { messages += 1; "message" }
    val newCall = fromOld.info { messages += 1; "message" }
    (oldCall *> newCall *> oldCall *> newCall).map(_ => assertEquals(messages, 0))
  }
}
