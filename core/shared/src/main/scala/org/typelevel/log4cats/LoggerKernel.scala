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
 * A backend-independent, single-operation logging capability.
 *
 * Implementations decide whether to invoke `write`. Effectful backends must defer it until effect
 * execution, skip it when disabled, and invoke it once per accepted execution. A writer is valid
 * only during its callback. Helpers defer messages and events; event names and causes are strict.
 */
trait LoggerKernel[F[_]] extends LoggerKernelMacro[F] {
  def log(level: Level, eventName: Option[String], write: RecordWriter => Unit): F[Unit]

  /**
   * A message-logging view for existing APIs requiring `Logger[F]`. For structured context and
   * enablement queries, use a backend's legacy factory view.
   */
  final def toLogger: Logger[F] = internal.LoggerKernelBridge.toLogger(this)

  final def mapK[G[_]](fk: F ~> G): LoggerKernel[G] = {
    val underlying = this
    new LoggerKernel[G] {
      def log(level: Level, eventName: Option[String], write: RecordWriter => Unit): G[Unit] =
        fk(underlying.log(level, eventName, write))
    }
  }

}

object LoggerKernel {
  def apply[F[_]](implicit logger: LoggerKernel[F]): LoggerKernel[F] = logger

  /**
   * Use an existing structured logger as a kernel.
   *
   * A legacy destination cannot preserve arbitrary typed fields or an event name separately from
   * its message. The caller explicitly chooses their rendering; MDC and causes remain separate. The
   * early enablement check cannot see MDC supplied by the deferred writer.
   */
  def fromLogger[F[_]: cats.effect.kernel.Sync](logger: SelfAwareStructuredLogger[F])(
      render: (Body, Fields, Option[String]) => String
  ): LoggerKernel[F] = internal.LoggerKernelBridge.fromLogger(logger, render)
}
