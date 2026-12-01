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

import org.typelevel.log4cats.RecordWriter

private final class AccumulatingRecordWriter extends RecordWriter {
  private var open = true
  private var currentBody = ""
  private var currentCause: Option[Throwable] = None
  private var currentMdc = Map.empty[String, String]

  def body(message: String): Unit = {
    checkOpen()
    currentBody = message
  }

  def cause(error: Throwable): Unit = {
    checkOpen()
    require(error != null, "cause cannot be null")
    currentCause = Some(error)
  }

  def mdc(name: String, value: String): Unit = {
    checkOpen()
    currentMdc = currentMdc.updated(name, value)
  }

  private def checkOpen(): Unit =
    if (!open) throw new IllegalStateException("record writer is sealed")

  def finish(): RecordData = {
    checkOpen()
    open = false
    RecordData(currentBody, currentCause, currentMdc)
  }

  def close(): Unit = open = false
}

private[log4cats] object AccumulatingRecordWriter {
  def capture(write: RecordWriter => Unit): RecordData = {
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
