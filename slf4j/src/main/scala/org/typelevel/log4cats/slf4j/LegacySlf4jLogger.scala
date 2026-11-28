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

import org.typelevel.log4cats.SelfAwareStructuredLogger
import org.typelevel.log4cats.Level

/** The existing API is a facade, not a SAM subtype or a cast of the new API. */
private[slf4j] final class LegacySlf4jLogger[F[_]](
    underlying: DirectLogger[F],
    defaultMdc: Map[String, String] = Map.empty
) extends SelfAwareStructuredLogger[F] {
  override def addContext(ctx: Map[String, String]): SelfAwareStructuredLogger[F] =
    new LegacySlf4jLogger[F](underlying, defaultMdc ++ ctx)

  def isTraceEnabled: F[Boolean] = underlying.isEnabled(Level.Trace, defaultMdc)
  def trace(message: => String): F[Unit] =
    underlying.logLegacy(Level.Trace, defaultMdc, None)(message)
  def trace(t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Trace, defaultMdc, Option(t))(message)
  def trace(ctx: Map[String, String])(message: => String): F[Unit] =
    underlying.logLegacy(Level.Trace, defaultMdc ++ ctx, None)(message)
  def trace(ctx: Map[String, String], t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Trace, defaultMdc ++ ctx, Option(t))(message)
  def isDebugEnabled: F[Boolean] = underlying.isEnabled(Level.Debug, defaultMdc)
  def debug(message: => String): F[Unit] =
    underlying.logLegacy(Level.Debug, defaultMdc, None)(message)
  def debug(t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Debug, defaultMdc, Option(t))(message)
  def debug(ctx: Map[String, String])(message: => String): F[Unit] =
    underlying.logLegacy(Level.Debug, defaultMdc ++ ctx, None)(message)
  def debug(ctx: Map[String, String], t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Debug, defaultMdc ++ ctx, Option(t))(message)
  def isInfoEnabled: F[Boolean] = underlying.isEnabled(Level.Info, defaultMdc)
  def info(message: => String): F[Unit] =
    underlying.logLegacy(Level.Info, defaultMdc, None)(message)
  def info(t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Info, defaultMdc, Option(t))(message)
  def info(ctx: Map[String, String])(message: => String): F[Unit] =
    underlying.logLegacy(Level.Info, defaultMdc ++ ctx, None)(message)
  def info(ctx: Map[String, String], t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Info, defaultMdc ++ ctx, Option(t))(message)
  def isWarnEnabled: F[Boolean] = underlying.isEnabled(Level.Warn, defaultMdc)
  def warn(message: => String): F[Unit] =
    underlying.logLegacy(Level.Warn, defaultMdc, None)(message)
  def warn(t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Warn, defaultMdc, Option(t))(message)
  def warn(ctx: Map[String, String])(message: => String): F[Unit] =
    underlying.logLegacy(Level.Warn, defaultMdc ++ ctx, None)(message)
  def warn(ctx: Map[String, String], t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Warn, defaultMdc ++ ctx, Option(t))(message)
  def isErrorEnabled: F[Boolean] = underlying.isEnabled(Level.Error, defaultMdc)
  def error(message: => String): F[Unit] =
    underlying.logLegacy(Level.Error, defaultMdc, None)(message)
  def error(t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Error, defaultMdc, Option(t))(message)
  def error(ctx: Map[String, String])(message: => String): F[Unit] =
    underlying.logLegacy(Level.Error, defaultMdc ++ ctx, None)(message)
  def error(ctx: Map[String, String], t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Error, defaultMdc ++ ctx, Option(t))(message)
}
