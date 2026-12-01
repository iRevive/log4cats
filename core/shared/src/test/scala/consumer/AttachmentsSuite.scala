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

import cats.Id
import cats.arrow.FunctionK
import munit.CatsEffectSuite
import cats.effect.IO
import org.typelevel.vault.{Key, Vault}
import org.typelevel.log4cats.{Level, LogOptions, LoggerKernel, RecordWriter}

final class AttachmentsSuite extends CatsEffectSuite {
  test("mapK forwards request metadata and the original lazy callback") {
    Key.newKey[IO, Object].map { key =>
      val value = new Object
      val options = LogOptions(Some("alert"), Vault.empty.insert(key, value))
      var seen = Option.empty[LogOptions]
      var callbacks = 0
      val write: RecordWriter => Unit = _ => callbacks += 1
      var seenWriter = Option.empty[RecordWriter => Unit]
      val logger = new LoggerKernel[Id] {
        def log(level: Level, metadata: LogOptions, callback: RecordWriter => Unit): Unit = {
          seen = Some(metadata)
          seenWriter = Some(callback)
        }
      }
      logger.mapK(FunctionK.id[Id]).log(Level.Error, options, write)
      assertEquals(seen, Some(options))
      assert(seenWriter.exists(_ eq write))
      assertEquals(callbacks, 0)
      logger.log(Level.Info, LogOptions(), write)
      assertEquals(seen.map(_.eventName), Some(None))
      assertEquals(seen.flatMap(_.attachments.lookup(key)), None)
    }
  }
}
