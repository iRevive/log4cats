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
import org.typelevel.log4cats._
import org.typelevel.log4cats.encoding.{Encoder, FieldSink, ValueEncoding}

final class PayloadSuite extends FunSuite {
  import KernelTestSupport._

  test("field construction defers encoding and retain domain values by reference") {
    val value = new StringBuilder("first")
    var encodings = 0
    implicit val encoder: Encoder[StringBuilder] = new Encoder[StringBuilder] {
      def encode[V](value: StringBuilder)(target: ValueEncoding[V]): V = {
        encodings += 1
        target.text(value.toString)
      }
    }
    val field = Field("value", value)
    assertEquals(encodings, 0)
    value.append(" second")
    assertEquals(field.encode(TextEncoding), "text:first second")
    assertEquals(encodings, 1)
  }

  test("field accumulation uses the last value without encoding overwritten values") {
    implicit val failing: Encoder[Unit] = new Encoder[Unit] {
      def encode[V](value: Unit)(target: ValueEncoding[V]): V =
        throw new AssertionError("overwritten")
    }
    val fields = Fields(Field("count", ()), Field("count", 1)) ++
      Fields(Field("count", 2), Field("label", "two"))
    assertEquals(fields.encode(TextEncoding), "object((count,int64:2),(label,text:two))")
    var attributes = Map.empty[String, String]
    fields.writeTo(
      TextEncoding,
      new FieldSink[String] {
        def put(name: String, value: String): Unit = attributes = attributes.updated(name, value)
      }
    )
    assertEquals(attributes, Map("count" -> "int64:2", "label" -> "text:two"))
    assertEquals((Fields.empty ++ fields).encode(TextEncoding), fields.encode(TextEncoding))
    assertEquals((fields ++ Fields.empty).encode(TextEncoding), fields.encode(TextEncoding))
    assert(Fields.empty.isEmpty)
  }

  test("MDC merging preserves other keys and uses right-hand values for duplicates") {
    val mdc = Mdc("request.id" -> "old", "same" -> "mdc") ++ Mdc("request.id" -> "new")
    assertEquals(mdc.values, Map("request.id" -> "new", "same" -> "mdc"))
    assertEquals((Mdc.empty ++ mdc).values, mdc.values)
    assertEquals((mdc ++ Mdc.empty).values, mdc.values)
  }

  test("field and MDC names and values reach the backend without validation") {
    val fields = Fields(Field("", 1), Field(null, 2))
    var attributes = Map.empty[String, String]
    fields.writeTo(
      TextEncoding,
      new FieldSink[String] {
        def put(name: String, value: String): Unit = attributes = attributes.updated(name, value)
      }
    )
    assertEquals(attributes, Map("" -> "int64:1", null.asInstanceOf[String] -> "int64:2"))
    val mdc = Mdc("" -> "empty name", null.asInstanceOf[String] -> "null name", "value" -> null)
    assertEquals(mdc.values.get(""), Some("empty name"))
    assertEquals(mdc.values.get(null), Some("null name"))
    assertEquals(mdc.values.get("value"), Some(null))
  }

  test("null domain values and encoding failures are passed to the encoder") {
    val failure = new IllegalStateException("null domain value")
    implicit val encoder: Encoder[String] = new Encoder[String] {
      def encode[V](value: String)(target: ValueEncoding[V]): V =
        if (value == null) throw failure else target.text(value)
    }
    val field = Field("null", null.asInstanceOf[String])
    assert(intercept[IllegalStateException](field.encode(TextEncoding)) eq failure)
  }
}
