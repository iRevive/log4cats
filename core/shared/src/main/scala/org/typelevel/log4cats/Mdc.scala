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

/** Immutable diagnostic context. Values are strings; structured data belongs in Fields. */
final class Mdc private (val values: Map[String, String]) {
  def ++(other: Mdc): Mdc =
    if (other.isEmpty) this else if (isEmpty) other else new Mdc(values ++ other.values)
  def isEmpty: Boolean = values.isEmpty
}

object Mdc {
  val empty: Mdc = new Mdc(Map.empty)
  def apply(entries: (String, String)*): Mdc = from(entries.toMap)
  def from(entries: Map[String, String]): Mdc = {
    entries.foreach { case (name, value) =>
      Field.validateName(name)
      require(value != null, "MDC values cannot be null")
    }
    if (entries.isEmpty) empty else new Mdc(entries)
  }
}
