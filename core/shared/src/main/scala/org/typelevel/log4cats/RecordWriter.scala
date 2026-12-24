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

/**
 * A backend-owned writer, valid only during the logging callback. It must not escape the callback
 * or be used concurrently. Callers must not use it after the callback returns or throws.
 *
 * The last message and cause win. Repeated field names use the last value, including bulk writes.
 * An absent message is an empty string. Absent fields and cause are empty. Field values are
 * retained by reference until encoding. A null domain value is passed to its encoder. Backends
 * validate field names and define how invalid inputs are handled. Bulk fields and causes must be
 * nonnull.
 */
sealed trait RecordWriter {
  def message(value: String): Unit
  def field[A](name: String, value: A)(implicit encoder: Encoder[A]): Unit
  def fields(value: Fields): Unit
  def cause(error: Throwable): Unit
}

object RecordWriter {
  private[log4cats] trait Unsealed extends RecordWriter
}
