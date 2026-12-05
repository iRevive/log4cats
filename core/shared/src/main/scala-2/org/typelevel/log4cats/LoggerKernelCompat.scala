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

/** Scala 2 uses ordinary lazy helpers; Scala 3 provides inline message expansion. */
private[log4cats] trait LoggerKernelCompat[F[_]] {
  self: LoggerKernel[F] =>

  final def trace(message: => String): F[Unit] =
    log(Level.Trace, LogOptions(), writer => writer.body(message))

  final def trace(message: => String, cause: Throwable): F[Unit] =
    log(
      Level.Trace,
      LogOptions(),
      writer => {
        writer.body(message)
        writer.cause(cause)
      }
    )

  final def debug(message: => String): F[Unit] =
    log(Level.Debug, LogOptions(), writer => writer.body(message))

  final def debug(message: => String, cause: Throwable): F[Unit] =
    log(
      Level.Debug,
      LogOptions(),
      writer => {
        writer.body(message)
        writer.cause(cause)
      }
    )

  final def info(message: => String): F[Unit] =
    log(Level.Info, LogOptions(), writer => writer.body(message))

  final def info(message: => String, cause: Throwable): F[Unit] =
    log(
      Level.Info,
      LogOptions(),
      writer => {
        writer.body(message)
        writer.cause(cause)
      }
    )

  final def warn(message: => String): F[Unit] =
    log(Level.Warn, LogOptions(), writer => writer.body(message))

  final def warn(message: => String, cause: Throwable): F[Unit] =
    log(
      Level.Warn,
      LogOptions(),
      writer => {
        writer.body(message)
        writer.cause(cause)
      }
    )

  final def error(message: => String): F[Unit] =
    log(Level.Error, LogOptions(), writer => writer.body(message))

  final def error(message: => String, cause: Throwable): F[Unit] =
    log(
      Level.Error,
      LogOptions(),
      writer => {
        writer.body(message)
        writer.cause(cause)
      }
    )
}
