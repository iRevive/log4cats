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
import org.typelevel.log4cats.internal.AccumulatingRecordWriter

/**
 * A backend-owned record builder, valid only while the logging callback runs.
 *
 * The last body and cause win. Repeated field names and MDC names use their last value,
 * independently in each channel. Domain values are retained by reference until the backend encodes
 * the record.
 */
trait RecordWriter {

  def body[A](value: A)(implicit encoder: Encoder[A]): Unit
  def body(value: Body): Unit
  def field[A](name: String, value: A)(implicit encoder: Encoder[A]): Unit
  def fields(value: Fields): Unit

  def mdc(name: String, value: String): Unit
  def mdc(value: Mdc): Unit

  def cause(error: Throwable): Unit
}

object RecordWriter {

  /**
   * Collect the callback synchronously once without encoding. Last writes win within each channel.
   * Missing values are empty, with no cause. The writer is sealed after success or failure, and
   * callback errors propagate unchanged.
   *
   * Suspend capture in the logging effect after enablement. Values are retained by reference;
   * ambient context and metadata are handled separately.
   */
  def capture(write: RecordWriter => Unit): Record = AccumulatingRecordWriter.capture(write)
}
