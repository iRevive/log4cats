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

import org.typelevel.log4cats.{Fields, Mdc}

/** Enrichment channels are independent of whether values are scoped or supplied per event. */
final case class LogContext(mdc: Mdc = Mdc.empty, fields: Fields = Fields.empty) {
  def ++(other: LogContext): LogContext = LogContext(mdc ++ other.mdc, fields ++ other.fields)
}

object LogContext {
  val empty: LogContext = LogContext()
}
