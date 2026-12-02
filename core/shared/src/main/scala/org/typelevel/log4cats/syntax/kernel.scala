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

package org.typelevel.log4cats.syntax

import cats.effect.kernel.Sync
import org.typelevel.log4cats.{
  Body,
  Fields,
  Logger,
  LoggerFactory,
  LoggerKernel,
  LoggerKernelFactory,
  SelfAwareStructuredLogger
}
import org.typelevel.log4cats.internal.LoggerKernelBridge

/** Opt-in adapters between the kernel and existing logging APIs. */
object kernel {
  implicit final class LoggerKernelOps[F[_]](private val underlying: LoggerKernel[F])
      extends AnyVal {

    /**
     * A message-logging view for existing APIs requiring `Logger[F]`. For structured context and
     * enablement queries, use a backend's legacy factory view.
     */
    def toLogger: Logger[F] = LoggerKernelBridge.toLogger(underlying)
  }

  implicit final class StructuredLoggerOps[F[_]](
      private val underlying: SelfAwareStructuredLogger[F]
  ) extends AnyVal {
    def toKernel(render: (Body, Fields, Option[String]) => String)(implicit
        F: Sync[F]
    ): LoggerKernel[F] =
      LoggerKernel.fromLogger(underlying)(render)
  }

  implicit final class LoggerFactoryOps[F[_]](private val underlying: LoggerFactory[F])
      extends AnyVal {
    def toKernelFactory(render: (Body, Fields, Option[String]) => String)(implicit
        F: Sync[F]
    ): LoggerKernelFactory[F] = LoggerKernelFactory.fromLoggerFactory(underlying)(render)
  }
}
