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

package org.typelevel.log4cats.slf4j

import cats.effect.Sync
import org.slf4j.{Logger, MDC, Marker}
import org.slf4j.event.{Level => JLevel}
import org.typelevel.log4cats.{Level, LogOptions, LoggerKernel, RecordWriter}
import org.typelevel.log4cats.internal.AccumulatingRecordWriter

private[slf4j] final class DirectLogger[F[_]](native: Logger)(implicit F: Sync[F])
    extends LoggerKernel[F] {
  def log(level: Level, options: LogOptions, write: RecordWriter => Unit): F[Unit] =
    F.delay {
      val marker = Slf4j.markerFrom(options.attachments)
      if (enabled(level, marker)) {
        val record = AccumulatingRecordWriter.capture(write)
        withMdc(record.mdc) {
          if (enabled(level, marker))
            emit(level, record.body, record.cause, options.eventName, marker)
        }
      }
    }

  // Legacy checks can see default and per-call MDC before evaluating a message.
  def isEnabled(level: Level, mdc: Map[String, String]): F[Boolean] =
    F.delay(withMdc(mdc)(enabled(level)))

  def logLegacy(level: Level, mdc: Map[String, String], cause: Option[Throwable])(
      message: => String
  ): F[Unit] =
    F.delay {
      withMdc(mdc) {
        if (enabled(level)) emit(level, message, cause)
      }
    }

  private def enabled(level: Level): Boolean = enabled(level, None)

  private def enabled(level: Level, marker: Option[Marker]): Boolean = marker match {
    case None => native.isEnabledForLevel(severity(level))
    case Some(value) =>
      level match {
        case Level.Trace => native.isTraceEnabled(value)
        case Level.Debug => native.isDebugEnabled(value)
        case Level.Info => native.isInfoEnabled(value)
        case Level.Warn => native.isWarnEnabled(value)
        case Level.Error | Level.Fatal => native.isErrorEnabled(value)
      }
  }

  private def emit(
      level: Level,
      message: String,
      cause: Option[Throwable],
      eventName: Option[String] = None,
      marker: Option[Marker] = None
  ): Unit = {
    val builder = (if (marker.isDefined) native.makeLoggingEventBuilder(severity(level))
                   else native.atLevel(severity(level))).setMessage(message)
    marker.foreach(builder.addMarker)
    eventName.foreach(name => builder.addKeyValue("event.name", name))
    cause.foreach(builder.setCause)
    builder.log()
  }

  private def withMdc[A](entries: Map[String, String])(use: => A): A = {
    val previous = MDC.getCopyOfContextMap
    try {
      val installed = new java.util.HashMap[String, String]()
      entries.foreach { case (name, value) => installed.put(name, value) }
      MDC.setContextMap(installed)
      use
    } finally
      if (previous == null) MDC.clear() else MDC.setContextMap(previous)
  }

  private def severity(level: Level): JLevel = level match {
    case Level.Trace => JLevel.TRACE
    case Level.Debug => JLevel.DEBUG
    case Level.Info => JLevel.INFO
    case Level.Warn => JLevel.WARN
    case Level.Error | Level.Fatal => JLevel.ERROR
  }
}
