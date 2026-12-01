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

import org.slf4j.Marker
import org.typelevel.log4cats.{Level, LogOptions, LoggerKernel, RecordWriter}

object syntax {
  implicit final class MarkerLoggerOps[F[_]](private val logger: LoggerKernel[F]) extends AnyVal {

    /**
     * Per-call metadata; later call options override this marker. The marker is retained by
     * reference.
     */
    def withMarker(marker: Marker): LoggerKernel[F] = new LoggerKernel[F] {
      def log(level: Level, options: LogOptions, write: RecordWriter => Unit): F[Unit] =
        logger.log(
          level,
          options.copy(attachments = Slf4j.marker(marker) ++ options.attachments),
          write
        )
    }
  }
}
