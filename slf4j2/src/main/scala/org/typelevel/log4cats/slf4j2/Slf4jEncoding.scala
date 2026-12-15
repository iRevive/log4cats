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

import java.util.{ArrayList, Base64, Collections, HashMap}
import org.typelevel.log4cats.encoding.{ArrayBuilder, ObjectBuilder, ValueEncoding}

object Slf4jEncoding {
  val native: ValueEncoding[AnyRef] = new NativeEncoding

  private final class NativeEncoding extends ValueEncoding[AnyRef] {
    override def empty: AnyRef = null
    override def text(value: String): AnyRef = value
    override def boolean(value: Boolean): AnyRef = java.lang.Boolean.valueOf(value)
    override def int64(value: Long): AnyRef = java.lang.Long.valueOf(value)
    override def float64(value: Double): AnyRef = java.lang.Double.valueOf(value)
    override def decimal(value: BigDecimal): AnyRef = value.bigDecimal
    override def bytes(value: Array[Byte]): AnyRef =
      Collections.singletonMap[String, String]("$bytes", Base64.getEncoder.encodeToString(value))
    override def obj(): ObjectBuilder[AnyRef] = new NativeObjectBuilder
    override def array(): ArrayBuilder[AnyRef] = new NativeArrayBuilder
  }

  private final class NativeObjectBuilder extends ObjectBuilder[AnyRef] {
    private val values = new HashMap[String, AnyRef]()
    override def put(name: String, value: AnyRef): Unit = {
      values.put(name, value)
      ()
    }
    override def result(): AnyRef = Collections.unmodifiableMap[String, AnyRef](values)
  }

  private final class NativeArrayBuilder extends ArrayBuilder[AnyRef] {
    private val values = new ArrayList[AnyRef]()
    override def add(value: AnyRef): Unit = {
      values.add(value)
      ()
    }
    override def result(): AnyRef = Collections.unmodifiableList[AnyRef](values)
  }
}
