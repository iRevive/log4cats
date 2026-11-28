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
import cats.syntax.all._
import org.slf4j.{Logger => JLogger, MDC}
import org.slf4j.event.{KeyValuePair, Level => JLevel}
import org.typelevel.log4cats.{Fields, Level, LoggerKernel, RecordWriter}
import org.typelevel.log4cats.context.ContextSource
import org.typelevel.log4cats.encoding.FieldSink
import org.typelevel.log4cats.internal.AccumulatingRecordWriter

private[slf4j] final class DirectLogger[F[_]](
    native: JLogger,
    source: ContextSource[F]
)(implicit F: Sync[F])
    extends LoggerKernel[F] {
  def log(level: Level, eventName: Option[String], write: RecordWriter => Unit): F[Unit] =
    F.defer(source.current).flatMap { ambient =>
      F.delay {
        withMdc(ambient.mdc.values) {
          if (native.isEnabledForLevel(severity(level))) {
            val record = AccumulatingRecordWriter.capture(write)
            withMdc(ambient.mdc.values ++ record.mdc.values) {
              val encodedBody = record.body.encode(Slf4jEncoding.native)
              emit(
                level,
                eventName,
                if (encodedBody == null) "" else encodedBody.toString,
                ambient.fields ++ record.fields,
                record.cause
              )
            }
          }
        }
      }
    }

  def isEnabled(level: Level, mdc: Map[String, String]): F[Boolean] =
    F.defer(source.current).flatMap { ambient =>
      F.delay(withMdc(ambient.mdc.values ++ mdc)(native.isEnabledForLevel(severity(level))))
    }

  // Legacy callers already supplied their MDC. Check with that MDC before evaluating the message;
  // putting it in the SAM callback would lose events enabled by a per-call MDC filter.
  def logLegacy(level: Level, mdc: Map[String, String], cause: Option[Throwable])(
      message: => String
  ): F[Unit] =
    F.defer(source.current).flatMap { ambient =>
      F.delay {
        withMdc(ambient.mdc.values ++ mdc) {
          if (native.isEnabledForLevel(severity(level)))
            emit(level, None, message, ambient.fields, cause)
        }
      }
    }

  private def emit(
      level: Level,
      eventName: Option[String],
      message: String,
      fields: Fields,
      cause: Option[Throwable]
  ): Unit = {
    // Finish encoding before beginning native emission. An encoder failure emits no partial record.
    val encoded = Vector.newBuilder[KeyValuePair]
    val selected = eventName.fold(fields)(_ => fields.filterNames(_ != "event.name"))
    selected.writeTo(
      Slf4jEncoding.native,
      new FieldSink[AnyRef] {
        def put(name: String, value: AnyRef): Unit = {
          encoded += new KeyValuePair(name, value)
          ()
        }
      }
    )
    val values = encoded.result()
    val builder = native.atLevel(severity(level)).setMessage(message)
    values.foreach(field => builder.addKeyValue(field.key, field.value))
    eventName.foreach(name => builder.addKeyValue("event.name", name))
    cause.foreach(builder.setCause)
    builder.log()
  }

  private def withMdc[A](fields: Map[String, String])(use: => A): A = {
    val previous = MDC.getCopyOfContextMap
    try {
      val installed = new java.util.HashMap[String, String]()
      fields.foreach { case (name, value) => installed.put(name, value) }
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
