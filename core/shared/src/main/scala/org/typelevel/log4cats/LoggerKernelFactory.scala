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

import cats.{~>, Functor}

/** Creates kernel loggers by name, with the naming helpers from `LoggerFactoryGen`. */
trait LoggerKernelFactory[F[_]] extends LoggerFactoryGen[F] {
  type LoggerType = LoggerKernel[F]

  def mapK[G[_]](fk: F ~> G)(implicit F: Functor[F]): LoggerKernelFactory[G] = {
    val underlying = this
    new LoggerKernelFactory[G] {
      def getLoggerFromName(name: String): LoggerKernel[G] =
        underlying.getLoggerFromName(name).mapK(fk)

      def fromName(name: String): G[LoggerKernel[G]] =
        fk(F.map(underlying.fromName(name))(_.mapK(fk)))
    }
  }
}

object LoggerKernelFactory {
  def apply[F[_]](implicit factory: LoggerKernelFactory[F]): LoggerKernelFactory[F] = factory
}
