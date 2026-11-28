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

package org.typelevel.log4cats.slf4j

import cats.effect.Sync
import org.slf4j.{ILoggerFactory, LoggerFactory => JLoggerFactory}
import org.typelevel.log4cats.{LoggerKernel, LoggerKernelFactory, Scope}
import org.typelevel.log4cats.context.ContextSource

/** Direct SLF4J 2 logging, with no pipeline, background worker, or owned native resources. */
object Slf4j {
  trait Factory[F[_]] extends LoggerKernelFactory[F] {

    /**
     * A view for existing library APIs, sharing the same native factory and context source. Legacy
     * context remains MDC and participates in native enablement checks.
     */
    def legacy: org.typelevel.log4cats.LoggerFactory[F]
  }

  def factory[F[_]: Sync]: Factory[F] = factory(ContextSource.empty[F])

  def factory[F[_]](
      context: ContextSource[F],
      native: ILoggerFactory = JLoggerFactory.getILoggerFactory
  )(implicit F: Sync[F]): Factory[F] = new Factory[F] {
    private def bind(name: String): DirectLogger[F] =
      new DirectLogger[F](native.getLogger(Scope(name).name), context)

    def getLoggerFromName(name: String): LoggerKernel[F] = bind(name)
    def fromName(name: String): F[LoggerKernel[F]] = F.delay(getLoggerFromName(name))

    val legacy: org.typelevel.log4cats.LoggerFactory[F] =
      new org.typelevel.log4cats.LoggerFactory[F] {
        def getLoggerFromName(name: String): LoggerType =
          // Legacy lookup delegates name validation to SLF4J, including its valid empty logger name.
          new LegacySlf4jLogger[F](new DirectLogger[F](native.getLogger(name), context))
        def fromName(name: String): F[LoggerType] = F.delay(getLoggerFromName(name))
      }
  }
}
