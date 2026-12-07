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
 * A single-operation logging capability. Effectful backends defer `write` until execution, skip it
 * for disabled calls, and invoke it once per accepted execution. The writer is valid only during
 * its callback. Severity helpers defer message evaluation and capture causes strictly. Scala 3
 * kernel calls inline the message into the writer callback; calls through `Logger` use ordinary
 * lazy methods. `mapK` preserves the kernel. The inherited `withModifiedString` returns a
 * message-only `Logger` view.
 */
trait LoggerKernel[F[_]] extends Logger[F] with LoggerKernelCompat[F] {
  def log(level: Level, options: LogOptions, write: RecordWriter => Unit): F[Unit]

  override def mapK[G[_]](fk: F ~> G): LoggerKernel[G] = {
    val underlying = this
    new LoggerKernel[G] {
      def log(level: Level, options: LogOptions, write: RecordWriter => Unit): G[Unit] =
        fk(underlying.log(level, options, write))
    }
  }
}

object LoggerKernel {
  def apply[F[_]](implicit logger: LoggerKernel[F]): LoggerKernel[F] = logger

  /**
   * Adapt an existing self-aware structured logger using an explicit policy for rendering a message
   * and optional event name. Attachments have no corresponding legacy operation. The early query
   * cannot see writer MDC.
   */
  def fromLogger[F[_]: Sync](
      logger: SelfAwareStructuredLogger[F]
  )(render: (String, Option[String]) => String): LoggerKernel[F] =
    internal.LoggerKernelBridge.fromLogger(logger, render)
}
