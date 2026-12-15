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

import org.typelevel.log4cats.encoding.{Encoder, ValueEncoding}

/** A named value packaged with its encoder. Backends define name restrictions. */
sealed trait Field {
  def name: String
  def encode[V](out: ValueEncoding[V]): V
}

object Field {
  def apply[A](fieldName: String, value: A)(implicit encoder: Encoder[A]): Field =
    new Encoded(fieldName, value, encoder)

  private final class Encoded[A](val name: String, value: A, encoder: Encoder[A]) extends Field {
    def encode[V](out: ValueEncoding[V]): V = encoder.encode(value)(out)
  }
}
