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

import cats.effect.{Sync, SyncIO}
import org.slf4j.{ILoggerFactory, LoggerFactory => JLoggerFactory, Marker}
import org.typelevel.vault.{Key, Vault}
import org.typelevel.log4cats.{LoggerKernel, LoggerKernelFactory, Scope}

/** Direct SLF4J logging with separate kernel and legacy views. */
object Slf4j {
  private val markerKey: Key[Marker] = Key.newKey[SyncIO, Marker].unsafeRunSync()

  /** A native SLF4J marker available before the writer callback. */
  def marker(value: Marker): Vault = Vault.empty.insert(markerKey, value)

  private[slf4j] def markerFrom(attachments: Vault): Option[Marker] =
    attachments.lookup(markerKey)

  trait Factory[F[_]] extends LoggerKernelFactory[F] {
    def legacy: org.typelevel.log4cats.LoggerFactory[F]
  }

  def factory[F[_]: Sync]: Factory[F] = factory(JLoggerFactory.getILoggerFactory)

  def factory[F[_]](native: ILoggerFactory)(implicit F: Sync[F]): Factory[F] =
    new Factory[F] {
      private def bind(name: String): DirectLogger[F] =
        new DirectLogger[F](native.getLogger(Scope(name).name))

      def getLoggerFromName(name: String): LoggerKernel[F] = bind(name)
      def fromName(name: String): F[LoggerKernel[F]] = F.delay(getLoggerFromName(name))

      val legacy: org.typelevel.log4cats.LoggerFactory[F] =
        new org.typelevel.log4cats.LoggerFactory[F] {
          def getLoggerFromName(name: String): LoggerType =
            // Legacy lookup retains SLF4J's valid empty logger name.
            new LegacySlf4jLogger[F](new DirectLogger[F](native.getLogger(name)))
          def fromName(name: String): F[LoggerType] = F.delay(getLoggerFromName(name))
        }
    }
}
