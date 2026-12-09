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

package org.typelevel.log4cats.internal

import org.typelevel.log4cats._

private[log4cats] object LoggerKernelBridge {
  def toLogger[F[_]](kernel: LoggerKernel[F]): Logger[F] = new Logger[F] {
    def trace(message: => String): F[Unit] =
      kernel.log(Level.Trace, LogOptions(), writer => writer.body(message))
    def trace(t: Throwable)(message: => String): F[Unit] =
      kernel.log(
        Level.Trace,
        LogOptions(),
        writer => {
          writer.body(message)
          if (t != null) writer.cause(t)
        }
      )
    def debug(message: => String): F[Unit] =
      kernel.log(Level.Debug, LogOptions(), writer => writer.body(message))
    def debug(t: Throwable)(message: => String): F[Unit] =
      kernel.log(
        Level.Debug,
        LogOptions(),
        writer => {
          writer.body(message)
          if (t != null) writer.cause(t)
        }
      )
    def info(message: => String): F[Unit] =
      kernel.log(Level.Info, LogOptions(), writer => writer.body(message))
    def info(t: Throwable)(message: => String): F[Unit] =
      kernel.log(
        Level.Info,
        LogOptions(),
        writer => {
          writer.body(message)
          if (t != null) writer.cause(t)
        }
      )
    def warn(message: => String): F[Unit] =
      kernel.log(Level.Warn, LogOptions(), writer => writer.body(message))
    def warn(t: Throwable)(message: => String): F[Unit] =
      kernel.log(
        Level.Warn,
        LogOptions(),
        writer => {
          writer.body(message)
          if (t != null) writer.cause(t)
        }
      )
    def error(message: => String): F[Unit] =
      kernel.log(Level.Error, LogOptions(), writer => writer.body(message))
    def error(t: Throwable)(message: => String): F[Unit] =
      kernel.log(
        Level.Error,
        LogOptions(),
        writer => {
          writer.body(message)
          if (t != null) writer.cause(t)
        }
      )
  }

}
