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
import cats.effect.kernel.Sync

/**
 * A compatibility logger implementing both `Logger` and `LoggerKernel`. New application code can
 * depend directly on `LoggerKernel` (optionally under a project-local type alias). `mapK` preserves
 * this combined capability. The inherited `withModifiedString` returns a message-only `Logger` view
 * and transforms its lazy messages; it defines no record-wide policy. Structured calls and
 * enablement queries require additional backend capabilities.
 */
trait RecordLogger[F[_]] extends Logger[F] with LoggerKernel[F] {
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

  override def mapK[G[_]](fk: F ~> G): RecordLogger[G] = {
    val underlying = this
    new RecordLogger[G] {
      def log(level: Level, options: LogOptions, write: RecordWriter => Unit): G[Unit] =
        fk(underlying.log(level, options, write))
    }
  }
}

object RecordLogger {
  def apply[F[_]](implicit logger: RecordLogger[F]): RecordLogger[F] = logger

  /** Adapt a primitive implementation without adding requirements to its single operation. */
  def fromKernel[F[_]](kernel: LoggerKernel[F]): RecordLogger[F] = new RecordLogger[F] {
    def log(level: Level, options: LogOptions, write: RecordWriter => Unit): F[Unit] =
      kernel.log(level, options, write)
  }

  /** Use the same explicit rendering policy as the reverse kernel adapter. */
  def fromLogger[F[_]: Sync](logger: SelfAwareStructuredLogger[F])(
      render: (String, Option[String]) => String
  ): RecordLogger[F] = fromKernel(LoggerKernel.fromLogger(logger)(render))
}
