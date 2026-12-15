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

final class LoggerKernelFactorySuite extends CatsEffectSuite {
  import KernelTestSupport._

  private class TestFactory extends LoggerKernelFactory[IO] {
    val backend = new TestKernel
    var names: Vector[String] = Vector.empty
    def getLoggerFromName(name: String): LoggerKernel[IO] = {
      names :+= name
      backend
    }
    def fromName(name: String): IO[LoggerKernel[IO]] = IO(getLoggerFromName(name))
  }

  test("mapK transforms both effectful lookup and loggers without making lookup eager") {
    type ReaderIO[A] = Kleisli[IO, Unit, A]
    val lift = new (IO ~> ReaderIO) {
      def apply[A](fa: IO[A]): ReaderIO[A] = Kleisli.liftF(fa)
    }
    val factory = new TestFactory
    val mapped: LoggerKernelFactory[ReaderIO] = factory.mapK(lift)
    val lookup = mapped.fromName("effectful")
    assert(factory.names.isEmpty)
    val direct: LoggerKernel[ReaderIO] = mapped.getLoggerFromName("direct")
    assertEquals(factory.names, Vector("direct"))
    for {
      created <- lookup.run(())
      _ <- created.info("effectful message").run(())
      _ <- direct.info("direct message").run(())
      _ = assertEquals(factory.names, Vector("direct", "effectful"))
      _ = assertEquals(
        factory.backend.emitted.map(_.writer.currentMessage),
        Vector("effectful message", "direct message")
      )
    } yield ()
  }

}
