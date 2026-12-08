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

private[log4cats] trait LoggerKernelMacro[F[_]] {
  self: LoggerKernel[F] =>

  final def logEvent(level: Level)(event: => Event): F[Unit] =
    log(level, LogOptions(), writer => event.writeTo(writer))

  final def logEvent(level: Level, eventName: Option[String])(
      event: => Event
  ): F[Unit] =
    log(level, LogOptions(eventName), writer => event.writeTo(writer))

  final def trace(message: => String): F[Unit] =
    log(Level.Trace, LogOptions(), writer => writer.body[String](message)(Encoder.stringEncoder))

  final def trace(message: => String, cause: Throwable): F[Unit] =
    log(
      Level.Trace,
      LogOptions(),
      writer => {
        writer.body[String](message)(Encoder.stringEncoder)
        writer.cause(cause)
      }
    )

  final def debug(message: => String): F[Unit] =
    log(Level.Debug, LogOptions(), writer => writer.body[String](message)(Encoder.stringEncoder))

  final def debug(message: => String, cause: Throwable): F[Unit] =
    log(
      Level.Debug,
      LogOptions(),
      writer => {
        writer.body[String](message)(Encoder.stringEncoder)
        writer.cause(cause)
      }
    )

  final def info(message: => String): F[Unit] =
    log(Level.Info, LogOptions(), writer => writer.body[String](message)(Encoder.stringEncoder))

  final def info(message: => String, cause: Throwable): F[Unit] =
    log(
      Level.Info,
      LogOptions(),
      writer => {
        writer.body[String](message)(Encoder.stringEncoder)
        writer.cause(cause)
      }
    )

  final def warn(message: => String): F[Unit] =
    log(Level.Warn, LogOptions(), writer => writer.body[String](message)(Encoder.stringEncoder))

  final def warn(message: => String, cause: Throwable): F[Unit] =
    log(
      Level.Warn,
      LogOptions(),
      writer => {
        writer.body[String](message)(Encoder.stringEncoder)
        writer.cause(cause)
      }
    )

  final def error(message: => String): F[Unit] =
    log(Level.Error, LogOptions(), writer => writer.body[String](message)(Encoder.stringEncoder))

  final def error(message: => String, cause: Throwable): F[Unit] =
    log(
      Level.Error,
      LogOptions(),
      writer => {
        writer.body[String](message)(Encoder.stringEncoder)
        writer.cause(cause)
      }
    )

  final def traceEvent(event: => Event): F[Unit] =
    logEvent(Level.Trace)(event)

  final def traceEvent(name: String)(event: => Event): F[Unit] =
    log(Level.Trace, LogOptions(Some(name)), writer => event.writeTo(writer))

  final def debugEvent(event: => Event): F[Unit] =
    logEvent(Level.Debug)(event)

  final def debugEvent(name: String)(event: => Event): F[Unit] =
    log(Level.Debug, LogOptions(Some(name)), writer => event.writeTo(writer))

  final def infoEvent(event: => Event): F[Unit] =
    logEvent(Level.Info)(event)

  final def infoEvent(name: String)(event: => Event): F[Unit] =
    log(Level.Info, LogOptions(Some(name)), writer => event.writeTo(writer))

  final def warnEvent(event: => Event): F[Unit] =
    logEvent(Level.Warn)(event)

  final def warnEvent(name: String)(event: => Event): F[Unit] =
    log(Level.Warn, LogOptions(Some(name)), writer => event.writeTo(writer))

  final def errorEvent(event: => Event): F[Unit] =
    logEvent(Level.Error)(event)

  final def errorEvent(name: String)(event: => Event): F[Unit] =
    log(Level.Error, LogOptions(Some(name)), writer => event.writeTo(writer))

}
