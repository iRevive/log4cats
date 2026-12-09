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
import org.slf4j.Marker
import org.slf4j.{ILoggerFactory, LoggerFactory => JLoggerFactory}
import org.typelevel.vault.{Key, Vault}
import org.typelevel.log4cats.{LoggerFactory, LoggerKernel, LoggerKernelFactory}
import org.typelevel.log4cats.context.ContextSource

/** Direct SLF4J logging with separate kernel and legacy views. */
object Slf4j {
  private val markerKey: Key[Marker] = Key.newKey[SyncIO, Marker].unsafeRunSync()

  /**
   * Metadata for native marker-aware acceptance and emission. The marker is retained by reference.
   */
  def marker(value: Marker): Vault = Vault.empty.insert(markerKey, value)

  private[slf4j] def markerFrom(attachments: Vault): Option[Marker] = attachments.lookup(markerKey)

  final case class Config(
      native: ILoggerFactory = JLoggerFactory.getILoggerFactory,
      enablement: Enablement = Enablement.MdcAware,
      mdcPolicy: MdcPolicy = MdcPolicy.Isolate
  )

  sealed trait MdcPolicy
  object MdcPolicy {

    /** Hide existing thread entries during MDC-aware checks and emission. */
    case object Isolate extends MdcPolicy

    /** Retain thread entries, with logical MDC winning collisions. */
    case object Overlay extends MdcPolicy
  }

  sealed trait Enablement
  object Enablement {

    /** Read logical context and install its MDC before checking. */
    case object MdcAware extends Enablement

    /**
     * Kernel calls check before reading logical context. Nonempty options MDC is installed using
     * the configured MDC policy; empty options leave native thread state unchanged. The legacy view
     * retains MDC-aware queries and per-call checks to preserve its existing contract.
     */
    case object Native extends Enablement
  }

  trait Factory[F[_]] extends LoggerKernelFactory[F] {

    /**
     * A view for existing library APIs, sharing the same native factory and context source. Legacy
     * context remains MDC and participates in native enablement checks.
     */
    def legacy: LoggerFactory[F]
  }

  def factory[F[_]: Sync]: Factory[F] = factory(Config())

  def factory[F[_]: Sync](config: Config): Factory[F] = factory(ContextSource.empty[F], config)

  def factory[F[_]: Sync](context: ContextSource[F], native: ILoggerFactory): Factory[F] =
    factory(context, Config(native = native))

  def factory[F[_]](
      context: ContextSource[F],
      config: Config = Config()
  )(implicit F: Sync[F]): Factory[F] = new Factory[F] {
    private def bind(name: String): DirectLogger[F] =
      new DirectLogger[F](
        config.native.getLogger(name),
        context,
        config.enablement,
        config.mdcPolicy
      )

    def getLoggerFromName(name: String): LoggerKernel[F] = bind(name)
    def fromName(name: String): F[LoggerKernel[F]] = F.delay(getLoggerFromName(name))

    val legacy: LoggerFactory[F] =
      new LoggerFactory[F] {
        def getLoggerFromName(name: String): LoggerType =
          // Legacy lookup delegates name validation to SLF4J, including its valid empty logger name.
          new LegacySlf4jLogger[F](
            new DirectLogger[F](
              config.native.getLogger(name),
              context,
              config.enablement,
              config.mdcPolicy
            )
          )
        def fromName(name: String): F[LoggerType] = F.delay(getLoggerFromName(name))
      }
  }
}
