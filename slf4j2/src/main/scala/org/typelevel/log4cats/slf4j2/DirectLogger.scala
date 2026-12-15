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

package org.typelevel.log4cats.slf4j2

import cats.effect.Sync
import org.slf4j.{Logger, MDC, Marker}
import org.slf4j.event.{Level => JLevel}
import org.slf4j.spi.LoggingEventBuilder
import org.typelevel.log4cats.{Field, Fields, Level, LogOptions, LoggerKernel, Mdc, RecordWriter}
import org.typelevel.log4cats.encoding.{Encoder, FieldSink}

private[slf4j2] final class DirectLogger[F[_]: Sync](
    native: Logger,
    config: Slf4j.Config
) extends LoggerKernel[F] {

  override def log(level: Level, options: LogOptions, write: RecordWriter => Unit): F[Unit] =
    Sync[F].suspend(config.syncType) {
      val marker = options.attachments.lookup(Slf4j.MarkerKey)
      config.enablement match {
        case Slf4j.Enablement.MdcAware =>
          withMdc(options.mdc) {
            if (isEnabled(level, marker)) emit(level, marker, write)
          }
        case Slf4j.Enablement.Native =>
          if (isEnabled(level, marker))
            withMdc(options.mdc)(emit(level, marker, write))
      }
    }

  private def emit(
      level: Level,
      marker: Option[Marker],
      write: RecordWriter => Unit
  ): Unit = {
    // atLevel checks without the marker and can reject a marker-enabled call.
    val builder = native.makeLoggingEventBuilder(severity(level))
    builder.setMessage("")
    marker.foreach(builder.addMarker)
    val writer = new BuilderWriter(builder)
    write(writer)
    writer.log()
  }

  def isEnabled(level: Level, mdc: Map[String, String]): F[Boolean] =
    Sync[F].suspend(config.syncType)(withMdc(Mdc.from(mdc))(isEnabled(level, None)))

  def logLegacy(
      level: Level,
      mdc: Map[String, String],
      cause: Option[Throwable]
  )(message: => String): F[Unit] =
    Sync[F].suspend(config.syncType) {
      withMdc(Mdc.from(mdc)) {
        if (isEnabled(level, None))
          emit(
            level,
            None,
            writer => {
              writer.message(message)
              cause.foreach(writer.cause)
            }
          )
      }
    }

  private def isEnabled(level: Level, marker: Option[Marker]): Boolean = marker match {
    case None =>
      native.isEnabledForLevel(severity(level))

    case Some(value) =>
      level match {
        case Level.Trace => native.isTraceEnabled(value)
        case Level.Debug => native.isDebugEnabled(value)
        case Level.Info => native.isInfoEnabled(value)
        case Level.Warn => native.isWarnEnabled(value)
        case Level.Error => native.isErrorEnabled(value)
      }
  }

  private def withMdc[A](mdc: Mdc)(use: => A): A = {
    val previous = MDC.getCopyOfContextMap
    try {
      config.mdcPolicy match {
        case Slf4j.MdcPolicy.Isolate =>
          val installed = new java.util.HashMap[String, String]()
          mdc.values.foreach { case (name, value) => installed.put(name, value) }
          MDC.setContextMap(installed)
        case Slf4j.MdcPolicy.Overlay =>
          mdc.values.foreach { case (name, value) => MDC.put(name, value) }
      }
      use
    } finally
      if (previous == null) MDC.clear() else MDC.setContextMap(previous)
  }

  private final class BuilderWriter(builder: LoggingEventBuilder)
      extends RecordWriter.Unsealed
      with FieldSink[AnyRef] {
    private var currentFields: Fields = Fields.empty

    override def message(value: String): Unit = {
      builder.setMessage(value)
      ()
    }

    override def cause(error: Throwable): Unit = {
      builder.setCause(error)
      ()
    }

    override def field[A](name: String, value: A)(implicit encoder: Encoder[A]): Unit =
      fields(Fields(Field(name, value)))

    override def fields(value: Fields): Unit = currentFields = currentFields ++ value

    override def put(name: String, value: AnyRef): Unit = {
      builder.addKeyValue(name, value)
      ()
    }

    def log(): Unit = {
      currentFields.writeTo(Slf4jEncoding.native, this)
      builder.log()
    }
  }

  private def severity(level: Level): JLevel = level match {
    case Level.Trace => JLevel.TRACE
    case Level.Debug => JLevel.DEBUG
    case Level.Info => JLevel.INFO
    case Level.Warn => JLevel.WARN
    case Level.Error => JLevel.ERROR
  }
}
