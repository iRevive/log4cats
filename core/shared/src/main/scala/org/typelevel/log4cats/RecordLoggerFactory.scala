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

/** A factory whose products support both records and the existing Logger contract. */
trait RecordLoggerFactory[F[_]] extends LoggerFactoryGen[F] {
  type LoggerType = RecordLogger[F]
}

object RecordLoggerFactory extends LoggerFactoryGenCompanion {
  def apply[F[_]](implicit factory: RecordLoggerFactory[F]): RecordLoggerFactory[F] = factory

  def fromLoggerFactory[F[_]: Sync](factory: LoggerFactory[F])(
      render: (String, Option[String]) => String
  ): RecordLoggerFactory[F] = new RecordLoggerFactory[F] {
    private val F = Sync[F]
    def getLoggerFromName(name: String): RecordLogger[F] =
      RecordLogger.fromLogger(factory.getLoggerFromName(name))(render)

    def fromName(name: String): F[RecordLogger[F]] =
      F.map(F.defer(factory.fromName(name)))(RecordLogger.fromLogger(_)(render))
  }
}
