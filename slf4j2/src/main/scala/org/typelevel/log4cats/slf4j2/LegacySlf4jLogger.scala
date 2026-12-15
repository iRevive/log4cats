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

import org.typelevel.log4cats.{Level, SelfAwareStructuredLogger}

private[slf4j2] final class LegacySlf4jLogger[F[_]](
    underlying: DirectLogger[F],
    defaultMdc: Map[String, String]
) extends SelfAwareStructuredLogger[F] {
  override def addContext(ctx: Map[String, String]): SelfAwareStructuredLogger[F] =
    new LegacySlf4jLogger[F](underlying, defaultMdc ++ ctx)

  override def isTraceEnabled: F[Boolean] = underlying.isEnabled(Level.Trace, defaultMdc)
  override def trace(message: => String): F[Unit] =
    underlying.logLegacy(Level.Trace, defaultMdc, None)(message)
  override def trace(t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Trace, defaultMdc, Option(t))(message)
  override def trace(ctx: Map[String, String])(message: => String): F[Unit] =
    underlying.logLegacy(Level.Trace, defaultMdc ++ ctx, None)(message)
  override def trace(ctx: Map[String, String], t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Trace, defaultMdc ++ ctx, Option(t))(message)
  override def isDebugEnabled: F[Boolean] = underlying.isEnabled(Level.Debug, defaultMdc)
  override def debug(message: => String): F[Unit] =
    underlying.logLegacy(Level.Debug, defaultMdc, None)(message)
  override def debug(t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Debug, defaultMdc, Option(t))(message)
  override def debug(ctx: Map[String, String])(message: => String): F[Unit] =
    underlying.logLegacy(Level.Debug, defaultMdc ++ ctx, None)(message)
  override def debug(ctx: Map[String, String], t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Debug, defaultMdc ++ ctx, Option(t))(message)
  override def isInfoEnabled: F[Boolean] = underlying.isEnabled(Level.Info, defaultMdc)
  override def info(message: => String): F[Unit] =
    underlying.logLegacy(Level.Info, defaultMdc, None)(message)
  override def info(t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Info, defaultMdc, Option(t))(message)
  override def info(ctx: Map[String, String])(message: => String): F[Unit] =
    underlying.logLegacy(Level.Info, defaultMdc ++ ctx, None)(message)
  override def info(ctx: Map[String, String], t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Info, defaultMdc ++ ctx, Option(t))(message)
  override def isWarnEnabled: F[Boolean] = underlying.isEnabled(Level.Warn, defaultMdc)
  override def warn(message: => String): F[Unit] =
    underlying.logLegacy(Level.Warn, defaultMdc, None)(message)
  override def warn(t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Warn, defaultMdc, Option(t))(message)
  override def warn(ctx: Map[String, String])(message: => String): F[Unit] =
    underlying.logLegacy(Level.Warn, defaultMdc ++ ctx, None)(message)
  override def warn(ctx: Map[String, String], t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Warn, defaultMdc ++ ctx, Option(t))(message)
  override def isErrorEnabled: F[Boolean] = underlying.isEnabled(Level.Error, defaultMdc)
  override def error(message: => String): F[Unit] =
    underlying.logLegacy(Level.Error, defaultMdc, None)(message)
  override def error(t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Error, defaultMdc, Option(t))(message)
  override def error(ctx: Map[String, String])(message: => String): F[Unit] =
    underlying.logLegacy(Level.Error, defaultMdc ++ ctx, None)(message)
  override def error(ctx: Map[String, String], t: Throwable)(message: => String): F[Unit] =
    underlying.logLegacy(Level.Error, defaultMdc ++ ctx, Option(t))(message)
}
