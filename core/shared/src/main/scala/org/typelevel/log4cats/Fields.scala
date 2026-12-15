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

import org.typelevel.log4cats.encoding.{FieldSink, ValueEncoding}

/** Named, unencoded values. Duplicate names use the last value; field order is unspecified. */
final class Fields private (private val entries: Map[String, Field]) {
  def ++(other: Fields): Fields =
    if (other.isEmpty) this else if (isEmpty) other else new Fields(entries ++ other.entries)

  def isEmpty: Boolean = entries.isEmpty

  /** Encodes the fields as an object. */
  def encode[V](target: ValueEncoding[V]): V = {
    val builder = target.obj()
    writeTo(
      target,
      new FieldSink[V] {
        def put(name: String, value: V): Unit = builder.put(name, value)
      }
    )
    builder.result()
  }

  /** Encodes each field directly into a destination's named attributes. */
  def writeTo[V](target: ValueEncoding[V], sink: FieldSink[V]): Unit =
    entries.foreach { case (name, field) => sink.put(name, field.encode(target)) }
}

object Fields {
  val empty: Fields = new Fields(Map.empty)

  def apply(fields: Field*): Fields =
    if (fields.isEmpty) empty
    else new Fields(fields.iterator.map(field => field.name -> field).toMap)
}
