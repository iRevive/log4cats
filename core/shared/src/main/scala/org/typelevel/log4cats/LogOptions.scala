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

import org.typelevel.vault.{Key, Vault}

/**
 * Eager metadata available before payload construction. MDC is available to backend acceptance
 * checks. Attachments are retained by reference and do not become encoded fields; middleware must
 * preserve attachments it does not understand.
 */
sealed trait LogOptions {
  def attachments: Vault
  def mdc: Mdc

  /** Merges MDC entries. Values from `value` win on duplicate keys. */
  def withMdc(value: Mdc): LogOptions

  /** Adds an attachment, replacing the value for the same key if present. */
  def withAttachment[A](key: Key[A], value: A): LogOptions
}

object LogOptions {
  val empty: LogOptions = Impl(Vault.empty, Mdc.empty)

  def apply(
      attachments: Vault,
      mdc: Mdc
  ): LogOptions = Impl(attachments, mdc)

  private case class Impl(
      override val attachments: Vault,
      override val mdc: Mdc
  ) extends LogOptions {
    override def withMdc(value: Mdc): LogOptions =
      copy(mdc = mdc ++ value)

    override def withAttachment[A](key: Key[A], value: A): LogOptions =
      copy(attachments = attachments.insert(key, value))
  }
}
