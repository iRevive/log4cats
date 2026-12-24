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

package consumer

import cats.data.Kleisli
import cats.effect.IO
import cats.~>
import munit.CatsEffectSuite
import org.typelevel.log4cats._
import org.typelevel.vault.{Key, Vault}

final class LoggerKernelSuite extends CatsEffectSuite {
  import KernelTestSupport._

  test("trace forwards lazy messages and causes") {
    checkLevel(Level.Trace)(
      (logger, message) => logger.trace(message()),
      (logger, cause, message) => logger.trace(cause)(message())
    )
  }

  test("debug forwards lazy messages and causes") {
    checkLevel(Level.Debug)(
      (logger, message) => logger.debug(message()),
      (logger, cause, message) => logger.debug(cause)(message())
    )
  }

  test("info forwards lazy messages and causes") {
    checkLevel(Level.Info)(
      (logger, message) => logger.info(message()),
      (logger, cause, message) => logger.info(cause)(message())
    )
  }

  test("warn forwards lazy messages and causes") {
    checkLevel(Level.Warn)(
      (logger, message) => logger.warn(message()),
      (logger, cause, message) => logger.warn(cause)(message())
    )
  }

  test("error forwards lazy messages and causes") {
    checkLevel(Level.Error)(
      (logger, message) => logger.error(message()),
      (logger, cause, message) => logger.error(cause)(message())
    )
  }

  test("disabled logging does not evaluate messages") {
    val backend = new TestKernel(() => false)
    val logger: Logger[IO] = backend
    var evaluations = 0
    def message: String = { evaluations += 1; "message" }
    val effect = logger.info(message) *> logger.info(new RuntimeException)(message)
    effect *> IO(assertEquals(evaluations, 0))
  }

  test("mapK preserves the kernel, options, typed payload, and callback deferral") {
    type ReaderIO[A] = Kleisli[IO, Unit, A]
    val lift = new (IO ~> ReaderIO) {
      def apply[A](fa: IO[A]): ReaderIO[A] = Kleisli.liftF(fa)
    }
    val backend = new TestKernel
    val mapped: LoggerKernel[ReaderIO] = backend.mapK(lift)
    var calls = 0
    for {
      key <- Key.newKey[IO, String]
      options = LogOptions(
        Vault.empty.insert(key, "marker"),
        Mdc("request.id" -> "r1")
      )
      effect = mapped.log(
        Level.Info,
        options,
        writer => {
          calls += 1
          writer.message("checkout")
          writer.field("duration.ms", 12L)
        }
      )
      _ = assertEquals(calls, 0)
      _ <- effect.run(())
      _ <- mapped.debug("mapped message").run(())
      _ = {
        assertEquals(calls, 1)
        val entry = backend.emitted.head
        assertEquals(entry.writer.currentMessage, "checkout")
        assertEquals(entry.options.attachments.lookup(key), Some("marker"))
        assertEquals(entry.options.mdc.values, Map("request.id" -> "r1"))
        assertEquals(
          entry.writer.currentFields.encode(TextEncoding),
          "object((duration.ms,int64:12))"
        )
        assertEquals(backend.emitted(1).level, Level.Debug)
        assertEquals(
          backend.emitted(1).writer.currentMessage,
          "mapped message"
        )
      }
    } yield ()
  }

  test("withModifiedString returns a lazy Logger view") {
    val backend = new TestKernel
    var modifications = 0
    val view: Logger[IO] = backend.withModifiedString { message =>
      modifications += 1
      s"prefix: $message"
    }
    val effect = view.info("message")
    assertEquals(modifications, 0)
    effect *> IO {
      assertEquals(modifications, 1)
      assertEquals(
        backend.emitted.head.writer.currentMessage,
        "prefix: message"
      )
    }
  }

  test("message failures remain in the logging effect") {
    val backend = new TestKernel
    val failure = new IllegalStateException("failed")
    def failingMessage: String = throw failure
    backend.info(failingMessage).attempt.map { result =>
      assert(result.swap.toOption.exists(_ eq failure))
    }
  }

  private def checkLevel(level: Level)(
      logMessage: (Logger[IO], () => String) => IO[Unit],
      logCause: (Logger[IO], Throwable, () => String) => IO[Unit]
  ): IO[Unit] = {
    val backend = new TestKernel
    val cause = new RuntimeException("failed")
    var evaluations = 0
    val message = () => { evaluations += 1; "message" }
    val effect = logMessage(backend, message) *> logCause(backend, cause, message)
    assertEquals(evaluations, 0)

    for {
      _ <- effect
      _ = {
        assertEquals(evaluations, 2)
        assertEquals(backend.emitted.size, 2)
        val plain = backend.emitted(0)
        val withCause = backend.emitted(1)
        assertEquals(plain.level, level)
        assertEquals(withCause.level, level)
        assertEquals(plain.writer.currentMessage, "message")
        assertEquals(withCause.writer.currentMessage, "message")
        assertEquals(plain.writer.currentCause, None)
        assert(withCause.writer.currentCause.exists(_ eq cause))
      }
      _ <- effect
      _ = assertEquals(evaluations, 4)
      _ <- logCause(backend, null, () => "message")
      _ = assertEquals(backend.emitted.last.writer.currentCause, None)
    } yield ()
  }
}
