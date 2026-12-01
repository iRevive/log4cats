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

package org.typelevel.log4cats.value

import scala.collection.immutable

sealed trait Value

object Value {
  case object Empty extends Value
  final case class Text(value: String) extends Value
  final case class Bool(value: Boolean) extends Value
  final case class Int64(value: Long) extends Value
  final case class Decimal(value: BigDecimal) extends Value
  final case class Float64(value: Double) extends Value
  final case class Bytes(value: Vector[Byte]) extends Value
  final case class Arr(value: Vector[Value]) extends Value
  final case class Obj(value: immutable.Map[String, Value]) extends Value
}
