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

import cats.~>

/**
 * A logger implemented through one emission method.
 *
 * For deferred effects, implementations suspend `write` until execution. Early rejection skips the
 * callback; each accepted execution invokes it once per destination. Later filtering or delivery
 * failure may still prevent emission. Callback and encoder failures propagate through the logging
 * effect. Encoders need not run exactly once.
 *
 * The inherited message methods defer message evaluation inside `write`. `withModifiedString`
 * returns a `Logger` view that modifies messages.
 */
trait LoggerKernel[F[_]] extends Logger[F] {
  def log(level: Level, options: LogOptions, write: RecordWriter => Unit): F[Unit]

  override def mapK[G[_]](fk: F ~> G): LoggerKernel[G] = {
    val underlying = this
    new LoggerKernel[G] {
      override def log(level: Level, options: LogOptions, write: RecordWriter => Unit): G[Unit] =
        fk(underlying.log(level, options, write))
    }
  }

  override def trace(message: => String): F[Unit] =
    log(Level.Trace, LogOptions.empty, writer => writer.message(message))

  override def trace(t: Throwable)(message: => String): F[Unit] =
    log(
      Level.Trace,
      LogOptions.empty,
      writer => {
        writer.message(message)
        if (t != null) writer.cause(t)
      }
    )

  override def debug(message: => String): F[Unit] =
    log(Level.Debug, LogOptions.empty, writer => writer.message(message))

  override def debug(t: Throwable)(message: => String): F[Unit] =
    log(
      Level.Debug,
      LogOptions.empty,
      writer => {
        writer.message(message)
        if (t != null) writer.cause(t)
      }
    )

  override def info(message: => String): F[Unit] =
    log(Level.Info, LogOptions.empty, writer => writer.message(message))

  override def info(t: Throwable)(message: => String): F[Unit] =
    log(
      Level.Info,
      LogOptions.empty,
      writer => {
        writer.message(message)
        if (t != null) writer.cause(t)
      }
    )

  override def warn(message: => String): F[Unit] =
    log(Level.Warn, LogOptions.empty, writer => writer.message(message))

  override def warn(t: Throwable)(message: => String): F[Unit] =
    log(
      Level.Warn,
      LogOptions.empty,
      writer => {
        writer.message(message)
        if (t != null) writer.cause(t)
      }
    )

  override def error(message: => String): F[Unit] =
    log(Level.Error, LogOptions.empty, writer => writer.message(message))

  override def error(t: Throwable)(message: => String): F[Unit] =
    log(
      Level.Error,
      LogOptions.empty,
      writer => {
        writer.message(message)
        if (t != null) writer.cause(t)
      }
    )

}

object LoggerKernel {
  def apply[F[_]](implicit logger: LoggerKernel[F]): LoggerKernel[F] = logger
}
