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

import cats.effect.kernel.Sync

trait LoggerKernelFactory[F[_]] {
  def fromName(name: String): F[LoggerKernel[F]]

  def fromClass(clazz: Class[_]): F[LoggerKernel[F]] = fromName(clazz.getName)

  def getLoggerFromName(name: String): LoggerKernel[F]

  def getLoggerFromClass(clazz: Class[_]): LoggerKernel[F] = getLoggerFromName(clazz.getName)
}

object LoggerKernelFactory {
  def apply[F[_]](implicit factory: LoggerKernelFactory[F]): LoggerKernelFactory[F] = factory

  /** Reuse an existing factory with the explicit rendering policy of `LoggerKernel.fromLogger`. */
  def fromLoggerFactory[F[_]: Sync](factory: LoggerFactory[F])(
      render: (Body, Fields, Option[String]) => String
  ): LoggerKernelFactory[F] = new LoggerKernelFactory[F] {
    private val F = Sync[F]
    def getLoggerFromName(name: String): LoggerKernel[F] =
      LoggerKernel.fromLogger(factory.getLoggerFromName(name))(render)

    def fromName(name: String): F[LoggerKernel[F]] =
      F.map(F.defer(factory.fromName(name)))(logger => LoggerKernel.fromLogger(logger)(render))
  }
}
