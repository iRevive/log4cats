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

package org.typelevel.log4cats.internal

import org.typelevel.log4cats.encoding.Encoder
import org.typelevel.log4cats.{Body, Field, Fields, Mdc, Record, RecordWriter}
import scala.collection.mutable

private final class AccumulatingRecordWriter extends RecordWriter {
  private var currentMdc: Mdc = Mdc.empty
  private var open = true
  private var currentBody: Option[Body] = None
  private val pendingFields = mutable.LinkedHashMap.empty[String, Field]
  private var currentCause: Option[Throwable] = None

  def body[A](value: A)(implicit encoder: Encoder[A]): Unit = body(Body(value))

  def body(value: Body): Unit = {
    checkOpen()
    currentBody = Some(value)
  }

  def field[A](name: String, value: A)(implicit encoder: Encoder[A]): Unit = {
    checkOpen()
    val next = Field(name, value)
    pendingFields.remove(next.name)
    pendingFields.update(next.name, next)
  }

  def fields(value: Fields): Unit = {
    checkOpen()
    value.values.foreach { next =>
      pendingFields.remove(next.name)
      pendingFields.update(next.name, next)
    }
  }

  def mdc(name: String, value: String): Unit = {
    checkOpen()
    mdc(Mdc(name -> value))
  }

  def mdc(value: Mdc): Unit = {
    checkOpen()
    currentMdc = currentMdc ++ value
  }

  def cause(error: Throwable): Unit = {
    checkOpen()
    require(error != null, "cause cannot be null")
    currentCause = Some(error)
  }

  private def checkOpen(): Unit =
    if (!open) throw new IllegalStateException("record writer is sealed")

  def finish(): Record = {
    checkOpen()
    open = false
    new Record(
      body = currentBody.getOrElse(Body.empty),
      fields = Fields.from(pendingFields.values.toVector),
      mdc = currentMdc,
      cause = currentCause
    )
  }

  def close(): Unit = open = false
}

private[log4cats] object AccumulatingRecordWriter {

  def capture(write: RecordWriter => Unit): Record = {
    val writer = new AccumulatingRecordWriter
    try {
      write(writer)
      writer.finish()
    } catch {
      case error: Throwable =>
        writer.close()
        throw error
    }
  }
}
