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
import org.typelevel.log4cats.encoding.ValueEncoding
import org.typelevel.log4cats.internal.AccumulatingRecordWriter
import org.typelevel.log4cats.noop.NoOpLogger
import org.typelevel.log4cats.syntax.kernel._
import org.typelevel.log4cats.value.Value

final class LoggerKernelBridgeSuite extends CatsEffectSuite {
  test("a kernel supplies the old Logger API without eagerly evaluating messages") {
    var seen = Vector.empty[(Level, String, Option[Throwable], Value)]
    var messages = 0
    val failure = new RuntimeException("cause")
    val kernel: LoggerKernel[IO] = (level: Level, _: LogOptions, write: RecordWriter => Unit) =>
      IO {
        val record = AccumulatingRecordWriter.capture { writer =>
          writer.field("middleware", true)
          write(writer)
        }
        seen :+= ((
          level,
          record.body.encode(ValueEncoding.value).asInstanceOf[Value.Text].value,
          record.cause,
          record.fields.encode(ValueEncoding.value)
        ))
      }
    val old: Logger[IO] = kernel.toLogger
    def message: String = { messages += 1; "message" }
    val calls = List(
      old.trace(message),
      old.trace(failure)(message),
      old.debug(message),
      old.debug(failure)(message),
      old.info(message),
      old.info(failure)(message),
      old.warn(message),
      old.warn(failure)(message),
      old.error(message),
      old.error(failure)(message)
    )
    assertEquals(messages, 0)
    calls.sequence_.map { _ =>
      val levels = Vector(Level.Trace, Level.Debug, Level.Info, Level.Warn, Level.Error)
      assertEquals(messages, 10)
      assertEquals(seen.size, 10)
      seen.zipWithIndex.foreach { case ((level, text, cause, fields), i) =>
        assertEquals(level, levels(i / 2))
        assertEquals(text, "message")
        assertEquals(cause, if (i % 2 == 0) None else Some(failure))
        assertEquals(fields, Value.Obj(Map("middleware" -> Value.Bool(true))): Value)
      }
    }
  }

  test("disabled kernels and existing disabled loggers keep their bridged callbacks lazy") {
    var messages = 0
    var renders = 0
    val kernel: LoggerKernel[IO] = (_: Level, _: LogOptions, _: RecordWriter => Unit) => IO.unit
    val fromOld = LoggerKernel.fromLogger[IO](NoOpLogger[IO]) { (_, _, _) =>
      renders += 1
      "rendered"
    }
    val oldCall = kernel.toLogger.info { messages += 1; "message" }
    val newCall = fromOld.infoEvent { messages += 1; Event.message("event") }
    (oldCall *> newCall *> oldCall *> newCall).map { _ =>
      assertEquals(messages, 0)
      assertEquals(renders, 0)
    }
  }
}
