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

package org.typelevel.log4cats.encoding

import java.util.UUID

import scala.collection.immutable

/**
 * Describes a domain value independently of its destination representation. Each invocation chooses
 * `V` through the supplied target; callers do not select a logger-wide value type or have to
 * construct an intermediate value tree.
 */
trait Encoder[-A] {
  def encode[V](value: A)(target: ValueEncoding[V]): V
  final def contramap[B](f: B => A): Encoder[B] = new Encoder[B] {
    def encode[V](value: B)(target: ValueEncoding[V]): V = Encoder.this.encode(f(value))(target)
  }
}

object Encoder {
  def apply[A](implicit encoder: Encoder[A]): Encoder[A] = encoder

  implicit val stringEncoder: Encoder[String] = new Encoder[String] {
    def encode[V](value: String)(out: ValueEncoding[V]): V = out.text(value)
  }
  implicit val booleanEncoder: Encoder[Boolean] = new Encoder[Boolean] {
    def encode[V](value: Boolean)(out: ValueEncoding[V]): V = out.boolean(value)
  }
  implicit val intEncoder: Encoder[Int] = new Encoder[Int] {
    def encode[V](value: Int)(out: ValueEncoding[V]): V = out.int64(value.toLong)
  }
  implicit val longEncoder: Encoder[Long] = new Encoder[Long] {
    def encode[V](value: Long)(out: ValueEncoding[V]): V = out.int64(value)
  }
  implicit val floatEncoder: Encoder[Float] = new Encoder[Float] {
    def encode[V](value: Float)(out: ValueEncoding[V]): V = out.float64(value.toDouble)
  }
  implicit val doubleEncoder: Encoder[Double] = new Encoder[Double] {
    def encode[V](value: Double)(out: ValueEncoding[V]): V = out.float64(value)
  }
  implicit val bigDecimalEncoder: Encoder[BigDecimal] = new Encoder[BigDecimal] {
    def encode[V](value: BigDecimal)(out: ValueEncoding[V]): V = out.decimal(value)
  }
  implicit val javaBigDecimalEncoder: Encoder[java.math.BigDecimal] =
    bigDecimalEncoder.contramap(value => BigDecimal(value))
  implicit val uuidEncoder: Encoder[UUID] = stringEncoder.contramap(_.toString)
  implicit val bytesEncoder: Encoder[Array[Byte]] = new Encoder[Array[Byte]] {
    def encode[V](value: Array[Byte])(out: ValueEncoding[V]): V = out.bytes(value)
  }
  implicit def optionEncoder[A](implicit e: Encoder[A]): Encoder[Option[A]] =
    new Encoder[Option[A]] {
      def encode[V](value: Option[A])(out: ValueEncoding[V]): V =
        value.fold(out.empty)(e.encode(_)(out))
    }
  implicit def listEncoder[A](implicit e: Encoder[A]): Encoder[List[A]] = new Encoder[List[A]] {
    def encode[V](value: List[A])(out: ValueEncoding[V]): V = {
      val b = out.array()
      value.foreach(a => b.add(e.encode(a)(out)))
      b.result()
    }
  }
  implicit def vectorEncoder[A](implicit e: Encoder[A]): Encoder[Vector[A]] =
    new Encoder[Vector[A]] {
      def encode[V](value: Vector[A])(out: ValueEncoding[V]): V = {
        val b = out.array()
        value.foreach(a => b.add(e.encode(a)(out)))
        b.result()
      }
    }
  implicit def mapEncoder[A](implicit e: Encoder[A]): Encoder[immutable.Map[String, A]] =
    new Encoder[immutable.Map[String, A]] {
      def encode[V](value: immutable.Map[String, A])(out: ValueEncoding[V]): V = {
        val b = out.obj()
        value.foreach { case (k, v) => b.put(k, e.encode(v)(out)) }
        b.result()
      }
    }
}
