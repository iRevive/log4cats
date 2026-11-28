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

import munit.CatsEffectSuite
import org.typelevel.log4cats.encoding.{Encoder, ValueEncoding}
import org.typelevel.log4cats.value.Value

final class CoreContractSuite extends CatsEffectSuite {
  test("empty, omitted, nonfinite, and invalid field names remain distinct") {
    val out = ValueEncoding.value
    assertEquals(Encoder[Float].encode(0.5f)(out), Value.Float64(0.5): Value)
    assertEquals(
      Encoder[Double].encode(Double.PositiveInfinity)(out),
      Value.Float64(Double.PositiveInfinity): Value
    )
    assertEquals(
      Encoder[Double].encode(Double.NegativeInfinity)(out),
      Value.Float64(Double.NegativeInfinity): Value
    )
    assertEquals(
      Encoder[Array[Byte]].encode(Array.empty[Byte])(out),
      Value.Bytes(Vector.empty): Value
    )
    assertEquals(Encoder[String].encode("")(out), Value.Text(""): Value)
    assertEquals(Encoder[Boolean].encode(false)(out), Value.Bool(false): Value)
    assertEquals(Encoder[Long].encode(0L)(out), Value.Int64(0): Value)
    val omitted = Fields.omit(true, throw new AssertionError("omitted field constructed"))
    assertEquals(omitted.encode(out), Value.Obj(Map.empty): Value)
    assertEquals(
      Fields(Field("none", Option.empty[Int])).encode(out),
      Value.Obj(Map("none" -> Value.Empty)): Value
    )
    assertEquals(
      Encoder[Map[String, Int]].encode(Map("" -> 1))(out),
      Value.Obj(Map("" -> Value.Int64(1))): Value
    )
    intercept[IllegalArgumentException](Field(null, 1))
    intercept[IllegalArgumentException](FieldKey[Int](""))
    val array = out.array()
    array.result()
    intercept[IllegalStateException](array.result())
  }
}
