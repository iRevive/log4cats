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

import scala.reflect.macros.blackbox

private[log4cats] trait LoggerKernelMacro[F[_]] {
  self: LoggerKernel[F] =>

  final def logEvent(level: Level)(event: => Event): F[Unit] = macro LoggerKernelMacro.unnamedEvent

  final def logEvent(level: Level, eventName: Option[String])(event: => Event): F[Unit] =
    macro LoggerKernelMacro.logEvent

  final def trace(message: => String): F[Unit] = macro LoggerKernelMacro.message
  final def trace(message: => String, cause: Throwable): F[Unit] =
    macro LoggerKernelMacro.messageWithCause
  final def debug(message: => String): F[Unit] = macro LoggerKernelMacro.message
  final def debug(message: => String, cause: Throwable): F[Unit] =
    macro LoggerKernelMacro.messageWithCause
  final def info(message: => String): F[Unit] = macro LoggerKernelMacro.message
  final def info(message: => String, cause: Throwable): F[Unit] =
    macro LoggerKernelMacro.messageWithCause
  final def warn(message: => String): F[Unit] = macro LoggerKernelMacro.message
  final def warn(message: => String, cause: Throwable): F[Unit] =
    macro LoggerKernelMacro.messageWithCause
  final def error(message: => String): F[Unit] = macro LoggerKernelMacro.message
  final def error(message: => String, cause: Throwable): F[Unit] =
    macro LoggerKernelMacro.messageWithCause
  final def fatal(message: => String): F[Unit] = macro LoggerKernelMacro.message
  final def fatal(message: => String, cause: Throwable): F[Unit] =
    macro LoggerKernelMacro.messageWithCause

  final def traceEvent(event: => Event): F[Unit] = macro LoggerKernelMacro.event
  final def traceEvent(name: String)(event: => Event): F[Unit] = macro LoggerKernelMacro.namedEvent
  final def debugEvent(event: => Event): F[Unit] = macro LoggerKernelMacro.event
  final def debugEvent(name: String)(event: => Event): F[Unit] = macro LoggerKernelMacro.namedEvent
  final def infoEvent(event: => Event): F[Unit] = macro LoggerKernelMacro.event
  final def infoEvent(name: String)(event: => Event): F[Unit] = macro LoggerKernelMacro.namedEvent
  final def warnEvent(event: => Event): F[Unit] = macro LoggerKernelMacro.event
  final def warnEvent(name: String)(event: => Event): F[Unit] = macro LoggerKernelMacro.namedEvent
  final def errorEvent(event: => Event): F[Unit] = macro LoggerKernelMacro.event
  final def errorEvent(name: String)(event: => Event): F[Unit] = macro LoggerKernelMacro.namedEvent
  final def fatalEvent(event: => Event): F[Unit] = macro LoggerKernelMacro.event
  final def fatalEvent(name: String)(event: => Event): F[Unit] = macro LoggerKernelMacro.namedEvent
}

object LoggerKernelMacro {
  def unnamedEvent(c: blackbox.Context)(level: c.Tree)(event: c.Tree): c.Tree = {
    import c.universe._
    logEvent(c)(level, q"_root_.scala.None")(event)
  }

  def message(c: blackbox.Context)(message: c.Tree): c.Tree = {
    import c.universe._
    val level = TermName(c.macroApplication.symbol.name.decodedName.toString.capitalize)
    val writer = TermName(c.freshName("writer"))
    q"""${c.prefix}.log(
      _root_.org.typelevel.log4cats.Level.$level,
      _root_.org.typelevel.log4cats.LogOptions(),
      ($writer: _root_.org.typelevel.log4cats.RecordWriter) =>
        $writer.body[_root_.java.lang.String]($message)(_root_.org.typelevel.log4cats.encoding.Encoder.stringEncoder)
    )"""
  }

  def messageWithCause(c: blackbox.Context)(message: c.Tree, cause: c.Tree): c.Tree = {
    import c.universe._
    val level = TermName(c.macroApplication.symbol.name.decodedName.toString.capitalize)
    val receiver = TermName(c.freshName("receiver"))
    val capturedCause = TermName(c.freshName("cause"))
    val writer = TermName(c.freshName("writer"))
    q"""{
      val $receiver = ${c.prefix}
      val $capturedCause: _root_.java.lang.Throwable = $cause
      $receiver.log(
        _root_.org.typelevel.log4cats.Level.$level,
        _root_.org.typelevel.log4cats.LogOptions(),
        ($writer: _root_.org.typelevel.log4cats.RecordWriter) => {
          $writer.body[_root_.java.lang.String]($message)(_root_.org.typelevel.log4cats.encoding.Encoder.stringEncoder)
          $writer.cause($capturedCause)
        }
      )
    }"""
  }

  def event(c: blackbox.Context)(event: c.Tree): c.Tree = {
    import c.universe._
    val level = TermName(
      c.macroApplication.symbol.name.decodedName.toString.stripSuffix("Event").capitalize
    )
    val writer = TermName(c.freshName("writer"))
    q"""${c.prefix}.log(
      _root_.org.typelevel.log4cats.Level.$level,
      _root_.org.typelevel.log4cats.LogOptions(),
      ($writer: _root_.org.typelevel.log4cats.RecordWriter) => ($event: _root_.org.typelevel.log4cats.Event).writeTo($writer)
    )"""
  }

  def namedEvent(c: blackbox.Context)(name: c.Tree)(event: c.Tree): c.Tree = {
    import c.universe._
    val level = TermName(
      c.macroApplication.symbol.name.decodedName.toString.stripSuffix("Event").capitalize
    )
    val writer = TermName(c.freshName("writer"))
    q"""${c.prefix}.log(
      _root_.org.typelevel.log4cats.Level.$level,
      _root_.org.typelevel.log4cats.LogOptions(_root_.scala.Some($name)),
      ($writer: _root_.org.typelevel.log4cats.RecordWriter) =>
        ($event: _root_.org.typelevel.log4cats.Event).writeTo($writer)
    )"""
  }

  def logEvent(c: blackbox.Context)(level: c.Tree, eventName: c.Tree)(
      event: c.Tree
  ): c.Tree = {
    import c.universe._
    val writer = TermName(c.freshName("writer"))
    q"""${c.prefix}.log(
      $level,
      _root_.org.typelevel.log4cats.LogOptions($eventName),
      ($writer: _root_.org.typelevel.log4cats.RecordWriter) => ($event: _root_.org.typelevel.log4cats.Event).writeTo($writer)
    )"""
  }
}
