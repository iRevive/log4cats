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
import org.typelevel.log4cats.context.{ContextSource, LogContext}
import org.slf4j.{Logger, MDC, Marker}
import org.slf4j.event.{KeyValuePair, Level => JLevel}
import org.typelevel.log4cats.{Body, Fields, Level, LogOptions, LoggerKernel, Mdc, RecordWriter}
import org.typelevel.log4cats.internal.AccumulatingRecordWriter
import org.typelevel.log4cats.encoding.FieldSink
import java.util.HashMap

private[slf4j] final class DirectLogger[F[_]](
    native: Logger,
    context: ContextSource[F],
    enablement: Slf4j.Enablement = Slf4j.Enablement.MdcAware,
    mdcPolicy: Slf4j.MdcPolicy = Slf4j.MdcPolicy.Isolate
)(implicit F: Sync[F])
    extends LoggerKernel[F] {
  def log(level: Level, options: LogOptions, write: RecordWriter => Unit): F[Unit] = {
    val eventName = options.eventName
    val marker = Slf4j.markerFrom(options.attachments)
    val accepted = enablement match {
      case Slf4j.Enablement.Native =>
        (if (options.mdc.isEmpty) nativeCheck(level, marker)
         else F.delay(withMdc(options.mdc.values)(isEnabled(level, marker)))).flatMap {
          case false => F.pure(Option.empty[LogContext])
          case true => F.defer(context.current).map(data => Some(data): Option[LogContext])
        }
      case Slf4j.Enablement.MdcAware =>
        F.defer(context.current).flatMap { data =>
          accepts(level, data.mdc ++ options.mdc, marker)
            .map(enabled => if (enabled) Some(data) else None)
        }
    }
    accepted.flatMap {
      case None => F.unit
      case Some(ambient) =>
        F.delay(AccumulatingRecordWriter.capture(write)).flatMap { record =>
          prepare(
            level,
            eventName,
            record.body,
            ambient.fields ++ record.fields,
            record.cause,
            ambient.mdc ++ options.mdc,
            marker
          ).flatten
        }
    }
  }

  // The legacy contract keeps MDC-aware queries and per-call checks, even with Native kernel checks.
  def isEnabled(level: Level, mdc: Map[String, String]): F[Boolean] =
    F.defer(context.current).flatMap { ambient =>
      F.delay(withMdc(ambient.mdc.values ++ mdc)(isEnabled(level, None)))
    }

  def logLegacy(level: Level, mdc: Map[String, String], cause: Option[Throwable])(
      message: => String
  ): F[Unit] =
    F.defer(context.current).flatMap { ambient =>
      F.delay {
        val effective = ambient.mdc.values ++ mdc
        withMdc(effective) {
          if (isEnabled(level, None))
            emitNow(
              level,
              None,
              message,
              encodeFields(ambient.fields, None),
              cause,
              effective,
              None
            )
        }
      }
    }

  private def accepts(
      level: Level,
      mdc: Mdc,
      marker: Option[Marker]
  ): F[Boolean] = enablement match {
    case Slf4j.Enablement.Native => nativeCheck(level, marker)
    case Slf4j.Enablement.MdcAware =>
      F.delay(withMdc(mdc.values)(isEnabled(level, marker)))
  }

  private def nativeCheck(level: Level, marker: Option[Marker]): F[Boolean] =
    F.delay(isEnabled(level, marker))

  private def isEnabled(level: Level, marker: Option[Marker]): Boolean = marker match {
    case None => native.isEnabledForLevel(severity(level))
    case Some(value) =>
      level match {
        case Level.Trace => native.isTraceEnabled(value)
        case Level.Debug => native.isDebugEnabled(value)
        case Level.Info => native.isInfoEnabled(value)
        case Level.Warn => native.isWarnEnabled(value)
        case Level.Error => native.isErrorEnabled(value)
      }
  }

  private def prepare(
      level: Level,
      eventName: Option[String],
      body: Body,
      fields: Fields,
      cause: Option[Throwable],
      mdc: Mdc,
      marker: Option[Marker]
  ): F[F[Unit]] = F.delay {
    val message = renderBody(body.encode(Slf4jEncoding.native))
    emitPrepared(level, eventName, message, encodeFields(fields, eventName), cause, mdc, marker)
  }

  private def encodeFields(fields: Fields, eventName: Option[String]): Vector[KeyValuePair] = {
    val values = Vector.newBuilder[KeyValuePair]
    val selected = eventName.fold(fields)(_ => fields.filterNames(_ != "event.name"))
    selected.writeTo(
      Slf4jEncoding.native,
      new FieldSink[AnyRef] {
        def put(name: String, value: AnyRef): Unit = {
          values += new KeyValuePair(name, value)
          ()
        }
      }
    )
    values.result()
  }

  private def emitPrepared(
      level: Level,
      eventName: Option[String],
      message: String,
      fields: Vector[KeyValuePair],
      cause: Option[Throwable],
      mdc: Mdc,
      marker: Option[Marker]
  ): F[Unit] = F.delay(emitNow(level, eventName, message, fields, cause, mdc.values, marker))

  private def emitNow(
      level: Level,
      eventName: Option[String],
      message: String,
      fields: Vector[KeyValuePair],
      cause: Option[Throwable],
      mdc: Map[String, String],
      marker: Option[Marker]
  ): Unit = {
    withMdc(mdc) {
      // Builders and MDC installation stay within one synchronous emission, including marker-aware checks.
      // atLevel performs a marker-free check and could discard marker-accepted events.
      if (marker.isEmpty || isEnabled(level, marker)) {
        val builder = (if (marker.isDefined) native.makeLoggingEventBuilder(severity(level))
                       else native.atLevel(severity(level))).setMessage(message)
        marker.foreach(value => builder.addMarker(value))
        fields.foreach(field => builder.addKeyValue(field.key, field.value))
        eventName.foreach(name => builder.addKeyValue("event.name", name))
        cause.foreach(error => builder.setCause(error))
        builder.log()
      }
    }
  }

  private def withMdc[A](fields: Map[String, String])(use: => A): A = {
    val previous = MDC.getCopyOfContextMap
    try {
      mdcPolicy match {
        case Slf4j.MdcPolicy.Isolate =>
          val installed = new HashMap[String, String]()
          fields.foreach { case (name, value) => installed.put(name, value) }
          MDC.setContextMap(installed)
        case Slf4j.MdcPolicy.Overlay => fields.foreach { case (key, value) => MDC.put(key, value) }
      }
      use
    } finally
      if (previous == null) MDC.clear() else MDC.setContextMap(previous)
  }

  private def renderBody(value: AnyRef): String = if (value == null) "" else value.toString

  private def severity(level: Level): JLevel = level match {
    case Level.Trace => JLevel.TRACE
    case Level.Debug => JLevel.DEBUG
    case Level.Info => JLevel.INFO
    case Level.Warn => JLevel.WARN
    case Level.Error => JLevel.ERROR
  }
}
