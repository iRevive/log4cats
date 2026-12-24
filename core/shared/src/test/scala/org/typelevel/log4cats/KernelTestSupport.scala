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
import org.typelevel.log4cats.encoding.{ArrayBuilder, Encoder, ObjectBuilder, ValueEncoding}

object KernelTestSupport {
  object TextEncoding extends ValueEncoding[String] {
    def empty: String = "empty"
    def text(value: String): String = s"text:$value"
    def boolean(value: Boolean): String = s"boolean:$value"
    def int64(value: Long): String = s"int64:$value"
    def float64(value: Double): String = s"float64:$value"
    def decimal(value: BigDecimal): String = s"decimal:$value"
    def bytes(value: Array[Byte]): String = s"bytes:${value.toVector}"
    def obj(): ObjectBuilder[String] = new ObjectBuilder[String] {
      private var entries = Map.empty[String, String]
      def put(name: String, value: String): Unit = entries = entries.updated(name, value)
      def result(): String = entries.toVector.sortBy(_._1).mkString("object(", ",", ")")
    }
    def array(): ArrayBuilder[String] = new ArrayBuilder[String] {
      private val entries = Vector.newBuilder[String]
      def add(value: String): Unit = { entries += value; () }
      def result(): String = entries.result().mkString("array(", ",", ")")
    }
  }

  class TestWriter extends RecordWriter.Unsealed {
    var currentMessage: String = ""
    var currentFields: Fields = Fields.empty
    var currentCause: Option[Throwable] = None

    def message(value: String): Unit = currentMessage = value
    def field[A](name: String, value: A)(implicit encoder: Encoder[A]): Unit =
      fields(Fields(Field(name, value)))
    def fields(value: Fields): Unit = currentFields = currentFields ++ value
    def cause(error: Throwable): Unit = currentCause = Some(error)
  }

  case class Emitted(level: Level, options: LogOptions, writer: TestWriter)

  class TestKernel(enabled: () => Boolean = () => true) extends LoggerKernel[IO] {
    var emitted: Vector[Emitted] = Vector.empty
    def log(level: Level, options: LogOptions, write: RecordWriter => Unit): IO[Unit] = IO {
      if (enabled()) {
        val writer = new TestWriter
        write(writer)
        emitted :+= Emitted(level, options, writer)
      }
    }
  }
}
