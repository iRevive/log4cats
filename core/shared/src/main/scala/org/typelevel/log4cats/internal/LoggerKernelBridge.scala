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

import cats.effect.kernel.Sync
import org.typelevel.log4cats._

private[log4cats] object LoggerKernelBridge {
  def toLogger[F[_]](kernel: LoggerKernel[F]): Logger[F] = new Logger[F] {
    def trace(message: => String): F[Unit] =
      kernel.log(Level.Trace, LogOptions(), writer => writer.body(message))
    def trace(t: Throwable)(message: => String): F[Unit] =
      kernel.log(
        Level.Trace,
        LogOptions(),
        writer => {
          writer.body(message)
          if (t != null) writer.cause(t)
        }
      )
    def debug(message: => String): F[Unit] =
      kernel.log(Level.Debug, LogOptions(), writer => writer.body(message))
    def debug(t: Throwable)(message: => String): F[Unit] =
      kernel.log(
        Level.Debug,
        LogOptions(),
        writer => {
          writer.body(message)
          if (t != null) writer.cause(t)
        }
      )
    def info(message: => String): F[Unit] =
      kernel.log(Level.Info, LogOptions(), writer => writer.body(message))
    def info(t: Throwable)(message: => String): F[Unit] =
      kernel.log(
        Level.Info,
        LogOptions(),
        writer => {
          writer.body(message)
          if (t != null) writer.cause(t)
        }
      )
    def warn(message: => String): F[Unit] =
      kernel.log(Level.Warn, LogOptions(), writer => writer.body(message))
    def warn(t: Throwable)(message: => String): F[Unit] =
      kernel.log(
        Level.Warn,
        LogOptions(),
        writer => {
          writer.body(message)
          if (t != null) writer.cause(t)
        }
      )
    def error(message: => String): F[Unit] =
      kernel.log(Level.Error, LogOptions(), writer => writer.body(message))
    def error(t: Throwable)(message: => String): F[Unit] =
      kernel.log(
        Level.Error,
        LogOptions(),
        writer => {
          writer.body(message)
          if (t != null) writer.cause(t)
        }
      )
  }

  def fromLogger[F[_]](
      logger: SelfAwareStructuredLogger[F],
      render: (Body, Fields, Option[String]) => String
  )(implicit F: Sync[F]): LoggerKernel[F] = new LoggerKernel[F] {
    def log(level: Level, options: LogOptions, write: RecordWriter => Unit): F[Unit] =
      F.flatMap(F.defer(enabled(level))) { accept =>
        if (!accept) F.unit
        else
          F.flatMap(F.delay(AccumulatingRecordWriter.capture(write))) { record =>
            dispatch(level, record, options.eventName)
          }
      }

    private def enabled(level: Level): F[Boolean] = level match {
      case Level.Trace => logger.isTraceEnabled
      case Level.Debug => logger.isDebugEnabled
      case Level.Info => logger.isInfoEnabled
      case Level.Warn => logger.isWarnEnabled
      case Level.Error | Level.Fatal => logger.isErrorEnabled
    }

    private def dispatch(level: Level, record: RecordData, name: Option[String]): F[Unit] = {
      lazy val message: String = render(record.body, record.fields, name)
      level match {
        case Level.Trace =>
          record.cause.fold(
            logger.trace(record.mdc.values)(message)
          )(cause => logger.trace(record.mdc.values, cause)(message))
        case Level.Debug =>
          record.cause.fold(
            logger.debug(record.mdc.values)(message)
          )(cause => logger.debug(record.mdc.values, cause)(message))
        case Level.Info =>
          record.cause.fold(
            logger.info(record.mdc.values)(message)
          )(cause => logger.info(record.mdc.values, cause)(message))
        case Level.Warn =>
          record.cause.fold(
            logger.warn(record.mdc.values)(message)
          )(cause => logger.warn(record.mdc.values, cause)(message))
        case Level.Error | Level.Fatal =>
          record.cause.fold(
            logger.error(record.mdc.values)(message)
          )(cause => logger.error(record.mdc.values, cause)(message))
      }
    }
  }
}
