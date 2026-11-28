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

package org.typelevel.log4cats.context

import cats.{Applicative, FlatMap, Functor}
import org.typelevel.log4cats.{Fields, Mdc}

/**
 * Reads ambient enrichment in the calling fiber on each logging execution.
 *
 * Sources compose left to right; later values win independently in the MDC and structured channels.
 * Call-specific values override ambient values. Supply an effect such as an `IOLocal.get` or
 * `Ask.ask` without tying this API to a particular context implementation.
 */
trait ContextSource[F[_]] { self =>
  def current: F[LogContext]

  final def ++(other: ContextSource[F])(implicit F: FlatMap[F]): ContextSource[F] =
    new ContextSource[F] {
      def current: F[LogContext] = F.flatMap(self.current)(left => F.map(other.current)(left ++ _))
    }

  final def map(f: LogContext => LogContext)(implicit F: Functor[F]): ContextSource[F] =
    new ContextSource[F] {
      def current: F[LogContext] = F.map(self.current)(f)
    }
}

object ContextSource {
  def apply[F[_]](fa: F[LogContext]): ContextSource[F] = new ContextSource[F] {
    def current: F[LogContext] = fa
  }
  def fromFields[F[_]: Functor](fa: F[Fields]): ContextSource[F] = apply(
    implicitly[Functor[F]].map(fa)(f => LogContext(fields = f))
  )
  def fromMdc[F[_]: Functor](fa: F[Mdc]): ContextSource[F] = apply(
    implicitly[Functor[F]].map(fa)(m => LogContext(mdc = m))
  )
  def const[F[_]: Applicative](context: LogContext): ContextSource[F] = apply(
    implicitly[Applicative[F]].pure(context)
  )
  def const[F[_]: Applicative](fields: Fields): ContextSource[F] = const(
    LogContext(fields = fields)
  )
  def empty[F[_]: Applicative]: ContextSource[F] = const(LogContext.empty)
}
