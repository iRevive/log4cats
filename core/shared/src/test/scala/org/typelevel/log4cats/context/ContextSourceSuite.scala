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

package org.typelevel.log4cats.context

import cats.effect.{IO, Ref}
import munit.CatsEffectSuite
import org.typelevel.log4cats.{Field, Fields}
import org.typelevel.log4cats.encoding.ValueEncoding
import org.typelevel.log4cats.value.Value

final class ContextSourceSuite extends CatsEffectSuite {
  test("sources compose in order, remain lazy, and read current values on every execution") {
    for {
      reads <- Ref.of[IO, Vector[String]](Vector.empty)
      value <- Ref.of[IO, Int](1)
      left = ContextSource.fromFields(
        reads.update(_ :+ "left") *> value.get.map(n =>
          Fields(Field("value", n), Field("winner", "left"))
        )
      )
      right = ContextSource.fromFields(
        reads.update(_ :+ "right").as(Fields(Field("winner", "right")))
      )
      source = (left ++ right).map(c => c.copy(fields = c.fields ++ Fields(Field("mapped", true))))
      effect = source.current
      before <- reads.get
      first <- effect
      _ <- value.set(2)
      second <- effect
      after <- reads.get
    } yield {
      assertEquals(before, Vector.empty[String])
      assertEquals(after, Vector("left", "right", "left", "right"))
      def expected(n: Long): Value =
        Value.Obj(
          Map(
            "value" -> Value.Int64(n),
            "winner" -> Value.Text("right"),
            "mapped" -> Value.Bool(true)
          )
        )
      assertEquals(first.fields.encode(ValueEncoding.value), expected(1))
      assertEquals(second.fields.encode(ValueEncoding.value), expected(2))
    }
  }

  test("a failed source prevents later source reads") {
    val failure = new RuntimeException("source failure")
    for {
      reads <- Ref.of[IO, Int](0)
      left = ContextSource.fromFields(IO.raiseError[Fields](failure))
      right = ContextSource.fromFields(reads.update(_ + 1).as(Fields.empty))
      result <- (left ++ right).current.attempt
      count <- reads.get
    } yield {
      assert(result.swap.exists(_ eq failure))
      assertEquals(count, 0)
    }
  }

  test("sources compose both channels independently, including same-key values") {
    import org.typelevel.log4cats.Mdc
    val left = ContextSource.const[IO](LogContext(Mdc("id" -> "left"), Fields(Field("id", 1))))
    val right = ContextSource.const[IO](LogContext(Mdc("id" -> "right"), Fields(Field("id", 2))))
    (left ++ right).current.map { context =>
      assertEquals(context.mdc.values, Map("id" -> "right"))
      assertEquals(
        context.fields.encode(ValueEncoding.value),
        Value.Obj(Map("id" -> Value.Int64(2)))
      )
    }
  }

}
