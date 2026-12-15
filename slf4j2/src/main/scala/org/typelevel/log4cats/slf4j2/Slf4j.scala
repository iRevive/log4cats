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

package org.typelevel.log4cats.slf4j2

import cats.effect.{Sync, SyncIO}
import org.slf4j.{ILoggerFactory, LoggerFactory => JLoggerFactory, Marker}
import org.typelevel.log4cats.{LoggerFactory, LoggerKernel, LoggerKernelFactory}
import org.typelevel.vault.Key

object Slf4j {

  /** Attach a marker with `LogOptions.withAttachment`. */
  val MarkerKey: Key[Marker] = Key.newKey[SyncIO, Marker].unsafeRunSync()

  sealed trait Factory[F[_]] extends LoggerKernelFactory[F] {
    def legacy: LoggerFactory[F]
  }

  sealed trait Enablement
  object Enablement {

    /** Install per-call MDC before checking acceptance. */
    case object MdcAware extends Enablement

    /** Check with existing thread MDC. Per-call MDC cannot enable a rejected call. */
    case object Native extends Enablement
  }

  sealed trait MdcPolicy
  object MdcPolicy {

    /** Hide existing thread MDC during the call. */
    case object Isolate extends MdcPolicy

    /** Retain thread MDC, with per-call values winning on duplicate keys. */
    case object Overlay extends MdcPolicy
  }

  sealed trait Config {
    def native: ILoggerFactory
    def enablement: Enablement
    def mdcPolicy: MdcPolicy
    def syncType: Sync.Type
    def withNative(value: ILoggerFactory): Config
    def withEnablement(value: Enablement): Config
    def withMdcPolicy(value: MdcPolicy): Config
    def withSyncType(value: Sync.Type): Config
  }

  object Config {
    def default: Config =
      Impl(
        JLoggerFactory.getILoggerFactory,
        Enablement.MdcAware,
        MdcPolicy.Isolate,
        Sync.Type.Delay
      )

    private case class Impl(
        override val native: ILoggerFactory,
        override val enablement: Enablement,
        override val mdcPolicy: MdcPolicy,
        override val syncType: Sync.Type
    ) extends Config {
      override def withNative(value: ILoggerFactory): Config = copy(native = value)
      override def withEnablement(value: Enablement): Config = copy(enablement = value)
      override def withMdcPolicy(value: MdcPolicy): Config = copy(mdcPolicy = value)
      override def withSyncType(value: Sync.Type): Config = copy(syncType = value)
    }
  }

  def factory[F[_]: Sync]: Factory[F] = factory(Config.default)

  def factory[F[_]: Sync](config: Config): Factory[F] = new FactoryImpl[F](config)

  private final class FactoryImpl[F[_]: Sync](config: Config) extends Factory[F] {
    private def bind(name: String): DirectLogger[F] =
      new DirectLogger[F](config.native.getLogger(name), config)

    override def getLoggerFromName(name: String): LoggerKernel[F] = bind(name)
    override def fromName(name: String): F[LoggerKernel[F]] =
      Sync[F].suspend(config.syncType)(getLoggerFromName(name))

    override val legacy: LoggerFactory[F] = new LegacyFactory[F](config)
  }

  private final class LegacyFactory[F[_]: Sync](config: Config) extends LoggerFactory[F] {
    override def getLoggerFromName(name: String): LoggerType =
      new LegacySlf4jLogger[F](
        new DirectLogger[F](config.native.getLogger(name), config),
        Map.empty
      )

    override def fromName(name: String): F[LoggerType] =
      Sync[F].suspend(config.syncType)(getLoggerFromName(name))
  }
}
