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

import org.typelevel.log4cats.{Level, LogOptions, Logger, LoggerKernel}

/** Runtime implementations for calls through the released Logger interface. */
private[log4cats] trait LoggerKernelLegacy[F[_]] extends Logger[F] {
  self: LoggerKernel[F] =>

  override def trace(message: => String): F[Unit] =
    log(Level.Trace, LogOptions(), writer => writer.body(message))
  override def trace(t: Throwable)(message: => String): F[Unit] =
    log(
      Level.Trace,
      LogOptions(),
      writer => {
        writer.body(message)
        if (t != null) writer.cause(t)
      }
    )

  override def debug(message: => String): F[Unit] =
    log(Level.Debug, LogOptions(), writer => writer.body(message))
  override def debug(t: Throwable)(message: => String): F[Unit] =
    log(
      Level.Debug,
      LogOptions(),
      writer => {
        writer.body(message)
        if (t != null) writer.cause(t)
      }
    )

  override def info(message: => String): F[Unit] =
    log(Level.Info, LogOptions(), writer => writer.body(message))
  override def info(t: Throwable)(message: => String): F[Unit] =
    log(
      Level.Info,
      LogOptions(),
      writer => {
        writer.body(message)
        if (t != null) writer.cause(t)
      }
    )

  override def warn(message: => String): F[Unit] =
    log(Level.Warn, LogOptions(), writer => writer.body(message))
  override def warn(t: Throwable)(message: => String): F[Unit] =
    log(
      Level.Warn,
      LogOptions(),
      writer => {
        writer.body(message)
        if (t != null) writer.cause(t)
      }
    )

  override def error(message: => String): F[Unit] =
    log(Level.Error, LogOptions(), writer => writer.body(message))
  override def error(t: Throwable)(message: => String): F[Unit] =
    log(
      Level.Error,
      LogOptions(),
      writer => {
        writer.body(message)
        if (t != null) writer.cause(t)
      }
    )
}
