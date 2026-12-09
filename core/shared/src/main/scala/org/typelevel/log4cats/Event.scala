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

import org.typelevel.log4cats.encoding.Encoder

/** Immutable event description. Domain values are retained by reference until interpretation. */
final class Event private (
    private val eventBody: Option[Body],
    val fields: Fields,
    val cause: Option[Throwable]
) {
  def withField[A](name: String, value: A)(implicit encoder: Encoder[A]): Event =
    new Event(eventBody, fields ++ Fields(Field(name, value)), cause)

  def withFields(other: Fields): Event = new Event(eventBody, fields ++ other, cause)

  def withCause(error: Throwable): Event = {
    require(error != null, "cause cannot be null")
    new Event(eventBody, fields, Some(error))
  }

  def writeTo(writer: RecordWriter): Unit = {
    eventBody.foreach(body => writer.body(body))
    writer.fields(fields)
    cause.foreach(writer.cause)
  }
}

object Event {
  def empty: Event = new Event(None, Fields.empty, None)

  def body[A](value: A)(implicit encoder: Encoder[A]): Event =
    new Event(Some(Body(value)), Fields.empty, None)

  def message(value: String): Event = body(value)

  def exception(error: Throwable): Event = {
    require(error != null, "cause cannot be null")
    new Event(None, Fields.empty, Some(error))
  }
}
