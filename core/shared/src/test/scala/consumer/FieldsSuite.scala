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

import munit.FunSuite
import org.typelevel.log4cats.{Field, Fields}
import org.typelevel.log4cats.encoding.{Encoder, ValueEncoding}
import org.typelevel.log4cats.value.Value

final class FieldsSuite extends FunSuite {
  test("fromMap supports custom encoders and encodes only surviving values") {
    final case class Count(value: Int)
    var encoded = Vector.empty[Int]
    implicit val encoder: Encoder[Count] = new Encoder[Count] {
      def encode[V](value: Count)(out: ValueEncoding[V]): V = {
        encoded :+= value.value
        out.int64(value.value.toLong)
      }
    }
    val fields = Fields.fromMap(Map("keep" -> Count(1), "replace" -> Count(2)))
    assertEquals(encoded, Vector.empty[Int])
    val merged = fields ++ Fields(Field("replace", "winner"))
    assertEquals(
      merged.encode(ValueEncoding.value),
      Value.Obj(Map("keep" -> Value.Int64(1), "replace" -> Value.Text("winner")))
    )
    assertEquals(encoded, Vector(1))
  }

  test("fromMap validates keys before encoding") {
    intercept[IllegalArgumentException](Fields.fromMap(Map("" -> 1)))
    intercept[IllegalArgumentException](Fields.fromMap(Map((null: String) -> 1)))
  }

  test("fromMap reuses empty fields") {
    assert(Fields.fromMap(Map.empty[String, Int]) eq Fields.empty)
  }
}
