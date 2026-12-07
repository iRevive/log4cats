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

private[log4cats] trait LoggerKernelCompat[F[_]] extends internal.LoggerKernelLegacy[F] {
  self: LoggerKernel[F] =>

  // Keep the inline overloads more specific than the inherited runtime methods so kernel-typed
  // calls expand the message directly inside the writer callback.

  inline final def trace(inline message: String): F[Unit] =
    log(Level.Trace, LogOptions(), writer => writer.body(message))

  inline final def trace(cause: Throwable)(inline message: String): F[Unit] =
    log(
      Level.Trace,
      LogOptions(),
      writer => {
        writer.body(message)
        writer.cause(cause)
      }
    )

  inline final def debug(inline message: String): F[Unit] =
    log(Level.Debug, LogOptions(), writer => writer.body(message))

  inline final def debug(cause: Throwable)(inline message: String): F[Unit] =
    log(
      Level.Debug,
      LogOptions(),
      writer => {
        writer.body(message)
        writer.cause(cause)
      }
    )

  inline final def info(inline message: String): F[Unit] =
    log(Level.Info, LogOptions(), writer => writer.body(message))

  inline final def info(cause: Throwable)(inline message: String): F[Unit] =
    log(
      Level.Info,
      LogOptions(),
      writer => {
        writer.body(message)
        writer.cause(cause)
      }
    )

  inline final def warn(inline message: String): F[Unit] =
    log(Level.Warn, LogOptions(), writer => writer.body(message))

  inline final def warn(cause: Throwable)(inline message: String): F[Unit] =
    log(
      Level.Warn,
      LogOptions(),
      writer => {
        writer.body(message)
        writer.cause(cause)
      }
    )

  inline final def error(inline message: String): F[Unit] =
    log(Level.Error, LogOptions(), writer => writer.body(message))

  inline final def error(cause: Throwable)(inline message: String): F[Unit] =
    log(
      Level.Error,
      LogOptions(),
      writer => {
        writer.body(message)
        writer.cause(cause)
      }
    )

}
