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
import org.typelevel.log4cats.{LogOptions, Mdc}
import org.typelevel.vault.Key

final class LogOptionsSuite extends CatsEffectSuite {
  test("fluent updates preserve unrelated metadata and leave the original options unchanged") {
    for {
      first <- Key.newKey[IO, String]
      second <- Key.newKey[IO, Int]
      base = LogOptions.empty
        .withMdc(Mdc("request.id" -> "r1", "user.id" -> "u1"))
        .withAttachment(first, "original")
      updated = base
        .withMdc(Mdc("request.id" -> "r2", "tenant.id" -> "t1"))
        .withAttachment(second, 42)
        .withAttachment(first, "replacement")
      _ = {
        assertEquals(
          updated.mdc.values,
          Map("request.id" -> "r2", "user.id" -> "u1", "tenant.id" -> "t1")
        )
        assertEquals(updated.attachments.lookup(first), Some("replacement"))
        assertEquals(updated.attachments.lookup(second), Some(42))
        assertEquals(base.mdc.values, Map("request.id" -> "r1", "user.id" -> "u1"))
        assertEquals(base.attachments.lookup(first), Some("original"))
        assertEquals(base.attachments.lookup(second), None)
        assert(LogOptions.empty.mdc.isEmpty)
        assertEquals(LogOptions.empty.attachments.lookup(first), None)
      }
    } yield ()
  }

}
